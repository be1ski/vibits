package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ServerJournalViewTest {
  private val documents = FakeDocuments()
  private val server = PlayedServer(firstJournal)

  @Test
  fun `when nothing was read yet then the view is not loaded`() =
    runTest {
      assertEquals(unreadView, TestDevice(this, server.api, documents).view)
    }

  @Test
  fun `when a queue stands over the cache then the view has the effect of every entry in order and of the held ones too`() =
    runTest {
      val device = TestDevice(this, server.api, documents)
      device.journal.synchronize()
      device.send(edit("one", river, "The river was low."))
      server.api.onSend = { Answer.Held(strangeError) }
      device.journal.synchronize()
      device.send(edit("two", river.copy(text = "The river was low."), "The river was dry."))
      device.send(marks("three", "reading" to true))

      val wanted =
        firstJournal.copy(
          days = firstJournal.days + day("2027-01-05", "reading"),
          thoughts = listOf(river.copy(text = "The river was dry.")),
        )
      assertEquals(wanted, device.view.journal)
      assertEquals(listOf(true, false, false), device.view.unsent.map { it.error != null })
      assertEquals(firstJournal, server.journal)
    }

  @Test
  fun `when the app starts then it shows what is stored before the server answers`() =
    runTest {
      val first = TestDevice(this, server.api, documents)
      first.journal.synchronize()
      first.send(newThought("one", "One"))
      server.api.onMeta = { awaitCancellation() }

      val second = TestDevice(this, server.api, documents)
      val pass = async { second.journal.synchronize() }
      runCurrent()

      assertEquals(first.view.copy(state = SyncState.Running, meta = null, passEndedAt = null), second.view)
      assertTrue(second.view.loaded)
      pass.cancel()
    }

  @Test
  fun `when one of the two reads is missing then the view is not loaded until it has come`() =
    runTest {
      val device = TestDevice(this, server.api, documents)
      server.api.onDailyHabits = { noAnswer }
      device.journal.synchronize()
      assertEquals(ACCOUNT, device.view.owner)
      assertFalse(device.view.loaded)

      val other = TestDevice(this, PlayedServer(firstJournal).also { it.api.onThoughts = { noAnswer } }.api)
      other.journal.synchronize()
      assertFalse(other.view.loaded)

      server.api.onDailyHabits = PlayedServer(firstJournal).api.onDailyHabits
      device.journal.synchronize()
      assertTrue(device.view.loaded)
      assertEquals(firstJournal, device.view.journal)
    }

  @Test
  fun `when a document of the cache does not read then it counts as none until the next read`() =
    runTest {
      for (name in listOf(DocumentName.HABITS, DocumentName.THOUGHTS)) {
        val stored = FakeDocuments()
        TestDevice(this, server.api, stored).journal.synchronize()
        stored.texts[name] = "<html>"

        val device = TestDevice(this, FakeVibitsApi(), stored)
        device.journal.synchronize()
        assertFalse(device.view.loaded, "$name broken")
        assertEquals(ACCOUNT, device.view.owner)

        stored.beforeRead = { if (it == name) error("The disk does not answer") }
        val later = TestDevice(this, server.api, stored)
        later.journal.synchronize()
        assertEquals(firstJournal to true, later.view.journal to later.view.loaded, "$name read from the server")
      }
    }

  @Test
  fun `when a document of the cache did not read then it does not come back after an answer it has missed`() =
    runTest {
      val cases = listOf(DocumentName.THOUGHTS to newThought("one", "One"), DocumentName.HABITS to marks("one", "reading" to true))
      for ((name, command) in cases) {
        val played = PlayedServer(firstJournal)
        val stored = FakeDocuments()
        TestDevice(this, played.api, stored).journal.synchronize()
        stored.beforeRead = { if (it == name) error("The disk does not answer") }
        played.api.onDailyHabits = { noAnswer }
        played.api.onThoughts = { noAnswer }
        val device = TestDevice(this, played.api, stored)
        played.api.onMeta = { noAnswer }
        device.journal.synchronize()
        device.send(command)
        played.api.onMeta = { Answer.Done(goodMeta) }
        stored.beforeChange = { _, changed -> check(changed != name) { "The disk does not answer" } }
        device.journal.synchronize()
        assertEquals(listOf("one"), device.view.unsent.map { it.command.id }, "$name could not be removed")

        stored.beforeChange = { _, _ -> }
        device.journal.synchronize()
        assertEquals(emptyList(), device.view.unsent)
        stored.beforeRead = {}
        device.journal.synchronize()
        assertFalse(device.view.loaded, "$name without the answer")
        assertEquals(setOf(DocumentName.HABITS, DocumentName.THOUGHTS, DocumentName.QUEUE) - name, stored.texts.keys)
      }
    }

  @Test
  fun `when the queue does not read then nothing is sent or written over and a retry reads it again`() =
    runTest {
      val first = TestDevice(this, server.api, documents)
      first.journal.synchronize()
      first.send(newThought("one", "One"))
      val asked = server.asked
      val changes = documents.changes
      val text = documents.texts.getValue(DocumentName.QUEUE)

      val device = TestDevice(this, server.api, documents)
      val failures =
        listOf<Pair<String, () -> Unit>>(
          "broken" to { documents.texts[DocumentName.QUEUE] = text.dropLast(1) },
          "no queue at all" to { documents.texts[DocumentName.QUEUE] = "null" },
          "of another kind" to { documents.texts[DocumentName.QUEUE] = text.replace("put_thought", "put_mood") },
          "closed" to { documents.beforeRead = { if (it == DocumentName.QUEUE) error("The disk does not answer") } },
          "too slow" to { documents.beforeRead = { if (it == DocumentName.QUEUE) throw CancellationException("Too slow") } },
        )
      failures.forEach { (name, happen) ->
        happen()
        device.journal.synchronize()
        assertEquals(unreadView.copy(state = SyncState.Unreadable), device.view, name)
        assertFalse(device.send(newThought("two", "Two")), name)
        assertFalse(device.journal.replace("one", newThought("two", "Two")), name)
        assertFalse(assertFails(name) { device.journal.kept() } is CancellationException, name)
      }
      assertEquals(asked, server.asked)
      assertEquals(changes, documents.changes)

      documents.beforeRead = {}
      documents.texts[DocumentName.QUEUE] = text
      device.journal.synchronize()
      assertEquals(SyncState.Idle, device.view.state)
      assertEquals(listOf("one"), server.commands.map { it.id })
    }

  @Test
  fun `when nothing was read yet then no document is made from an answer`() =
    runTest {
      server.api.onDailyHabits = { noAnswer }
      server.api.onThoughts = { noAnswer }
      val device = TestDevice(this, server.api, documents)
      device.journal.synchronize()
      device.send(newThought("one", "One"))
      device.send(marks("two", "reading" to true))

      device.journal.synchronize()

      assertEquals(listOf("one", "two"), server.commands.map { it.id })
      assertEquals(setOf(DocumentName.QUEUE), documents.texts.keys)
      assertEquals(journal(), device.view.journal)
      assertFalse(device.view.loaded)
    }
}
