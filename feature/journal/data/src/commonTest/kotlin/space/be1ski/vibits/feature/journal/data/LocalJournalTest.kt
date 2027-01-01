package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.journal.domain.DEMO_OWNER
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val stored =
  journal(
    lists = listOf(habitList("2027-01-04T08:00:00Z", "water" to "Water", id = "list")),
    days = listOf(day("2027-01-04", "water")),
    thoughts = listOf(thought("Snow", "2027-01-04T17:20:00Z", id = "snow")),
  )
private val readWater = SetMarks("c", LocalDate(2027, 1, 5), listOf(Mark("water", done = true)))

private fun rain(
  text: String,
  base: String?,
) = PutThought("c", "rain", text, moment("2027-01-05T17:20:00Z"), base)

@OptIn(ExperimentalCoroutinesApi::class)
class LocalJournalTest {
  private val documents = FakeDocuments(mutableMapOf(DocumentName.OFFLINE to Json.encodeToString(stored)))
  private val offline = LocalJournal(documents, OFFLINE_OWNER, asksConflicts = true)
  private val onDisk: String? get() = documents.texts[DocumentName.OFFLINE]

  private fun read(text: String?): Journal = Json.decodeFromString(requireNotNull(text))

  @Test
  fun `when nothing was read yet then the view names its owner and is not loaded and takes no change`() =
    runTest {
      assertEquals(unreadView.copy(owner = "offline"), offline.view.value)
      assertFalse(offline.send(readWater, "offline"))
      assertEquals(unreadView.copy(owner = "offline"), offline.view.value)
      assertEquals(0, documents.changes)
    }

  @Test
  fun `when the journal is entered then it shows its document`() =
    runTest {
      offline.synchronize()

      val shown = JournalView(stored, "offline", unsent = emptyList(), SyncState.Idle, loaded = true, meta = null, passEndedAt = null)
      assertEquals(shown, offline.view.value)
    }

  @Test
  fun `when there is no document then the journal is empty and loaded and nothing is written`() =
    runTest {
      documents.texts.clear()

      offline.synchronize()

      assertEquals(unreadView.copy(owner = "offline", state = SyncState.Idle, loaded = true), offline.view.value)
      assertEquals(0, documents.changes)
    }

  @Test
  fun `when the document was read then it is not read again and the journal in memory counts`() =
    runTest {
      offline.synchronize()
      documents.beforeRead = { error("read again") }

      offline.synchronize()

      assertEquals(stored, offline.view.value.journal)
      assertEquals(SyncState.Idle, offline.view.value.state)
    }

  @Test
  fun `when a change is made then the whole journal is written and shown`() =
    runTest {
      offline.synchronize()

      assertTrue(offline.send(readWater, "offline"))
      assertTrue(offline.send(rain("Rain", base = null), "offline"))
      assertTrue(offline.send(rain("Much rain", base = "Rain"), "offline"))

      val expected =
        stored.copy(
          days = stored.days + day("2027-01-05", "water"),
          thoughts = stored.thoughts + thought("Much rain", "2027-01-05T17:20:00Z", id = "rain"),
        )
      assertEquals(expected, offline.view.value.journal)
      assertEquals(expected, read(onDisk))
      assertEquals(3, documents.changes)
      val restarted = LocalJournal(FakeDocuments(documents.texts), OFFLINE_OWNER, asksConflicts = true)
      restarted.synchronize()
      assertEquals(offline.view.value, restarted.view.value)
    }

  @Test
  fun `when a change belongs to another journal then it is refused`() =
    runTest {
      offline.synchronize()

      listOf("demo", "account-1", null).forEach { assertFalse(offline.send(readWater, it), "$it") }

      assertEquals(stored, offline.view.value.journal)
      assertEquals(0, documents.changes)
    }

  @Test
  fun `when a change was made on something else then Offline refuses it`() =
    runTest {
      offline.synchronize()
      val habits = listOf(Habit("reading", "Reading", "#4CAF50"))
      val changes =
        listOf(
          PutThought("c", "snow", "Ice", moment("2027-01-04T17:20:00Z"), base = "Rain"),
          DeleteThought("c", "snow", base = "Rain"),
          PutHabitList("c", "list", since = null, habits = habits, base = habits),
          DeleteHabitList("c", "list", base = habits),
          PutHabitList("c", "earlier", moment("2027-01-03T08:00:00Z"), habits, base = stored.lists.single().habits),
        )

      changes.forEach { assertFalse(offline.send(it, "offline"), "$it") }

      assertEquals(stored, offline.view.value.journal)
      assertEquals(0, documents.changes)
    }

  @Test
  fun `when the edited thought is gone then Demo makes it anew`() =
    runTest {
      val demo = LocalJournal(documents, DEMO_OWNER, asksConflicts = false)
      demo.synchronize()

      assertTrue(demo.send(rain("Much rain", base = "Rain"), "demo"))

      assertEquals("demo", demo.view.value.owner)
      assertEquals(stored.thoughts + thought("Much rain", "2027-01-05T17:20:00Z", id = "rain"), demo.view.value.journal.thoughts)
    }

