package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ServerJournalQueueTest {
  private val documents = FakeDocuments()
  private val server = PlayedServer(firstJournal)

  @Test
  fun `when a change is sent then it is written before the answer and shown with it`() =
    runTest {
      val device = synchronized()
      val before = device.view
      val disk = CompletableDeferred<Unit>()
      documents.beforeChange = { _, _ -> disk.await() }

      val answer = async { device.send(marks("water", "reading" to true)) }
      runCurrent()
      assertFalse(answer.isCompleted)
      assertEquals(before, device.view)

      disk.complete(Unit)
      assertTrue(answer.await())
      assertEquals(listOf("water"), device.view.unsent.map { it.command.id })
      assertEquals(
        moment("2027-01-05T08:00:00Z"),
        device.view.unsent
          .single()
          .madeAt,
      )
      assertEquals(listOf(day("2027-01-04", "reading"), day("2027-01-05", "reading")), device.view.journal.days)
      assertEquals(device.view.unsent, restarted().unsent)
    }

  @Test
  fun `when the write of a change fails then the answer is false and the view stays`() =
    runTest {
      val device = synchronized()
      val before = device.view
      documents.beforeChange = { _, _ -> error("The disk is full") }

      assertFalse(device.send(marks("water", "reading" to true)))

      assertEquals(before, device.view)
      assertEquals(emptyList(), restarted().unsent)
    }

  @Test
  fun `when the owner is another or none then the answer is false and nothing is written`() =
    runTest {
      val device = synchronized()
      val changes = documents.changes

      assertFalse(device.journal.send(newThought("one", "One"), owner = "account-2"))
      assertFalse(device.journal.send(newThought("two", "Two"), owner = null))
      assertEquals(changes, documents.changes)

      val fresh = FakeDocuments()
      assertFalse(TestDevice(this, FakeVibitsApi(), fresh).journal.send(newThought("one", "One"), owner = null))
      assertEquals(0, fresh.changes)
    }

  @Test
  fun `when an old habit has an id that no new one can have then the edit of its list goes out with it`() =
    runTest {
      val old = habitList("2026-12-01T07:00:00Z", "c#" to "Old", "" to "Older")
      server.journal = journal(lists = listOf(old))
      val device = synchronized()
      val edit = PutHabitList("edit", old.id, since = null, old.habits.map { it.copy(label = "New") }, base = old.habits)

      assertTrue(device.send(edit))
      device.journal.synchronize()

      assertEquals(listOf(old.copy(habits = edit.habits)), server.journal.lists)
      assertEquals(emptyList(), device.view.unsent)
    }

  @Test
  fun `when the view shows some of the marks already then only the others are kept`() =
    runTest {
      val device = synchronized()
      device.send(marks("first", "reading" to true))

      assertTrue(device.send(marks("second", "reading" to true, "water" to false, "running" to true)))
      assertTrue(device.send(marks("third", "reading" to false)))

      val kept = listOf(marks("first", "reading" to true), marks("second", "running" to true), marks("third", "reading" to false))
      assertEquals(kept, device.view.unsent.map { it.command })
    }

  @Test
  fun `when the view shows all of the marks already then the answer is true and nothing is written`() =
    runTest {
      val device = synchronized()
      val changes = documents.changes
      val before = device.view

      assertTrue(device.send(marks("same", "reading" to true, "water" to false, date = "2027-01-04")))

      assertEquals(changes, documents.changes)
      assertEquals(before, device.view)
    }

  @Test
  fun `when a mark stands as an unchecked box then it is not done and can be set`() =
    runTest {
      val day = day("2027-01-05").copy(marks = listOf(Mark("water", done = false)))
      server.journal = firstJournal.copy(days = listOf(day))
      val device = synchronized()

      assertTrue(device.send(marks("one", "water" to false)))
      assertTrue(device.send(marks("two", "water" to true)))

      assertEquals(listOf("two"), device.view.unsent.map { it.command.id })
    }

  @Test
  fun `when the view is not loaded then all marks are kept`() =
    runTest {
      server.api.onThoughts = { noAnswer }
      val device = synchronized()

      assertTrue(device.send(marks("same", "reading" to true, date = "2027-01-04")))

      assertEquals(listOf(marks("same", "reading" to true, date = "2027-01-04")), device.view.unsent.map { it.command })
    }

  @Test
  fun `when the caller is cancelled in the middle of a write then the view shows what is written`() =
    runTest {
      val device = synchronized()
      val disk = CompletableDeferred<Unit>()
      documents.beforeChange = { _, _ -> disk.await() }
      val caller = launch { device.send(newThought("one", "One")) }
      runCurrent()

      caller.cancel()
      disk.complete(Unit)
      caller.join()

      assertEquals(listOf("one"), device.view.unsent.map { it.command.id })
      assertEquals(device.view.unsent, restarted().unsent)
    }

  @Test
  fun `when the caller is cancelled before its turn then nothing is written`() =
    runTest {
      val device = synchronized()
      val disk = CompletableDeferred<Unit>()
      documents.beforeChange = { _, _ -> disk.await() }
      launch { device.send(newThought("one", "One")) }
      val second = launch { device.send(newThought("two", "Two")) }
      runCurrent()

      second.cancel()
      disk.complete(Unit)
      second.join()
      launch {
        cancel()
        device.send(newThought("three", "Three"))
      }
      runCurrent()

      assertEquals(listOf("one"), device.view.unsent.map { it.command.id })
    }

  @Test
  fun `when two changes are sent side by side within one second then both stay in their order`() =
    runTest {
      val device = synchronized()
      documents.beforeChange = { _, _ -> delay(300) }

      val first = async { device.send(newThought("one", "One")) }
      val second = async { device.send(newThought("two", "Two")) }

      assertTrue(first.await() && second.await())
      assertEquals(listOf("one", "two"), device.view.unsent.map { it.command.id })
      assertEquals(device.view.unsent, restarted().unsent)
    }

  @Test
  fun `when a change is sent while an answer is taken then it stays as well`() =
    runTest {
      val device = synchronized()
      device.send(newThought("one", "One"))
      val answerTaken = documents.changes + 1
      documents.beforeChange = { number, _ ->
        if (number == answerTaken) {
          launch { device.send(newThought("two", "Two")) }
          delay(100)
        }
      }
      server.api.onThoughts = { noAnswer }

      device.journal.synchronize()

      assertEquals(listOf("one", "two"), server.commands.map { it.id })
      assertEquals(
        listOf("The river was high.", "One", "Two"),
        device.view.journal.thoughts
          .map { it.text },
      )
      assertEquals(emptyList(), restarted().unsent)
    }

  @Test
  fun `when a held command is sent again then it goes out unchanged and at once`() =
    runTest {
      val device = withHeld()

      server.api.onSend = server::carryOut
      device.journal.sendAgain("one")
      assertEquals(SyncState.Running, device.view.state)
      assertNull(
        device.view.unsent
          .first()
          .error,
      )
      runCurrent()

      assertEquals(listOf<Command>(newThought("one", "One")), server.commands)
      assertEquals(listOf("two"), device.view.unsent.map { it.command.id })
    }

  @Test
  fun `when a held command is replaced then the new one stands in its place and goes out at once`() =
    runTest {
      val device = withHeld()

      server.api.onSend = server::carryOut
      assertTrue(device.journal.replace("one", newThought("three", "Three")))
      assertEquals(listOf("three" to false, "two" to true), device.view.unsent.map { it.command.id to (it.error != null) })
      assertEquals(
        moment("2027-01-05T08:00:07Z"),
        device.view.unsent
          .first()
          .madeAt,
      )
      runCurrent()

      assertEquals(listOf("three"), server.commands.map { it.id })
      assertEquals(listOf("two"), device.view.unsent.map { it.command.id })
    }

  @Test
  fun `when a held command is discarded then it is gone and a pass starts at once`() =
    runTest {
      val device = withHeld()
      val asked = server.asked.size

      device.journal.discard("two")
      assertEquals(listOf("one"), device.view.unsent.map { it.command.id })
      runCurrent()

      assertEquals(listOf("meta", "dailyHabits", "thoughts"), server.asked.drop(asked))
    }

  @Test
  fun `when a command is not held then it cannot be sent again or replaced or discarded`() =
    runTest {
      val device = synchronized()
      device.send(newThought("one", "One"))
      val before = device.view
      val changes = documents.changes
      val asked = server.asked

      device.journal.sendAgain("one")
      device.journal.discard("one")
      assertFalse(device.journal.replace("one", newThought("two", "Two")))
      assertFalse(device.journal.replace("gone", newThought("two", "Two")))
      runCurrent()

      assertEquals(before, device.view)
      assertEquals(changes, documents.changes)
      assertEquals(asked, server.asked)
    }

  @Test
  fun `when the answer about a held command cannot be written then the entry stays as it was`() =
    runTest {
      val device = withHeld()
      val before = device.view
      val asked = server.asked
      documents.beforeChange = { _, _ -> error("The disk is full") }

      device.journal.sendAgain("one")
      device.journal.discard("one")
      assertFalse(device.journal.replace("one", newThought("three", "Three")))
      runCurrent()

      assertEquals(before, device.view)
      assertEquals(asked, server.asked)
      assertEquals(before.unsent, restarted().unsent)
    }

  @Test
  fun `when the delay does not read then a change is kept all the same and goes out at once`() =
    runTest {
      val device = synchronized()
      device.beforeDelay = { error("The store does not answer") }

      assertFalse(device.journal.send(newThought("none", "None"), owner = null))
      assertTrue(device.send(marks("same", "reading" to true, date = "2027-01-04")))
      assertTrue(device.send(newThought("one", "One")))
      assertEquals(listOf("one"), device.view.unsent.map { it.command.id })
      runCurrent()

      assertEquals(listOf("one"), server.commands.map { it.id })
    }

  @Test
  fun `when the connection does not read after an answer about a held command then the view shows it and a retry sends it`() =
    runTest {
      val device = withHeld()
      server.api.onSend = server::carryOut
      device.beforeConnection = { error("The store does not answer") }

      device.journal.sendAgain("one")
      assertTrue(device.journal.replace("two", newThought("three", "Three")))
      assertEquals(listOf("one" to null, "three" to null), device.view.unsent.map { it.command.id to it.error })
      assertEquals(device.view.unsent, restarted().unsent)

      device.beforeConnection = {}
      delay(31.seconds)
      assertEquals(listOf("one", "three"), server.commands.map { it.id })
    }

  private suspend fun TestScope.synchronized() = TestDevice(this, server.api, documents).also { it.journal.synchronize() }

  /** Two thoughts, each refused with an error this version does not know. */
  private suspend fun TestScope.withHeld(): TestDevice {
    val device = synchronized()
    device.send(newThought("one", "One"))
    device.send(newThought("two", "Two"))
    server.api.onSend = { Answer.Held(strangeError) }
    delay(7.seconds)
    device.journal.synchronize()
    assertEquals(listOf(strangeError, strangeError), device.view.unsent.map { it.error })
    return device
  }

  /** What the app shows after a restart without a server. */
  private suspend fun TestScope.restarted(): JournalView {
    val device = TestDevice(this, FakeVibitsApi(), FakeDocuments(documents.texts.toMutableMap()))
    device.journal.synchronize()
    return device.view
  }
}
