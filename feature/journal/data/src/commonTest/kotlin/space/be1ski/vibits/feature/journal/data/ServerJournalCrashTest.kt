package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.effect
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.nextToSend
import space.be1ski.vibits.feature.journal.domain.test.habitList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Each story is told once as it goes, then with a death before and after each of its writes and deletions, then with each of them failing once. */
@OptIn(ExperimentalCoroutinesApi::class)
class ServerJournalCrashTest {
  private var failures = 0

  /** How many restarts met the data of another account with a copy that was not dropped. */
  private var refusals = 0

  @Test
  fun `when the app dies at any of 114 points then one pass brings it to what the server has and nothing is lost`() =
    runTest {
      assertEquals(114, stories.sumOf { story -> deathsOf(story) })
      assertEquals(5, refusals, "before and after the two deletions of the cache, and before that of the queue")
    }

  @Test
  fun `when any write or deletion fails once then the app says so and goes on to what the server has`() =
    runTest {
      assertEquals(57, stories.sumOf { story -> failuresOf(story) { error("The disk does not answer") } })
      assertEquals(3, refusals, "each of the three deletions")
    }

  @Test
  fun `when any write or deletion is cancelled on its own then that is a failure like any other`() =
    runTest {
      assertEquals(57, stories.sumOf { story -> failuresOf(story) { throw CancellationException("Too slow") } })
    }

  private suspend fun TestScope.deathsOf(story: Story): Int {
    val points = Mortal(FakeDocuments(story.texts(this)), point = Int.MAX_VALUE).also { tell(story, it, story.server()) }.reached
    for (point in 1..points) {
      val server = story.server()
      val documents = Mortal(FakeDocuments(story.texts(this)), point)
      val person = tell(story, documents, server)

      checkAfterwards("${story.name}, dead at $point of $points", person, server, documents.documents)
    }
    return points
  }

  private suspend fun TestScope.failuresOf(
    story: Story,
    fail: () -> Nothing,
  ): Int {
    val changes = FakeDocuments(story.texts(this)).also { tell(story, it, story.server()) }.changes
    for (failing in 1..changes) {
      for (isRestarted in listOf(true, false)) {
        val server = story.server()
        val documents = FakeDocuments(story.texts(this))
        documents.beforeChange = { number, _ ->
          if (number == failing) {
            failures++
            fail()
          }
        }
        val name = "${story.name}, $failing of $changes fails"
        val person = tell(story, documents, server) { if (!isRestarted) goOn(name) }

        if (isRestarted) checkAfterwards(name, person, server, documents)
      }
    }
    return changes
  }

  /** The app lives in a scope of its own, which ends with it. */
  private suspend fun TestScope.tell(
    story: Story,
    documents: Documents,
    server: PlayedServer,
    afterwards: suspend Person.() -> Unit = {},
  ): Person {
    val life = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
    val person = Person(TestDevice(this, server.api, documents, life), server, documents, this)
    failures = 0
    val told =
      life.async {
        story.happens(person)
        person.afterwards()
      }
    delay(1.seconds)
    if (documents is FakeDocuments || told.isCompleted) told.await()
    life.cancel()
    person.readAgain()
    return person
  }

  private suspend fun TestScope.checkAfterwards(
    name: String,
    person: Person,
    server: PlayedServer,
    documents: FakeDocuments,
  ) {
    documents.beforeChange = { _, _ -> }
    val stored = TestDevice(this, FakeVibitsApi(), documents).also { it.journal.synchronize() }.view
    if (stored.owner == null) assertEquals(emptyJournal, stored.journal, "$name, a cache of nobody")
    val changes = server.done + stored.unsent.map { it.command }
    if (stored.loaded) assertEquals(stored.journal, changes.fold(stored.journal, ::effect), "$name, done and not shown")
    val asked = server.asked.size
    val view = TestDevice(this, server.api, documents).also { it.journal.synchronize() }.view

    if (isOfAnother(server, documents)) {
      refusals++
      assertEquals(SyncState.OtherData, view.state, name)
      assertEquals(listOf("meta"), server.asked.drop(asked), name)
      assertEquals(listOf(unsentBefore), view.unsent.map { it.command }, name)
    } else {
      person.checkAll(name, view)
    }
  }