  @Test
  fun `when the journal stays the same then nothing is written and the change is done`() =
    runTest {
      offline.synchronize()

      assertTrue(offline.send(readWater.copy(date = LocalDate(2027, 1, 4)), "offline"))
      assertTrue(offline.send(DeleteThought("c", "gone", base = "Ice"), "offline"))

      assertEquals(0, documents.changes)
    }

  @Test
  fun `when the write fails then the document and the view are what they were and the next change works`() =
    runTest {
      offline.synchronize()
      val view = offline.view.value
      val text = onDisk
      documents.beforeChange = { _, _ -> error("the disk is full") }

      assertFalse(offline.send(readWater, "offline"))

      assertEquals(view, offline.view.value)
      assertEquals(text, onDisk)
      documents.beforeChange = { _, _ -> }
      assertTrue(offline.send(rain("Rain", base = null), "offline"))
      assertEquals(listOf("snow", "rain"), read(onDisk).thoughts.map { it.id })
      assertEquals(stored.days, read(onDisk).days)
    }

  @Test
  fun `when a change names something twice then it is refused because its document would not read`() =
    runTest {
      offline.synchronize()
      val habit = Habit("reading", "Reading", "#4CAF50")
      val water = Mark("water", done = true)

      assertFalse(offline.send(readWater.copy(marks = listOf(water, water)), "offline"))
      assertFalse(
        offline.send(PutHabitList("c", "l", moment("2027-01-05T08:00:00Z"), listOf(habit, habit), stored.lists[0].habits), "offline"),
      )

      assertEquals(0, documents.changes)
    }

  @Test
  fun `when the caller is cancelled in the middle then the view shows what is stored`() =
    runTest {
      offline.synchronize()
      val disk = CompletableDeferred<Unit>()
      documents.beforeChange = { _, _ -> disk.await() }
      val caller = launch { offline.send(readWater, "offline") }
      runCurrent()
      caller.cancel()
      disk.complete(Unit)
      caller.join()

      assertEquals(listOf("2027-01-04", "2027-01-05"), read(onDisk).days.map { "${it.date}" })
      assertEquals(read(onDisk), offline.view.value.journal)
    }

  @Test
  fun `when the caller is cancelled before its turn then nothing is written`() =
    runTest {
      offline.synchronize()
      val disk = CompletableDeferred<Unit>()
      documents.beforeChange = { _, _ -> disk.await() }
      val first = launch { offline.send(readWater, "offline") }
      val second = launch { offline.send(rain("Rain", base = null), "offline") }
      runCurrent()
      second.cancelAndJoin()
      disk.complete(Unit)
      first.join()

      assertEquals(1, documents.changes)
      assertEquals(stored.thoughts, offline.view.value.journal.thoughts)
    }

  @Test
  fun `when changes are made side by side then all of them stay`() =
    runTest {
      offline.synchronize()
      documents.beforeChange = { _, _ -> yield() }

      val results =
        (1..9)
          .map { async { offline.send(readWater.copy(date = LocalDate(2027, 2, it)), "offline") } }
          .awaitAll()

      assertTrue(results.all { it })
      assertEquals(10, offline.view.value.journal.days.size)
      assertEquals(offline.view.value.journal, read(onDisk))
    }

