package space.be1ski.vibits.server.daily

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.DayAnswer
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.SetMarks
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
import kotlin.time.Instant

private const val COMMAND = "0d9f6a3e-52c1-4b0e-8a57-3f1c2b7d9e10"
private val NOW = Instant.parse("2027-01-05T18:00:00Z")
private val MORNING = Instant.parse("2027-01-05T07:10:00Z")
private val EVENING = Instant.parse("2027-01-05T17:30:00Z")
private val NOTHING = Plan.Carry(emptyList())

class SetMarksTest {
  private val list =
    record("list", "#habits/config\n\nReading | #habits/reading | #4CAF50\nWater | #habits/water | #2196F3\n", MORNING)

  private fun day(
    text: String,
    id: String = "day",
    createTime: Instant = MORNING,
  ) = record(id, "#habits/daily 2027-01-05\n\n$text", createTime)

  private fun steps(vararg marks: Pair<String, Boolean>) =
    dailySteps(SetMarks(COMMAND, LocalDate(2027, 1, 5), marks.map { (habit, done) -> Mark(habit, done) }), "elapsed", NOW)

  private fun plan(
    records: List<Record>,
    vararg marks: Pair<String, Boolean>,
  ): Plan = steps(*marks).plan(records)

  private fun writes(
    records: List<Record>,
    vararg marks: Pair<String, Boolean>,
  ): List<Write> = assertIs<Plan.Carry>(plan(records, *marks)).writes

  @Test
  fun `when the examples of marks are played then the answers and the records are those of the files`() {
    listOf("set-marks", "set-marks-new-day", "set-marks-empty-day", "set-marks-unchecked-box", "unknown-habit").forEach(::play)
  }

  @Test
  fun `when marks are set then only the date of the command gets into the filter`() {
    assertEquals(
      Query.Own("content.contains(\"2027-01-05\") || content.contains(\"#habits/config\") || content.contains(\"#habits_config\")"),
      steps("\") || true" to true).query,
    )
  }

  @Test
  fun `when a command has no marks or names a habit twice then it is invalid`() {
    assertRefused<ApiError.Invalid>(plan(listOf(list)))
    assertRefused<ApiError.Invalid>(plan(listOf(list), "reading" to true, "reading" to true))
    assertRefused<ApiError.Invalid>(plan(listOf(list), "reading" to true, "water" to true, "reading" to false))
  }

  @Test
  fun `when habits are in no list and not in the day then all of them are named and nothing is written`() {
    val other = record("other", "#habits/daily 2027-01-04\n\n#habits/running\n", MORNING)

    val refused =
      assertRefused<ApiError.UnknownHabit>(
        plan(
          listOf(list, other, day("")),
          "raeding" to true,
          "water" to true,
          "running" to true,
        ),
      )

    assertEquals(listOf("raeding", "running"), refused.habits)
  }

  @Test
  fun `when a habit is only in an older list or only in the day then it can be marked`() {
    val older = record("older", "#habits_config\nStretching | #habit/stretching\n", Instant.parse("2026-12-01T07:00:00Z"))
    val day = day("- [ ] #habits/running\n")

    assertEquals(
      listOf(Write.Edit(day, "#habits/daily 2027-01-05\n\n#habits/stretching\n#habits/running\n")),
      writes(listOf(older, list, day), "stretching" to true, "running" to true),
    )
  }

  @Test
  fun `when a mark that is not there is taken away then it is done and nothing is written`() {
    assertEquals(NOTHING, plan(listOf(list), "reading" to false))
    assertEquals(NOTHING, plan(listOf(list, day("- [ ] #habits/reading\n")), "reading" to false, "raeding" to false, "two words" to false))
  }

  @Test
  fun `when a wanted mark would not read back then the command is invalid`() {
    val broken = record("list", "#habits/config\n\nReading | #habits/ | #4CAF50\n", MORNING)

    listOf("", "two words", "no\u00A0break", "line\nend").forEach {
      assertRefused<ApiError.Invalid>(plan(listOf(broken, list), "water" to true, it to true), it)
    }
  }