  /** What lies on the disk says it, and not the journal that is tested. */
  private fun isOfAnother(
    server: PlayedServer,
    documents: FakeDocuments,
  ) = server.meta.account != ACCOUNT && ACCOUNT in documents.texts[DocumentName.QUEUE].orEmpty()

  /** What a person does, and what they have to see when a write fails. */
  private inner class Person(
    private val device: TestDevice,
    private val server: PlayedServer,
    private val documents: Documents,
    private val test: TestScope,
  ) {
    private val disk = (documents as? Mortal)?.documents ?: documents as FakeDocuments

    /** All that was ever sent, and by their ids those that were accepted and not given up. */
    private val made = mutableSetOf<Command>(unsentBefore)
    private val changes = mutableMapOf<String, Command>()

    /** The two of a replacement that has not answered yet: one of them has to be there. */
    private var replacing = emptySet<Command>()

    /** Everything that can be sent is, nothing that was accepted is lost, and nothing else has come about. */
    fun checkAll(
      name: String,
      view: JournalView,
    ) {
      assertEquals(SyncState.Idle, view.state, name)
      assertTrue(view.loaded, name)
      assertNull(view.unsent.nextToSend(server.journal.lists), "$name, still to send")
      assertEquals(view.unsent.fold(server.journal) { journal, entry -> effect(journal, entry.command) }, view.journal, name)
      val unsent = view.unsent.map { it.command }
      assertEquals(emptySet(), changes.values.toSet() - server.done - unsent.toSet(), "$name, lost")
      assertTrue(replacing.isEmpty() || replacing.any { it in server.done || it in unsent }, "$name, both lost")
      assertEquals(emptySet(), server.commands.toSet() + unsent - made, "$name, never made so")
    }

    /** The same app after the failure, with no restart. */
    suspend fun goOn(name: String) {
      synchronize()
      if (server.meta.account != ACCOUNT && device.view.state == SyncState.OtherData) {
        dropCopy()
        synchronize()
      }
      checkAll(name, device.view)
    }

    /** The app starts and shows what it holds, while there is no connection yet. */
    suspend fun startWithoutConnection() {
      val onMeta = server.api.onMeta
      server.api.onMeta = { noAnswer }
      device.journal.synchronize()
      server.api.onMeta = onMeta
    }

    /** The cached document does not read and no read of the server brings it, until [happens] or the app is over. */
    suspend fun without(
      name: DocumentName,
      happens: suspend Person.() -> Unit,
    ) {
      disk.beforeRead = { check(it != name) { "The disk does not answer" } }
      server.api.onDailyHabits = { noAnswer }
      server.api.onThoughts = { noAnswer }
      happens()
      readAgain()
    }

    fun readAgain() {
      disk.beforeRead = {}
      server.answerReads()
    }

    suspend fun send(command: Command) = change(command) { device.send(command) }

    suspend fun replace(
      id: String,
      command: Command,
    ) {
      val old = changes.remove(id)
      replacing = setOfNotNull(old, command)
      change(command) { device.journal.replace(id, command) }
      replacing = emptySet()
      if (old != null && command.id !in changes) changes[id] = old
    }

    suspend fun sendAgain(id: String) {
      device.journal.sendAgain(id)
      waitForPass()
    }

    suspend fun discard(id: String) {
      changes -= id
      device.journal.discard(id)
      waitForPass()
    }

    private suspend fun waitForPass() = delay(1.milliseconds)

    suspend fun dropCopy() {
      changes.clear()
      val before = device.view
      if (!device.journal.dropCopy()) assertEquals(before.owner to before.unsent, device.view.owner to device.view.unsent)
      checkView()
    }

    suspend fun synchronize() {
      val before = failures
      device.journal.synchronize()
      if (failures > before) assertEquals(SyncState.NoConnection, device.view.state)
      checkView()
    }

    /** The app shows what it would show after a restart. One that is dying does not. */
    private suspend fun checkView() {
      if (documents !is FakeDocuments) return
      val copy = FakeDocuments(documents.texts.toMutableMap()).also { it.beforeRead = documents.beforeRead }
      val restarted = TestDevice(test, FakeVibitsApi(), copy).also { it.journal.synchronize() }.view
      val view = device.view
      assertEquals(restarted, view.copy(state = restarted.state, meta = restarted.meta, passEndedAt = restarted.passEndedAt))
    }

    private suspend fun change(
      command: Command,
      happen: suspend () -> Boolean,
    ) {
      made += command
      val before = device.view
      val isKept = happen()
      if (isKept) changes[command.id] = command else assertEquals(before, device.view, "a change that was not written")
      assertTrue(isKept || failures > 0, "${command.id} is refused")
      waitForPass()
      checkView()
    }
  }