  @Test
  fun `when the document does not read strictly as a journal then it is not written over and comes out as it lies`() =
    runTest {
      val text = Json.encodeToString(stored)
      val list = Json.encodeToString(stored.lists.single())
      val day = Json.encodeToString(stored.days.single())
      val thought = Json.encodeToString(stored.thoughts.single())
      val mark = """{"habit":"water","done":true}"""
      val habit =
        Json.encodeToString(
          stored.lists
            .single()
            .habits
            .single(),
        )
      val broken =
        listOf(
          "",
          "null",
          "[]",
          text.dropLast(1),
          text.replace(""""thoughts"""", """"thought""""),
          text.replace(""","hiddenContent":false""", ""),
          text.replace(""""hiddenContent":false""", """"hiddenContent":false,"mood":"calm""""),
          text.replace(list, "$list,$list"),
          text.replace(day, "$day,$day"),
          text.replace(thought, "$thought,$thought"),
          text.replace(mark, "$mark,$mark"),
          text.replace(habit, "$habit,$habit"),
          text.replace("2027-01-04T08:00:00Z", "yesterday"),
        )
      assertEquals(broken.size, (broken + text).toSet().size - 1, "each of them differs from the text that reads")

      broken.forEach {
        documents.texts[DocumentName.OFFLINE] = it
        val journal = LocalJournal(documents, OFFLINE_OWNER, asksConflicts = true)
        journal.synchronize()

        assertEquals(unreadView.copy(owner = "offline", state = SyncState.Unreadable), journal.view.value, it)
        assertFalse(journal.send(readWater, "offline"), it)
        assertEquals(it, onDisk)
        assertEquals(it, journal.text())
      }
      assertEquals(0, documents.changes)
    }

  @Test
  fun `when the document did not open then the next try reads it`() =
    runTest {
      documents.beforeRead = { error("no access") }
      offline.synchronize()
      assertEquals(unreadView.copy(owner = "offline", state = SyncState.Unreadable), offline.view.value)
      assertFailsWith<IllegalStateException> { offline.text() }

      documents.beforeRead = {}
      offline.synchronize()

      assertEquals(stored, offline.view.value.journal)
      assertEquals(SyncState.Idle, offline.view.value.state)
    }

  @Test
  fun `when the text is asked before anything was read then it comes as it lies and nothing is loaded`() =
    runTest {
      assertEquals(onDisk, offline.text())
      documents.texts.clear()
      assertNull(offline.text())
      assertFalse(offline.view.value.loaded)
    }

  @Test
  fun `when the text is asked while a change is written then it holds the change`() =
    runTest {
      offline.synchronize()
      val disk = CompletableDeferred<Unit>()
      documents.beforeChange = { _, _ -> disk.await() }
      launch { offline.send(readWater, "offline") }
      val text = async { offline.text() }
      runCurrent()
      disk.complete(Unit)

      assertEquals(stored.days + day("2027-01-05", "water"), read(text.await()).days)
    }

  @Test
  fun `when the document is deleted then a change that waited is refused until the journal is entered again`() =
    runTest {
      offline.synchronize()
      val disk = CompletableDeferred<Unit>()
      documents.beforeChange = { number, _ -> if (number == 1) disk.await() }
      val deletion = launch { offline.delete() }
      val waiting = async { offline.send(readWater, "offline") }
      runCurrent()
      disk.complete(Unit)
      deletion.join()

      assertFalse(waiting.await())
      assertNull(onDisk)
      assertEquals(unreadView.copy(owner = "offline"), offline.view.value)

      offline.synchronize()
      assertTrue(offline.send(readWater, "offline"))
      assertEquals(emptyJournal.copy(days = listOf(day("2027-01-05", "water"))), read(onDisk))
    }

  @Test
  fun `when the journal is read again behind a deletion then a change that waited does not make the document anew`() =
    runTest {
      offline.synchronize()
      val disk = CompletableDeferred<Unit>()
      documents.beforeChange = { number, _ -> if (number == 1) disk.await() }
      val deletion = launch { offline.delete() }
      runCurrent()
      val reading = launch { offline.synchronize() }
      val waiting = async { offline.send(readWater, "offline") }
      runCurrent()
      disk.complete(Unit)
      deletion.join()
      reading.join()

      assertFalse(waiting.await())
      assertNull(onDisk)
      assertEquals(unreadView.copy(owner = "offline"), offline.view.value)
    }

  @Test
  fun `when a broken document that was never read is deleted then it is gone`() =
    runTest {
      documents.texts[DocumentName.OFFLINE] = "{"

      offline.delete()

      assertNull(onDisk)
    }

  @Test
  fun `when the deletion fails then it says so and all data is as it was`() =
    runTest {
      offline.synchronize()
      documents.beforeChange = { _, _ -> error("no access") }

      assertFailsWith<IllegalStateException> { offline.delete() }

      assertEquals(stored, read(onDisk))
      assertEquals(stored, offline.view.value.journal)
      documents.beforeChange = { _, _ -> }
      assertTrue(offline.send(readWater, "offline"))
    }

  @Test
  fun `when the queue or the copy is asked about then nothing happens`() =
    runTest {
      offline.synchronize()
      val view = offline.view.value

      offline.sendAgain("c")
      offline.discard("c")
      assertFalse(offline.replace("c", readWater))
      assertTrue(offline.dropCopy())

      assertEquals(view, offline.view.value)
      assertEquals(0, documents.changes)
    }

  @Test
  fun `when something goes wrong then the log says why and holds no text of the person`() =
    runTest {
      val text = Json.encodeToString(stored)
      Log.clear()
      documents.texts[DocumentName.OFFLINE] = text.replace("water", "secret-text").dropLast(1)
      offline.synchronize()
      documents.texts[DocumentName.OFFLINE] = text
      offline.synchronize()
      documents.beforeChange = { _, _ -> error("secret-text") }
      offline.send(rain("secret-text", base = null), "offline")
      offline.send(rain("secret-text", base = "secret-text"), "offline")

      assertEquals(
        listOf(
          "The document does not read: JsonDecodingException",
          "A change is not kept: IllegalStateException",
          "A change is not kept: it was made on something else",
        ),
        Log.logs
          .filter { it.tag == "Journal" }
          .map { it.message }
          .reversed(),
      )
    }
}
