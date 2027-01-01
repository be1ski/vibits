package space.be1ski.vibits.server.daily

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.decodeFromJsonElement
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.DailyCommand
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeletedAnswer
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.HabitListAnswer
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.server.Plan
import space.be1ski.vibits.server.Query
import space.be1ski.vibits.server.Record
import space.be1ski.vibits.server.Write
import space.be1ski.vibits.server.assertRefused
import space.be1ski.vibits.server.play
import space.be1ski.vibits.server.record
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val COMMAND = "7c1e0b52-90b4-4f7a-9a3e-6f20d5b8c411"
private const val LIST = "c5a0f6d2-3b1e-4e57-b0f4-2a9d7c6e1835"
private val NOW = Instant.parse("2027-01-05T18:00:00Z")
private val OLDER = Instant.parse("2026-12-01T07:00:00Z")
private val SINCE = Instant.parse("2027-01-05T06:30:00Z")
private val NOTHING = Plan.Carry(emptyList())

class HabitListsTest {
  private val reading = Habit("reading", "Reading", "#4CAF50")
  private val water = Habit("water", "Drink water", "#2196F3")
  private val stretching = Habit("stretching", "Stretching", "#FF9800")

  private val text = "#habits/config\n\nReading | #habits/reading | #4CAF50\nDrink water | #habits/water | #2196F3\n"
  private val olderText = "#habits/config\n\nReading | #habits/reading | #4caf50\nStretching | #habits/stretching | #ff9800\n"
  private val older = record("k7Yt2WmQ", olderText, OLDER)

  private fun put(
    habits: List<Habit> = listOf(reading, water),
    base: List<Habit>? = listOf(reading, stretching),
    list: String = LIST,
    since: Instant? = SINCE,
  ) = PutHabitList(COMMAND, list, since?.let(::Moment), habits, base)

  private fun delete(vararg base: Habit) = DeleteHabitList(COMMAND, LIST, base.toList())

  private fun plan(
    command: DailyCommand,
    vararg records: Record,
  ): Plan = dailySteps(command, "elapsed", NOW).plan(records.toList())

  private fun created(content: String) = Plan.Carry(listOf(Write.Create(LIST, content, SINCE)))

  private fun edited(
    record: Record,
    content: String,
  ) = Plan.Carry(listOf(Write.Edit(record, content)))

  private fun assertConflict(
    now: HabitList,
    plan: Plan,
  ) = assertEquals(now, Json.decodeFromJsonElement<HabitList>(assertRefused<ApiError.Conflict>(plan).now))

  @Test
  fun `when the examples of lists are played then the answers and the records are those of the files`() {
    listOf(
      "put-habit-list",
      "put-habit-list-first",
      "put-habit-list-edit",
      "put-habit-list-same",
      "put-habit-list-conflict",
      "delete-habit-list",
      "clock",
    ).forEach(::play)
  }

  @Test
  fun `when a list is put or deleted then the lists are asked for`() {
    val query = Query.Own("content.contains(\"#habits/config\") || content.contains(\"#habits_config\")")

    listOf(put(), delete()).forEach { assertEquals(query, dailySteps(it, "elapsed", NOW).query) }
  }

  @Test
  fun `when a list is new then it is created whatever spelling of the colors the list before it has`() {
    assertEquals(created(text), plan(put(), older))
    assertEquals(created(text), plan(put(base = null)))
    assertEquals(created("#habits/config\n\n"), plan(put(habits = emptyList()), older))
  }

  @Test
  fun `when an earlier try has made the list then it is done also when a later list exists`() {
    val later = record("later", olderText, SINCE + 60.minutes)

    assertEquals(NOTHING, plan(put(), older, record(LIST, text, SINCE)))
    assertEquals(NOTHING, plan(put(), older, record(LIST, text, SINCE), later))
  }

  @Test
  fun `when the list of an earlier try was edited since then the base decides`() {
    val changed = record(LIST, "#habits/config\n\nReading | #habits/reading | #4CAF50\n", SINCE)
    val back = record(LIST, olderText, SINCE)

    assertConflict(HabitList(LIST, Moment(SINCE), listOf(reading)), plan(put(), older, changed))
    assertEquals(edited(back, text), plan(put(), older, back))
  }

