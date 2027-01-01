package space.be1ski.vibits.exchange

import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import space.be1ski.vibits.feature.habits.domain.extractDoneHabitTags
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractDailyMemosUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.sync.data.SyncDevice
import space.be1ski.vibits.feature.sync.data.keepLocal
import space.be1ski.vibits.feature.sync.data.keepServer
import space.be1ski.vibits.feature.sync.data.questions
import space.be1ski.vibits.feature.sync.data.settledMemos
import space.be1ski.vibits.feature.sync.data.syncedMemos
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

private const val LIST = "exchange-list"
private const val THOUGHT = "exchange-thought"
private const val SINCE = "2026-12-01T08:00:00Z"
private const val BOTH_HABITS =
  "#habits/config\n\nReading | #habits/reading | #4CAF50\nStretching | #habits/stretching | #2196F3\n"
private val DATE = LocalDate(2027, 1, 3)

/** The released app and the server on the same records, one case after the other. */
class ExchangeTest {
  private val exchange = Exchange()
  private val server = exchange.server

  @BeforeTest
  fun fill() =
    runBlocking {
      exchange.clear()
      exchange.put(LIST, BOTH_HABITS, SINCE)
      exchange.put(THOUGHT, "The river was high.", "2027-01-02T10:00:00Z")
    }

  private suspend fun device() = exchange.device().also { it.syncedMemos() }

  private suspend fun SyncDevice.shown(id: String): Memo = memos.cachedMemos().single { it.name == "memos/$id" }

  private suspend fun SyncDevice.doneOn(date: LocalDate) =
    ExtractDailyMemosUseCase.forDate(memos.cachedMemos(), date).flatMap { extractDoneHabitTags(it.content) }.toSet()

  private suspend fun SyncDevice.set(
    habit: String,
    isDone: Boolean,
  ) = habits(DATE, mapOf("#habits/$habit" to isDone), isDeleteConfirmed = true)

  private fun set(vararg marks: Pair<String, Boolean>) =
    server.send("set_marks") {
      put("date", DATE.toString())
      putJsonArray("marks") {
        marks.forEach { (habit, isDone) ->
          addJsonObject {
            put("habit", habit)
            put("done", isDone)
          }
        }
      }
    }

  private fun habits(vararg idsAndLabels: Pair<String, String>): JsonArray =
    buildJsonArray {
      idsAndLabels.forEach { (id, label) ->
        addJsonObject {
          put("id", id)
          put("label", label)
          put("color", "#4CAF50")
        }
      }
    }

  private fun editList(
    base: JsonArray,
    wanted: JsonArray,
  ) = server.send("put_habit_list") {
    put("list", LIST)
    put("since", JsonNull)
    put("habits", wanted)
    put("base", base)
  }

  private fun listOnServer() = server.get("/api/v1/habits/daily").objects("lists").single()

  private fun habitsOnServer() = listOnServer().getValue("habits") as JsonArray

  private fun editThought(
    base: String?,
    text: String,
  ) = server.send("put_thought") {
    put("thought", THOUGHT)
    put("text", text)
    put("writtenAt", "2027-01-02T10:00:00Z")
    put("base", JsonPrimitive(base))
  }

  private fun deleteThought(base: String) =
    server.send("delete_thought") {
      put("thought", THOUGHT)
      put("base", base)
    }

  private fun doneOnServer() =
    readByServer(server).days.filter { it.date == DATE }.flatMap { day -> day.marks.filter { it.isDone }.map { it.habit } }

  /** The server refuses a late command with what is there [now], and that stays as it is. */
  private fun assertConflict(
    now: JsonElement,
    send: () -> Answer,
  ) {
    val before = readByServer(server)
    val late = send()
    assertEquals(CONFLICT to "conflict", late.status to late.code)
    assertEquals(now, late.now)
    assertEquals(before, readByServer(server))
  }

  private suspend fun assertSame(device: SyncDevice) {
    val old = readByReleasedApp(device.syncedMemos())
    assertEquals(emptyList(), differences(old, readByServer(server), TimeZone.UTC))
  }

  @Test
  fun `when both change one day then the marks of both stay`() =
    runBlocking {
      val device = device()
      device.set("reading", true)
      assertSame(device)
      device.set("reading", false)

      assertEquals(OK, set("stretching" to true).status)
      assertSame(device)

      assertEquals(setOf("#habits/stretching"), device.doneOn(DATE))
      assertEquals(listOf("stretching"), doneOnServer())
    }

  @Test
  fun `when the server makes the day under a queued mark then there is one record of it`() =
    runBlocking {
      val device = device()
      device.set("reading", true)

      assertEquals(OK, set("stretching" to true).status)
      assertSame(device)

      assertEquals(listOf("stretching", "reading"), doneOnServer())
      assertEquals(1, ExtractDailyMemosUseCase.forDate(device.memos.cachedMemos(), DATE).size)
    }