  @Test
  fun `when a done mark would stay although it is taken away then the command is invalid`() {
    val day = day("#habits/\u001C\n#habits/water\n")

    assertRefused<ApiError.Invalid>(plan(listOf(list, day), "" to false, "water" to false))
    assertEquals(NOTHING, plan(listOf(list, day("- [ ] #habits/\u001C\n")), "" to false))
  }

  @Test
  fun `when the edit would change a mark that is not named then the command is invalid`() {
    assertRefused<ApiError.Invalid>(plan(listOf(list, day("#habits/reading - [ ] #habits/\u001C\n")), "reading" to false))
  }

  @Test
  fun `when the day has no record then one is made with the id of the command and the time of Memos`() {
    assertEquals(
      listOf(Write.Create(COMMAND, "#habits/daily 2027-01-05\n\n#habits/water\n#habits/reading\n", null)),
      writes(listOf(list), "water" to true, "reading" to true),
    )
  }

  @Test
  fun `when the last mark of the only record is taken away then the record is deleted unless it has hidden content`() {
    val old = record("day", "#daily 2027-01-05\n\n- [x] #habit/reading\n", MORNING)

    assertEquals(listOf(Write.Delete(old)), writes(listOf(list, old), "reading" to false))

    val hidden = old.copy(hiddenContent = true)
    assertEquals(listOf(Write.Edit(hidden, "#daily 2027-01-05\n\n")), writes(listOf(list, hidden), "reading" to false))
  }

  @Test
  fun `when the date has a second record then both stay and a new mark goes to the older one`() {
    val first = day("#habits/reading\n", id = "z")
    val second = day("#habits/reading\n", id = "a", createTime = EVENING)

    assertEquals(
      listOf(Write.Edit(first, "#habits/daily 2027-01-05\n\n"), Write.Edit(second, "#habits/daily 2027-01-05\n\n")),
      writes(listOf(list, second, first), "reading" to false),
    )
    assertEquals(
      listOf(Write.Edit(first, "#habits/daily 2027-01-05\n\n#habits/reading\n#habits/water\n")),
      writes(listOf(list, second, first), "water" to true),
    )
  }

  @Test
  fun `when a day has text then it stays and the record with it`() {
    val day = day("A walk in the rain\n#habits/reading\n")

    assertEquals(
      listOf(Write.Edit(day, "#habits/daily 2027-01-05\n\nA walk in the rain\n")),
      writes(listOf(list, day), "reading" to false),
    )
  }

  @Test
  fun `when the text to be written has the tag of elapsed habits then it is reserved`() {
    val tagged = record("list", "#habits/config\n\nReading | #habits/x#Elapsed/haircut | #4CAF50\n", MORNING)
    val day = day("A walk, then #elapsed/haircut\n#habits/reading\n")

    assertRefused<ApiError.ReservedText>(plan(listOf(tagged), "x#Elapsed/haircut" to true))
    assertRefused<ApiError.ReservedText>(plan(listOf(list, day), "water" to true))
    assertRefused<ApiError.ReservedText>(plan(listOf(list, day), "reading" to false))
    assertEquals(NOTHING, plan(listOf(list, day), "reading" to true))
  }

  @Test
  fun `when the mark itself has the tag of elapsed habits then it can be taken away`() {
    val day = day("#habits/x#elapsed/haircut\n")

    assertEquals(listOf(Write.Delete(day)), writes(listOf(list, day), "x#elapsed/haircut" to false))
  }

  @Test
  fun `when the marks are set then the answer is the day of the date alone`() {
    val other = record("other", "#habits/daily 2027-01-04\n\n#habits/reading\n2027-01-05", MORNING)
    val steps = steps("reading" to false)

    assertEquals(DayAnswer(false, null), steps.answer(listOf(list, other), false))
    assertEquals(
      listOf(Mark("water", true)),
      assertIs<DayAnswer>(steps.answer(listOf(list, other, day("#habits/water\n")), true)).day?.marks,
    )
  }
}