  @Test
  fun `when the newest list has the wanted habits then it is done whatever the id that was sent belongs to`() {
    val newest = record("newest", text, SINCE + 60.minutes)
    val other = record(LIST, olderText, OLDER)

    listOf(listOf(older, newest), listOf(other, newest)).forEach { records ->
      val steps = dailySteps(put(base = null), "elapsed", NOW)

      assertEquals(NOTHING, steps.plan(records))
      assertEquals(
        HabitListAnswer(false, HabitList("newest", Moment(SINCE + 60.minutes), listOf(reading, water))),
        steps.answer(records, false),
      )
    }
  }

  @Test
  fun `when only an older list has the wanted habits then a new one is created`() {
    val same = record("same", text, OLDER - 60.minutes)

    assertEquals(created(text), plan(put(), same, older))
  }

  @Test
  fun `when the newest list is not the base then the conflict carries the newest`() {
    val newest = HabitList("k7Yt2WmQ", Moment(OLDER), listOf(reading, stretching))

    listOf(null, emptyList(), listOf(stretching, reading), listOf(reading, stretching.copy(label = "stretching"))).forEach { base ->
      assertConflict(newest, plan(put(base = base), older))
    }
  }

  @Test
  fun `when there is a base but no list then the conflict carries null`() {
    assertEquals(JsonNull, assertRefused<ApiError.Conflict>(plan(put())).now)
    assertEquals(JsonNull, assertRefused<ApiError.Conflict>(plan(put(since = null), older)).now)
  }

  @Test
  fun `when a new list is not later than the newest then it is a conflict as it would be hidden`() {
    listOf(0.seconds, 1.seconds).forEach { ahead ->
      val newest = record("newest", olderText, SINCE + ahead)

      assertConflict(HabitList("newest", Moment(SINCE + ahead), listOf(reading, stretching)), plan(put(), newest))
    }
    assertEquals(created(text), plan(put(), record("newest", olderText, SINCE - 1.seconds)))
  }

  @Test
  fun `when a new list has the id of another one or no UUID then it is invalid`() {
    assertRefused<ApiError.Invalid>(plan(put(), record(LIST, olderText, OLDER)))
    assertRefused<ApiError.Invalid>(plan(put(list = "k8Yt2WmQ"), older))
  }

  @Test
  fun `when a new list is dated ahead then some minutes are allowed`() {
    assertRefused<ApiError.Clock>(plan(put(since = NOW + 5.minutes + 1.seconds), older))
    assertIs<Plan.Carry>(plan(put(since = NOW + 5.minutes), older))
  }

  @Test
  fun `when a list is edited then its text is replaced and its base decides`() {
    val now = record("k7Yt2WmQ", olderText, OLDER)
    val newest = record(LIST, text, SINCE)

    assertEquals(edited(now, text), plan(put(list = "k7Yt2WmQ", since = null), now, newest))
    assertEquals(NOTHING, plan(put(habits = listOf(reading, stretching), base = emptyList(), list = "k7Yt2WmQ", since = null), now, newest))
    assertConflict(
      HabitList("k7Yt2WmQ", Moment(OLDER), listOf(reading, stretching)),
      plan(put(base = listOf(reading), list = "k7Yt2WmQ", since = null), now, newest),
    )
  }

  @Test
  fun `when a list is edited then the answer is that list and not the newest`() {
    val records = listOf(record("k7Yt2WmQ", text, OLDER), record(LIST, olderText, SINCE))

    assertEquals(
      HabitListAnswer(true, HabitList("k7Yt2WmQ", Moment(OLDER), listOf(reading, water))),
      dailySteps(put(list = "k7Yt2WmQ", since = null), "elapsed", NOW).answer(records, true),
    )
  }

