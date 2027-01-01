package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.journal.domain.JournalLogTags
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.thought
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ServerJournalPassTest {
  private val documents = FakeDocuments()
  private val server = PlayedServer(firstJournal)

  @Test
  fun `when a pass runs then it asks meta and sends the queue and makes the two reads`() =
    runTest {
      val device = synchronized()
      device.send(newThought("one", "One"))
      device.send(marks("two", "reading" to true))
      val asked = server.asked.size

      device.journal.synchronize()

      assertEquals(listOf("meta", "one", "two", "dailyHabits", "thoughts"), server.asked.drop(asked))
      assertEquals(SyncState.Idle, device.view.state)
      assertEquals(server.journal, device.view.journal)
      assertEquals(goodMeta, device.view.meta)
      assertEquals(emptyList(), device.view.unsent)
    }

  @Test
  fun `when a pass is asked for while one runs then one more follows and both callers wait for it`() =
    runTest {
      val device = TestDevice(this, server.api, documents)
      server.api.onMeta = {
        delay(1.seconds)
        Answer.Done(goodMeta)
      }
      val first = async { device.journal.synchronize() }
      runCurrent()
      assertEquals(SyncState.Running, device.view.state)
      val others = List(2) { async { device.journal.synchronize() } }
      delay(1.5.seconds)
      assertEquals(listOf("meta", "dailyHabits", "thoughts", "meta"), server.asked)
      assertEquals(List(3) { false }, (others + first).map { it.isCompleted })

      (others + first).forEach { it.await() }

      assertEquals(2_000, currentTime)
      assertEquals(listOf("meta", "dailyHabits", "thoughts", "meta", "dailyHabits", "thoughts"), server.asked)
      assertEquals(SyncState.Idle, device.view.state)
    }

  @Test
  fun `when the caller is cancelled then the pass goes on to its end`() =
    runTest {
      val device = TestDevice(this, server.api, documents)
      server.api.onMeta = {
        delay(1.seconds)
        Answer.Done(goodMeta)
      }
      val caller = async { device.journal.synchronize() }
      runCurrent()

      caller.cancel()
      delay(2.seconds)

      assertEquals(SyncState.Idle, device.view.state)
      assertEquals(firstJournal, device.view.journal)
    }

  @Test
  fun `when the address and the key change during a pass then it keeps its own and the next one takes the new`() =
    runTest {
      val old = Credentials("https://vibits.example", "key")
      val new = Credentials("https://vibits.example", "new key")
      val device = synchronized()
      device.send(newThought("one", "One"))
      server.api.onSend = {
        device.connection = new
        async { device.journal.synchronize() }
        delay(1.seconds)
        server.carryOut(it)
      }
      val asked = server.api.asked.size

      device.journal.synchronize()

      val wanted =
        listOf("meta", "one", "dailyHabits", "thoughts").map { it to old } + listOf("meta", "dailyHabits", "thoughts").map { it to new }
      assertEquals(wanted, server.api.asked.drop(asked))
    }

  @Test
  fun `when a command is done then its answer is in the cache before its entry leaves the queue`() =
    runTest {
      val device = synchronized()
      device.send(newThought("one", "One"))
      device.send(marks("two", "reading" to true))
      val changed = mutableListOf<DocumentName>()
      documents.beforeChange = { _, name -> changed += name }

      device.journal.synchronize()

      val wanted = listOf(DocumentName.THOUGHTS, DocumentName.QUEUE, DocumentName.HABITS, DocumentName.QUEUE)
      assertEquals(wanted, changed)
    }

  @Test
  fun `when the answer differs from the effect then the cache has the answer`() =
    runTest {
      val device = synchronized()
      server.api.onDailyHabits = { noAnswer }
      server.api.onThoughts = { noAnswer }
      device.send(newThought("one", "One"))
      device.send(marks("two", "reading" to true))
      device.send(marks("four", "water" to true, date = "2027-01-04"))
      device.send(edit("three", river, "The river was low."))
      server.journal =
        firstJournal.copy(
          days = listOf(day("2027-01-03", "running"), day("2027-01-04", "running"), day("2027-01-05", "water")),
          thoughts = listOf(river.copy(hiddenContent = true)),
        )

      device.journal.synchronize()

      assertEquals(listOf(day("2027-01-04", "running", "water"), day("2027-01-05", "water", "reading")), device.view.journal.days)
      assertEquals(
        listOf(river.copy(text = "The river was low.", hiddenContent = true), thoughtOf("one", "One")),
        device.view.journal.thoughts,
      )
    }

  @Test
  fun `when a new list is answered with another id then the list that is there is shown and later entries about mine are held`() =
    runTest {
      val device = synchronized()
      val theirs = habitList("2027-01-05T06:00:00Z", "water" to "water")
      server.journal = firstJournal.copy(lists = listOf(reading, theirs))
      server.api.onDailyHabits = { noAnswer }
      val mine = newList("one", base = reading, "water")
      device.send(mine)
      device.send(mine.copy(id = "two", since = null, habits = emptyList(), base = mine.habits))

      device.journal.synchronize()

      assertEquals(listOf(reading, theirs), device.view.journal.lists)
      assertEquals(listOf("two" to true), device.view.unsent.map { it.command.id to (it.error != null) })
    }

  @Test
  fun `when a command is held then it keeps the error as it came and only those about the same thing wait`() =
    runTest {
      val device = synchronized()
      device.send(edit("one", river, "The river was low."))
      device.send(edit("two", river.copy(text = "The river was low."), "The river was dry."))
      device.send(newThought("three", "Three"))
      server.api.onSend = { if (it.id == "one") Answer.Held(strangeError) else server.carryOut(it) }

      device.journal.synchronize()

      assertEquals(listOf("one" to strangeError, "two" to null), device.view.unsent.map { it.command.id to it.error })
      assertEquals(listOf("three"), server.commands.map { it.id })
      assertEquals(SyncState.Idle, device.view.state)
      val restarted = TestDevice(this, FakeVibitsApi(), documents).also { it.journal.synchronize() }
      assertEquals(device.view.unsent, restarted.view.unsent)
    }

  @Test
  fun `when a request fails then the pass ends with the state of its answer`() =
    runTest {
      val asksMeta = listOf("meta")
      val sends = asksMeta + "one"
      val readsHabits = sends + listOf("two", "dailyHabits")
      val readsAll = readsHabits + "thoughts"
      val held = Answer.Held(strangeError)
      val cases =
        listOf<Case>(
          Case("meta key", left = 2, asksMeta, SyncState.Key) { onMeta = { Answer.Key } },
          Case("meta later", left = 2, asksMeta, SyncState.NoConnection) { onMeta = { noAnswer } },
          Case("meta without an account", left = 2, asksMeta, SyncState.NoConnection) {
            onMeta =
              { Answer.Done(goodMeta.copy(account = null)) }
          },
          Case("storage", left = 2, asksMeta, SyncState.Storage("busy")) { onMeta = { Answer.Done(Meta(1, "1.0.0", "busy", null, null)) } },
          Case("command key", left = 2, sends, SyncState.Key) { onSend = { Answer.Key } },
          Case("command later", left = 2, sends, SyncState.NoConnection) { onSend = { noAnswer } },
          Case("command held", left = 2, readsAll, SyncState.Idle, error = strangeError) { onSend = { held } },
          Case("command done", left = 0, readsAll, SyncState.Idle) {},
          Case("first read key", left = 0, readsHabits, SyncState.Key) { onDailyHabits = { Answer.Key } },
          Case("first read later", left = 0, readsAll, SyncState.NoConnection) { onDailyHabits = { noAnswer } },
          Case("first read held", left = 0, readsAll, SyncState.NoConnection) { onDailyHabits = { held } },
          Case("second read key", left = 0, readsAll, SyncState.Key) { onThoughts = { Answer.Key } },
          Case("second read later", left = 0, readsAll, SyncState.NoConnection) { onThoughts = { noAnswer } },
          Case("first read later and second key", left = 0, readsAll, SyncState.Key) {
            onDailyHabits = { noAnswer }
            onThoughts = { Answer.Key }
          },
        )
      cases.forEach { case ->
        val played = PlayedServer(firstJournal)
        val stored = FakeDocuments()
        val device = TestDevice(this, played.api, stored).also { it.journal.synchronize() }
        device.send(newThought("one", "One"))
        device.send(newThought("two", "Two"))
        val asked = played.asked.size
        val unsent = device.view.unsent
        played.api.apply(case.happen)

        device.journal.synchronize()

        assertEquals(case.asked, played.asked.drop(asked), case.name)
        assertEquals(case.state, device.view.state, case.name)
        assertEquals(unsent.takeLast(case.left).map { it.copy(error = case.error) }, device.view.unsent, case.name)
        val restarted = TestDevice(this, FakeVibitsApi(), stored).also { it.journal.synchronize() }
        assertEquals(device.view.unsent, restarted.view.unsent, "${case.name}, after a restart")
      }
    }

  @Test
  fun `when a read fails then its document stays and the other one is still replaced`() =
    runTest {
      val device = synchronized()
      val later = firstJournal.copy(days = emptyList(), thoughts = emptyList())
      server.journal = later
      val onDailyHabits = server.api.onDailyHabits

      server.api.onDailyHabits = { noAnswer }
      device.journal.synchronize()
      assertEquals(firstJournal.copy(thoughts = emptyList()), device.view.journal)

      server.api.onDailyHabits = onDailyHabits
      server.api.onThoughts = { noAnswer }
      server.journal = later.copy(thoughts = listOf(river))
      device.journal.synchronize()
      assertEquals(later, device.view.journal)
      assertEquals(SyncState.NoConnection, device.view.state)
    }

  @Test
  fun `when a read brings the list that an entry waited for then one more pass sends it`() =
    runTest {
      val device = synchronized()
      device.send(newList("list", base = reading, "water"))
      device.send(marks("mark", "water" to true))
      server.api.onSend = { if (it.id == "list") Answer.Held(strangeError) else server.carryOut(it) }
      device.journal.synchronize()
      assertEquals(emptyList(), server.commands)

      server.journal = firstJournal.copy(lists = listOf(reading, habitList("2027-01-05T06:00:00Z", "water" to "Water", "tea" to "Tea")))
      val asked = server.asked.size
      device.journal.synchronize()

      assertEquals(listOf("meta", "dailyHabits", "thoughts", "meta", "mark", "dailyHabits", "thoughts"), server.asked.drop(asked))
      assertEquals(listOf("list"), device.view.unsent.map { it.command.id })
    }

  @Test
  fun `when the list that an entry waited for comes together with another change then the pass follows all the same`() =
    runTest {
      val device = synchronized()
      device.send(newList("list", base = reading, "water"))
      device.send(marks("mark", "water" to true))
      server.api.onSend = { if (it.id == "list") Answer.Held(strangeError) else server.carryOut(it) }
      device.journal.synchronize()
      server.journal = firstJournal.copy(lists = listOf(reading, habitList("2027-01-05T06:00:00Z", "water" to "Water", "tea" to "Tea")))
      val onDailyHabits = server.api.onDailyHabits
      server.api.onDailyHabits = {
        if (server.commands.isEmpty()) device.send(newThought("other", "Other"))
        onDailyHabits()
      }

      device.journal.synchronize()

      assertEquals(listOf("mark", "other"), server.commands.map { it.id })
    }

  @Test
  fun `when an entry is made during the read that brings its list then the pass that sends it follows at once`() =
    runTest {
      val device = synchronized()
      device.send(newList("list", base = reading, "water"))
      server.api.onSend = { if (it.id == "list") Answer.Held(strangeError) else server.carryOut(it) }
      device.journal.synchronize()
      server.journal = firstJournal.copy(lists = listOf(reading, habitList("2027-01-05T06:00:00Z", "water" to "Water", "tea" to "Tea")))
      val onDailyHabits = server.api.onDailyHabits
      server.api.onDailyHabits = {
        if (server.commands.isEmpty()) device.send(marks("mark", "water" to true))
        onDailyHabits()
      }

      device.journal.synchronize()

      assertEquals(listOf("mark"), server.commands.map { it.id })
    }

  @Test
  fun `when a request ends with a cancellation of its own then the pass ends without a connection and the journal goes on`() =
    runTest {
      val closed: suspend () -> Nothing = { throw CancellationException("The client was closed") }
      val timeout: suspend () -> Nothing = { withTimeout(1.seconds) { awaitCancellation() } }
      for (failure in listOf(closed, timeout)) {
        val readsAll = listOf("meta", "one", "dailyHabits", "thoughts")
        val requests =
          listOf<Pair<List<String>, FakeVibitsApi.() -> Unit>>(
            readsAll.take(1) to { onMeta = { failure() } },
            readsAll.take(2) to { onSend = { failure() } },
            readsAll to { onDailyHabits = { failure() } },
            readsAll to { onThoughts = { failure() } },
          )
        requests.forEachIndexed { index, (asks, fail) ->
          val played = PlayedServer(firstJournal)
          val device = TestDevice(this, played.api).also { it.journal.synchronize() }
          device.send(newThought("one", "One"))
          val good = PlayedServer(firstJournal)
          val asked = played.asked.size
          played.api.fail()

          device.journal.synchronize()
          assertEquals(asks, played.asked.drop(asked), "request $index")
          assertEquals(SyncState.NoConnection, device.view.state, "request $index")
          val endedAt = device.view.passEndedAt

          played.api.onMeta = good.api.onMeta
          played.api.onSend = good.api.onSend
          played.api.onDailyHabits = good.api.onDailyHabits
          played.api.onThoughts = good.api.onThoughts
          delay(4.seconds)
          assertEquals(endedAt, device.view.passEndedAt, "request $index")
          delay(2.seconds)
          assertEquals(SyncState.Idle, device.view.state, "request $index")
        }
      }
    }

  @Test
  fun `when one more pass was asked for and the running one is cancelled by its request then it follows at once`() =
    runTest {
      val device = TestDevice(this, server.api, documents)
      val onMeta = server.api.onMeta
      server.api.onMeta = {
        server.api.onMeta = onMeta
        delay(1.seconds)
        throw CancellationException("The client was closed")
      }
      launch { device.journal.synchronize() }
      runCurrent()
      launch { device.journal.synchronize() }
      delay(2.seconds)

      assertEquals(SyncState.Idle, device.view.state)
    }

  @Test
  fun `when a change is sent during the reads then it waits for its own delay`() =
    runTest {
      val device = synchronized()
      val onDailyHabits = server.api.onDailyHabits
      server.api.onDailyHabits = {
        if (device.view.unsent.isEmpty() && server.commands.isEmpty()) device.send(newThought("one", "One"))
        onDailyHabits()
      }

      device.journal.synchronize()

      assertEquals(emptyList(), server.commands)
      assertEquals(listOf("one"), device.view.unsent.map { it.command.id })
    }

  @Test
  fun `when no read ever answers then the view still follows the answers to the commands`() =
    runTest {
      val device = synchronized()
      server.api.onDailyHabits = { noAnswer }
      server.api.onThoughts = { noAnswer }
      val list = newList("one", base = reading, "water")
      listOf(
        list,
        marks("two", "water" to true, "reading" to true),
        marks("three", "water" to false, "reading" to false),
        list.copy(id = "four", since = null, habits = list.habits + Habit("tea", "Tea", "#FF9800"), base = list.habits),
        edit("five", river, "The river was low."),
        deletion("six", river.copy(text = "The river was low.")),
        newThought("seven", "Seven"),
      ).forEach {
        assertTrue(device.send(it))
        device.journal.synchronize()

        assertEquals(server.journal, device.view.journal, it.id)
        assertEquals(SyncState.NoConnection, device.view.state)
        assertEquals(emptyList(), device.view.unsent)
      }
      assertTrue(device.view.loaded)
      assertEquals(firstJournal.days, device.view.journal.days)
    }

  @Test
  fun `when a pass ends then the view says when`() =
    runTest {
      val device = TestDevice(this, server.api, documents)
      val ends = listOf(Answer.Done(goodMeta), Answer.Key, noAnswer, Answer.Done(goodMeta.copy(account = "account-2")))
      ends.forEachIndexed { index, answer ->
        server.api.onMeta = {
          delay(1.seconds)
          answer
        }
        device.journal.synchronize()
        assertEquals(startOfTest + (1_000L * (index + 1)).milliseconds, device.view.passEndedAt)
      }
    }

  @Test
  fun `when the answer to a command is lost then the same id and content go out again`() =
    runTest {
      val device = synchronized()
      val command = newThought("one", "One")
      device.send(command)
      server.api.onSend = {
        server.carryOut(it)
        noAnswer
      }
      device.journal.synchronize()
      assertEquals(SyncState.NoConnection, device.view.state)
      assertEquals(listOf(command), device.view.unsent.map { it.command })

      server.api.onSend = server::carryOut
      device.journal.synchronize()

      assertEquals(listOf<Command>(command, command), server.commands)
      assertEquals(server.journal, device.view.journal)
      assertEquals(listOf(river, thoughtOf("one", "One")), server.journal.thoughts)
    }

  @Test
  fun `when a pass ends or a write fails then the log says how and never what`() =
    runTest {
      Log.clear()
      val device = synchronized()
      documents.beforeChange = { _, _ -> error("secret-text") }
      device.send(newThought("one", "secret-text"))
      documents.beforeChange = { _, _ -> }
      device.send(newThought("one", "secret-text"))
      server.api.onSend = { Answer.Held(conflict(JsonPrimitive("secret-text"))) }
      device.journal.synchronize()
      documents.texts[DocumentName.THOUGHTS] = "secret-text"
      server.meta = goodMeta.copy(storage = "busy", account = null)
      TestDevice(this, server.api, documents).journal.synchronize()

      val lines =
        Log.logs
          .filter { it.tag == JournalLogTags.JOURNAL }
          .map { it.message }
          .reversed()
      val wanted =
        listOf(
          "A pass ended: Idle",
          "QUEUE was not written: IllegalStateException",
          "A pass ended: Idle",
          "THOUGHTS does not read: JsonDecodingException",
          "A pass ended: Storage(reason=busy)",
        )
      assertEquals(wanted, lines)
      assertFalse(Log.export().contains("secret-text"))
    }

  @Test
  fun `when the storage is down then the log names only a reason of the contract`() =
    runTest {
      val known = listOf("unreachable", "refused", "unexpected", "limited", "busy", "disk")
      Log.clear()
      for (reason in known + "secret-text") {
        server.meta = goodMeta.copy(storage = reason, account = null)
        TestDevice(this, server.api).journal.synchronize()
      }

      val lines = Log.logs.map { it.message }.reversed()
      assertEquals((known + "other").map { "A pass ended: Storage(reason=$it)" }, lines)
    }

  private suspend fun TestScope.synchronized() = TestDevice(this, server.api, documents).also { it.journal.synchronize() }

  private fun thoughtOf(
    id: String,
    text: String,
  ) = thought(text, "2027-01-05T07:00:00Z", id = "thought of $id")

  private class Case(
    val name: String,
    /** How many of the two commands stay in the queue. */
    val left: Int,
    val asked: List<String>,
    val state: SyncState,
    val error: JsonObject? = null,
    val happen: FakeVibitsApi.() -> Unit,
  )
}