  @Test
  fun `when the server takes the last mark away under a queued one then the day comes back with that alone`() =
    runBlocking {
      val device = device()
      device.set("reading", true)
      assertSame(device)
      device.set("stretching", true)

      assertEquals(OK, set("reading" to false).status)
      assertEquals(emptyList(), doneOnServer())
      assertSame(device)

      assertEquals(listOf("stretching"), doneOnServer())
    }

  @Test
  fun `when the app deletes a day that the server has changed then it asks`() =
    runBlocking {
      val device = device()
      device.set("reading", true)
      assertSame(device)
      device.memos.deleteMemo(ExtractDailyMemosUseCase.forDate(device.memos.cachedMemos(), DATE).single())
      assertEquals(OK, set("stretching" to true).status)

      device.keepServer(device.questions()).settledMemos()

      assertSame(device)
      assertEquals(listOf("reading", "stretching"), doneOnServer())
    }

  @Test
  fun `when both edit the list one after the other then each reads the edit of the other`() =
    runBlocking {
      val device = device()
      device.memos.updateMemo(
        device.shown(LIST),
        "#habits/config\n\nReading | #habits/reading | #4CAF50\nWater | #habits/water | #4CAF50\n",
      )
      assertSame(device)
      assertEquals(habits("reading" to "Reading", "water" to "Water"), habitsOnServer())

      val wanted = habits("water" to "Drink water")
      assertEquals(OK, editList(base = habitsOnServer(), wanted).status)
      assertSame(device)

      assertEquals("#habits/config\n\nDrink water | #habits/water | #4CAF50\n", device.shown(LIST).content)
    }

  @Test
  fun `when both edit the list at once then the app asks and the server finds a conflict`() =
    runBlocking {
      val device = device()
      val base = habitsOnServer()
      device.memos.updateMemo(device.shown(LIST), "#habits/config\n\nReading | #habits/reading | #4CAF50\n")
      assertEquals(OK, editList(base, habits("water" to "Water")).status)

      device.keepLocal(device.questions()).settledMemos()
      assertSame(device)

      assertEquals(habits("reading" to "Reading"), habitsOnServer())
      assertConflict(now = listOnServer()) { editList(base, habits("water" to "Drink water")) }
    }

  @Test
  fun `when the server deletes the list under a queued edit then the app asks and brings it back`() =
    runBlocking {
      val device = device()
      device.memos.updateMemo(device.shown(LIST), "#habits/config\n\nReading | #habits/reading | #4CAF50\n")
      val deleted =
        server.send("delete_habit_list") {
          put("list", LIST)
          put("base", habitsOnServer())
        }
      assertEquals(OK, deleted.status)

      device.keepLocal(device.questions()).settledMemos()

      assertSame(device)
      assertEquals(habits("reading" to "Reading"), habitsOnServer())
    }

  @Test
  fun `when both edit a thought one after the other then each reads the edit of the other`() =
    runBlocking {
      val device = device()
      device.memos.updateMemo(device.shown(THOUGHT), "The river was low.")
      assertSame(device)

      assertEquals(OK, editThought("The river was low.", "The river was low,\r\nthe wind was warm.  \n").status)
      assertSame(device)

      assertEquals("The river was low,\r\nthe wind was warm.  \n", device.shown(THOUGHT).content)
    }

  @Test
  fun `when both edit a thought at once then the app asks and the server finds a conflict`() =
    runBlocking {
      val device = device()
      device.memos.updateMemo(device.shown(THOUGHT), "The river was low.")
      assertEquals(OK, editThought("The river was high.", "The river was warm.").status)

      val questions = device.questions()
      assertEquals("The river was warm.", questions.single().serverMemo?.content)
      device.keepLocal(questions).settledMemos()
      assertSame(device)

      assertConflict(now = JsonPrimitive("The river was low.")) { editThought("The river was warm.", "The river was cold.") }
    }

  @Test
  fun `when the server deletes a thought under a queued edit then the app asks and keeps it under another id`() =
    runBlocking {
      val device = device()
      device.memos.updateMemo(device.shown(THOUGHT), "The river was low.")
      assertEquals(OK, deleteThought("The river was high.").status)

      device.keepLocal(device.questions()).settledMemos()

      assertSame(device)
      val thought = readByServer(server).thoughts.single()
      assertEquals("The river was low.", thought.text)
      assertNotEquals(THOUGHT, thought.id)
    }

  @Test
  fun `when the app deletes a thought that the server has changed then it asks and the change stays`() =
    runBlocking {
      val device = device()
      device.memos.deleteMemo(device.shown(THOUGHT))
      assertEquals(OK, editThought("The river was high.", "The river was warm.").status)

      device.keepServer(device.questions()).settledMemos()

      assertSame(device)
      assertEquals("The river was warm.", device.shown(THOUGHT).content)
    }

  @Test
  fun `when the app has deleted a thought then an edit of the server finds nothing there`() =
    runBlocking {
      val device = device()
      device.memos.deleteMemo(device.shown(THOUGHT))
      assertSame(device)

      assertConflict(now = JsonNull) { editThought("The river was high.", "The river was warm.") }
    }
}