  @Test
  fun `when a list would not read back as it was sent then the command is invalid`() {
    listOf(
      listOf(reading, reading),
      listOf(reading, water.copy(id = "reading")),
      listOf(reading.copy(label = "")),
      listOf(reading.copy(label = " ")),
      listOf(reading.copy(label = "Reading ")),
      listOf(reading.copy(label = "\u00A0Reading")),
      listOf(reading.copy(label = "Reading\nWater | #habits/water")),
      listOf(reading.copy(label = "Reading\u2028aloud")),
      listOf(reading.copy(color = "#4caf50")),
      listOf(reading.copy(color = "#FF4CAF50")),
      listOf(reading.copy(color = "green")),
      listOf(reading.copy(id = "")),
      listOf(reading.copy(id = "two words")),
      listOf(reading.copy(id = "a|b")),
      listOf(reading.copy(id = "a#b")),
    ).forEach { habits ->
      assertRefused<ApiError.Invalid>(plan(put(habits), older), habits.toString())
      assertRefused<ApiError.Invalid>(plan(put(habits, list = "k7Yt2WmQ", since = null), older), habits.toString())
    }
  }

  @Test
  fun `when neither a moment nor a base is sent then the command is invalid`() {
    assertRefused<ApiError.Invalid>(plan(put(base = null, since = null), older))
  }

  @Test
  fun `when a list already has an id that a new habit could not have then it can stay`() {
    val old = Habit("c#", "C sharp", "#4CAF50")
    val now = record("k7Yt2WmQ", "#habits/config\n\nC sharp | #habits/c# | #4CAF50\n", OLDER)

    assertEquals(
      edited(now, "#habits/config\n\nC sharp | #habits/c# | #4CAF50\nDrink water | #habits/water | #2196F3\n"),
      plan(put(listOf(old, water), base = listOf(old), list = "k7Yt2WmQ", since = null), now),
    )
    assertRefused<ApiError.Invalid>(plan(put(listOf(old)), older))
  }

  @Test
  fun `when an old list has an empty id then it is corrected and reads back`() {
    val now = record("k7Yt2WmQ", "#habits/config\n\nReading | #habits/\n", OLDER)

    assertEquals(
      edited(now, text),
      plan(put(base = listOf(reading.copy(id = "")), list = "k7Yt2WmQ", since = null), now),
    )
  }

  @Test
  fun `when a list has the tag of elapsed habits in a label or an id then it is reserved`() {
    listOf(
      reading.copy(label = "Reading #elapsed/haircut"),
      reading.copy(label = "Reading #ELAP\u200DSED/haircut"),
      reading.copy(id = "x#elapsed/haircut"),
    ).forEach { assertRefused<ApiError.ReservedText>(plan(put(listOf(it)), older), it.toString()) }
  }

  @Test
  fun `when a label has joined emoji or bars then it is stored as it is`() {
    val family = reading.copy(label = "\uD83D\uDC69\u200D\uD83D\uDC69\u200D\uD83D\uDC67 | #habits/family \u2764\uFE0F")

    assertEquals(created("#habits/config\n\n${family.label} | #habits/reading | #4CAF50\n"), plan(put(listOf(family)), older))
  }

  @Test
  fun `when a list is deleted then the base decides and hidden content keeps it`() {
    val now = record(LIST, text, SINCE)

    assertEquals(Plan.Carry(listOf(Write.Delete(now))), plan(delete(reading, water), older, now))
    assertConflict(HabitList(LIST, Moment(SINCE), listOf(reading, water)), plan(delete(reading), older, now))
    assertConflict(HabitList(LIST, Moment(SINCE), listOf(reading, water)), plan(delete(reading), now.copy(hiddenContent = true)))
    assertRefused<ApiError.HiddenContent>(plan(delete(reading, water), now.copy(hiddenContent = true)))
  }

  @Test
  fun `when the deleted list is gone or the id belongs to another record then it is done`() {
    assertEquals(NOTHING, plan(delete(reading, water), older))
    assertEquals(NOTHING, plan(delete(), record(LIST, "Notes about #habits/config", SINCE)))
    assertEquals(DeletedAnswer(false), dailySteps(delete(), "elapsed", NOW).answer(listOf(older), false))
  }
}
