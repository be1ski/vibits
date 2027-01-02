package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import space.be1ski.vibits.feature.journal.domain.Kept
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ServerJournalAccountTest {
  private val documents = FakeDocuments()
  private val server = PlayedServer(firstJournal)
  private val otherJournal = journal(thoughts = listOf(thought("Another account.", "2027-01-01T10:00:00Z")))

  @Test
  fun `when the first meta answers then its account is stored with the queue before anything is read`() =
    runTest {
      server.api.onThoughts = { noAnswer }
      documents.beforeChange = { _, _ -> error("The disk does not answer") }
      val device = synchronized()
      assertEquals(listOf("meta"), server.asked)
      assertEquals(null to SyncState.NoConnection, device.view.owner to device.view.state)

      documents.beforeChange = { _, _ -> }
      var ownerAtFirstRead: String? = null
      server.api.onDailyHabits = {
        ownerAtFirstRead = restarted().view.owner
        noAnswer
      }
      device.journal.synchronize()

      assertEquals(ACCOUNT, ownerAtFirstRead)
      assertEquals(ACCOUNT, device.view.owner)
      assertEquals(setOf(DocumentName.QUEUE), documents.texts.keys)
    }

  @Test
  fun `when the account behind the address is another then nothing is sent or read or changed`() =
    runTest {
      val device = synchronized()
      device.send(newThought("one", "One"))
      val before = device.view
      val texts = documents.texts.toMap()
      val asked = server.asked.size
      goToOtherAccount()

      device.journal.synchronize()

      assertEquals(listOf("meta"), server.asked.drop(asked))
      assertEquals(before.copy(state = SyncState.OtherData, meta = server.meta, passEndedAt = device.view.passEndedAt), device.view)
      assertEquals(texts, documents.texts.toMap())
    }

  @Test
  fun `when no pass may run then the account and the number of unsent changes are still told`() =
    runTest {
      assertEquals(Kept(account = null, unsent = 0), TestDevice(this, server.api, documents).journal.kept())
      val device = synchronized()
      device.send(newThought("one", "One"))
      device.send(newThought("two", "Two"))
      val asked = server.asked

      val offline = TestDevice(this, server.api, documents).also { it.connection = null }

      assertEquals(Kept(ACCOUNT, unsent = 2), offline.journal.kept())
      assertEquals(asked, server.asked)
      assertFalse(offline.view.loaded)
    }

  @Test
  fun `when the copy is dropped then the cache goes first and the queue last and the journal is as new`() =
    runTest {
      val device = synchronized()
      device.send(newThought("one", "One"))
      goToOtherAccount()
      device.journal.synchronize()
      val deleted = mutableListOf<DocumentName>()
      documents.beforeChange = { _, name -> deleted += name }

      assertTrue(device.journal.dropCopy())

      assertEquals(listOf(DocumentName.HABITS, DocumentName.THOUGHTS, DocumentName.QUEUE), deleted)
      assertEquals(emptyMap(), documents.texts.toMap())
      assertEquals(unreadView.copy(passEndedAt = startOfTest), device.view)
      assertEquals(Kept(account = null, unsent = 0), device.journal.kept())

      device.journal.synchronize()
      assertEquals("account-2", device.view.owner)
      assertEquals(otherJournal, device.view.journal)
      assertEquals(emptyList(), server.commands)
    }

  @Test
  fun `when nobody starts a pass after the copy was dropped then one starts after 5 seconds`() =
    runTest {
      for (last in listOf(noAnswer, Answer.Done(goodMeta.copy(account = "account-2")))) {
        val played = PlayedServer(firstJournal)
        val device = TestDevice(this, played.api).also { it.journal.synchronize() }
        val onMeta = played.api.onMeta
        played.api.onMeta = { last }
        device.journal.synchronize()
        device.journal.dropCopy()
        played.api.onMeta = onMeta
        val asked = played.asked.size

        delay(4.seconds)
        assertEquals(asked, played.asked.size)
        delay(2.seconds)

        assertEquals(firstJournal to SyncState.Idle, device.view.journal to device.view.state)
      }
    }

  @Test
  fun `when a deletion fails then the rest stays with its account and the question comes again and dropping can be repeated`() =
    runTest {
      for (failing in 1..3) {
        val stored = FakeDocuments()
        val played = PlayedServer(firstJournal)
        val device = TestDevice(this, played.api, stored).also { it.journal.synchronize() }
        device.send(newThought("one", "One"))
        played.meta = goodMeta.copy(account = "account-2")
        device.journal.synchronize()
        val first = stored.changes + 1
        stored.beforeChange = { number, _ -> check(number != first + failing - 1) { "The disk does not answer" } }

        assertFalse(device.journal.dropCopy())

        assertEquals(
          DocumentName.entries
            .take(3)
            .drop(failing - 1)
            .toSet(),
          stored.texts.keys,
          "deletion $failing",
        )
        assertEquals(failing == 1, device.view.loaded)
        assertEquals(Triple(ACCOUNT, SyncState.OtherData, 1), Triple(device.view.owner, device.view.state, device.view.unsent.size))

        device.journal.synchronize()
        assertEquals(SyncState.OtherData, device.view.state)
        assertTrue(device.journal.dropCopy())
        assertEquals(emptyMap(), stored.texts.toMap())
      }
    }

  @Test
  fun `when the queue does not read then the copy can still be dropped`() =
    runTest {
      synchronized()
      documents.texts[DocumentName.QUEUE] = "<html>"
      val device = synchronized()
      assertEquals(SyncState.Unreadable, device.view.state)

      assertTrue(device.journal.dropCopy())
      device.journal.synchronize()

      assertEquals(SyncState.Idle, device.view.state)
      assertEquals(firstJournal, device.view.journal)
    }

  @Test
  fun `when the copy is dropped then the pass that runs ends and a change that waits behind it is refused`() =
    runTest {
      val device = synchronized()
      val onThoughts = server.api.onThoughts
      server.api.onThoughts = {
        delay(5.seconds)
        onThoughts()
      }
      val pass = async { device.journal.synchronize() }
      runCurrent()
      documents.beforeChange = { _, _ -> delay(1.seconds) }

      val isDropped = async { device.journal.dropCopy() }
      runCurrent()
      val isSent = async { device.send(newThought("one", "One")) }

      assertTrue(isDropped.await())
      assertFalse(isSent.await())
      pass.await()
      server.api.onMeta = { noAnswer }
      delay(20.seconds)
      assertEquals(emptyMap(), documents.texts.toMap())
      assertEquals(emptyJournal, device.view.journal)
    }

  @Test
  fun `when a change waits while the app goes over to another account then it never reaches that one`() =
    runTest {
      val device = synchronized()
      goToOtherAccount()
      documents.beforeChange = { _, _ -> delay(1.seconds) }

      val isDropped = async { device.journal.dropCopy() }
      runCurrent()
      val isSent = async { device.send(marks("late", "reading" to true)) }
      runCurrent()
      assertEquals(ACCOUNT, device.view.owner)
      device.journal.synchronize()

      assertTrue(isDropped.await())
      assertFalse(isSent.await())
      assertFalse("late" in server.asked)
      assertEquals(otherJournal to emptyList(), device.view.journal to device.view.unsent)
    }

  @Test
  fun `when another pair was saved then the pass of the old one ends and nothing it still gets is taken`() =
    runTest {
      val device = synchronized()
      device.send(newThought("one", "One"))
      val answer = CompletableDeferred<Unit>()
      server.api.onSend = {
        withContext(NonCancellable) { answer.await() }
        server.carryOut(it)
      }
      val pass = async { device.journal.synchronize() }
      runCurrent()
      val changes = documents.changes

      val end = launch { device.journal.endPass() }
      runCurrent()
      answer.complete(Unit)
      end.join()
      pass.await()

      assertEquals(changes, documents.changes)
      assertEquals(listOf("one"), device.view.unsent.map { it.command.id })
      assertEquals(listOf("meta", "one"), server.asked.takeLast(2))
      assertEquals(SyncState.NoConnection, device.view.state)
    }

  @Test
  fun `when the pass of the old pair gets no answer after its end then it asks nothing more`() =
    runTest {
      val device = synchronized()
      val answer = CompletableDeferred<Unit>()
      server.api.onDailyHabits = {
        withContext(NonCancellable) { answer.await() }
        noAnswer
      }
      val pass = async { device.journal.synchronize() }
      runCurrent()
      val end = launch { device.journal.endPass() }
      runCurrent()

      answer.complete(Unit)
      end.join()
      pass.await()

      assertEquals("dailyHabits", server.asked.last())
    }

  @Test
  fun `when the app ends during a request then a late answer is not taken and nothing more is asked`() =
    runTest {
      val life = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
      val device = TestDevice(this, server.api, documents, life).also { it.journal.synchronize() }
      device.send(newThought("one", "One"))
      device.send(newThought("two", "Two"))
      server.api.onSend = {
        withContext(NonCancellable) { delay(1.seconds) }
        server.carryOut(it)
      }
      launch { device.journal.synchronize() }
      runCurrent()
      val changes = documents.changes

      life.cancel()
      delay(5.seconds)

      assertEquals("one", server.asked.last())
      assertEquals(changes, documents.changes)
    }

  @Test
  fun `when the app ends while an answer is written then the write is finished and nothing more is asked`() =
    runTest {
      val life = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
      val device = TestDevice(this, server.api, documents, life)
      documents.beforeChange = { _, name -> if (name == DocumentName.HABITS) delay(1.seconds) }
      launch { device.journal.synchronize() }
      runCurrent()

      life.cancel()
      delay(5.seconds)

      assertEquals(listOf("meta", "dailyHabits"), server.asked)
      assertEquals(setOf(DocumentName.QUEUE, DocumentName.HABITS), documents.texts.keys)
    }

  @Test
  fun `when the copy is dropped slowly then the start of the caller is still the only one`() =
    runTest {
      val device = synchronized()
      documents.beforeChange = { _, _ -> delay(2.seconds) }
      device.journal.dropCopy()
      documents.beforeChange = { _, _ -> }
      val asked = server.asked.size

      device.journal.synchronize()
      delay(20.seconds)

      assertEquals(listOf("meta", "dailyHabits", "thoughts"), server.asked.drop(asked))
    }

  @Test
  fun `when the copy is dropped then no start of before is left and the pauses begin anew`() =
    runTest {
      val starts = mutableListOf<Long>()
      val device = synchronized()
      server.api.onMeta = {
        starts += currentTime / 1_000
        noAnswer
      }
      repeat(2) { device.journal.synchronize() }
      starts.clear()
      device.send(newThought("one", "One"))
      delay(9.seconds)
      device.journal.dropCopy()
      delay(3.seconds)
      assertEquals(emptyList(), starts)

      device.journal.synchronize()
      delay(36.seconds)
      assertEquals(listOf<Long>(12, 17, 47), starts)
    }

  @Test
  fun `when the running pass is ended then it counts as an end and the next one starts at once or after 5 seconds`() =
    runTest {
      val device = TestDevice(this, server.api, documents)
      val onMeta = server.api.onMeta
      server.api.onMeta = {
        delay(30.seconds)
        onMeta()
      }
      val pass = async { device.journal.synchronize() }
      delay(2.seconds)
      device.journal.endPass()
      pass.await()
      assertEquals(startOfTest + 2.seconds, device.view.passEndedAt)

      server.api.onMeta = onMeta
      val asked = server.asked.size
      delay(4.seconds)
      assertEquals(asked, server.asked.size)
      delay(2.seconds)
      assertEquals(listOf("meta", "dailyHabits", "thoughts"), server.asked.drop(asked))
    }

  @Test
  fun `when no pass runs then ending one changes nothing but a pass follows after 5 seconds`() =
    runTest {
      val device = synchronized()
      server.meta = goodMeta.copy(account = "account-2")
      device.journal.synchronize()
      val before = device.view
      server.meta = goodMeta
      delay(1.seconds)

      device.journal.endPass()
      assertEquals(before, device.view)
      delay(4.seconds)
      assertEquals(before, device.view)

      delay(2.seconds)
      assertEquals(SyncState.Idle, device.view.state)
    }

  private fun goToOtherAccount() {
    server.meta = goodMeta.copy(account = "account-2")
    server.journal = otherJournal
  }

  /** The app after a restart without a server. */
  private suspend fun TestScope.restarted() = TestDevice(this, FakeVibitsApi(), documents).also { it.journal.synchronize() }

  private suspend fun TestScope.synchronized() = TestDevice(this, server.api, documents).also { it.journal.synchronize() }
}