  /** The app that ends at [point]: every write and every deletion is two of them, one before and one after it. */
  private class Mortal(
    val documents: FakeDocuments,
    private val point: Int,
  ) : Documents {
    var reached = 0
      private set

    override suspend fun read(name: DocumentName): String? = documents.read(name)

    override suspend fun write(
      name: DocumentName,
      text: String,
    ) = between { documents.write(name, text) }

    override suspend fun delete(name: DocumentName) = between { documents.delete(name) }

    private suspend fun between(change: suspend () -> Unit) {
      reach()
      change()
      reach()
    }

    private suspend fun reach() {
      if (++reached >= point) awaitCancellation()
    }
  }

  private class Story(
    val name: String,
    /** What the device holds when the story begins. */
    val texts: suspend (TestScope) -> MutableMap<DocumentName, String> = { mutableMapOf() },
    val server: () -> PlayedServer = { PlayedServer(firstJournal) },
    val happens: suspend Person.() -> Unit,
  )

  private val stories =
    listOf(
      Story("a first day") {
        synchronize()
        send(marks("mark", "reading" to true))
        send(edit("edit", river, "The river was low."))
        send(newThought("thought", "One"))
        send(newList("list", base = reading, "tea"))
        send(marks("tea", "tea" to true))
        synchronize()
      },
      Story("a list with another id", texts = ::synchronized, server = ::withTheirList) {
        startWithoutConnection()
        send(newList("list", base = reading, "water"))
        send(marks("mark", "water" to true))
        synchronize()
      },
      Story("held changes", texts = ::synchronized, server = ::withTheirEdit) {
        startWithoutConnection()
        send(edit("one", river, "The river was low."))
        send(edit("two", river.copy(text = "The river was low."), "The river was dry."))
        synchronize()
        sendAgain("one")
        replace("one", edit("three", theirRiver, "The river was low."))
        synchronize()
        send(deletion("four", river))
        synchronize()
        discard("four")
      },
      Story("habits that do not read", texts = ::synchronized) {
        without(DocumentName.HABITS) {
          startWithoutConnection()
          send(marks("mark", "reading" to true))
          synchronize()
        }
      },
      Story("thoughts that do not read", texts = ::synchronized) {
        without(DocumentName.THOUGHTS) {
          startWithoutConnection()
          send(newThought("thought", "One"))
          synchronize()
        }
      },
      Story("the same account again", texts = ::synchronized) {
        startWithoutConnection()
        send(newThought("one", "One"))
        dropCopy()
        synchronize()
      },
      Story("another account", texts = ::withUnsent, server = ::ofAnotherAccount) {
        synchronize()
        dropCopy()
        synchronize()
      },
    )

  private suspend fun synchronized(test: TestScope): MutableMap<DocumentName, String> {
    val documents = FakeDocuments()
    TestDevice(test, PlayedServer(firstJournal).api, documents).journal.synchronize()
    return documents.texts
  }

  private suspend fun withUnsent(test: TestScope): MutableMap<DocumentName, String> {
    val documents = FakeDocuments(synchronized(test))
    val device = TestDevice(test, FakeVibitsApi(), documents).also { it.journal.synchronize() }
    device.send(unsentBefore)
    return documents.texts
  }

  private fun withTheirList() =
    PlayedServer(firstJournal.copy(lists = listOf(reading, habitList("2027-01-05T06:00:00Z", "water" to "water"))))

  private fun withTheirEdit() = PlayedServer(firstJournal.copy(thoughts = listOf(theirRiver)))

  private fun ofAnotherAccount() = PlayedServer().also { it.meta = goodMeta.copy(account = "account-2") }

  private companion object {
    /** Of the first account, in the story of another one. */
    val unsentBefore = newThought("unsent", "Unsent")
    val theirRiver = river.copy(text = "The river was very high.")
  }
}
