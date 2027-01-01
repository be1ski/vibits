package space.be1ski.vibits.feature.habits.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.feature.habits.domain.model.DailyMemoChange
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.usecase.BuildHabitDayUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

private const val A = "#habits/a"
private const val B = "#habits/b"
private const val C = "#habits/c"

class DailyMemosTest {
  private val date = LocalDate(2026, 12, 30)

  private fun main(content: String) = Memo("memos/1", content, createTime = Instant.parse("2026-12-30T08:00:00Z"))

  private fun extra(content: String) = Memo("memos/2", content, createTime = Instant.parse("2026-12-30T09:00:00Z"))

  private val gymInMain = main("#habits/daily 2026-12-30\n\n#habits/gym\n")
  private val readInExtra = extra("#habits/daily 2026-12-30\n\n#habits/read\n")

  private fun list(content: String) = Memo("memos/list", content, createTime = Instant.parse("2026-12-29T08:00:00Z"))

  private fun statuses(vararg memos: Memo) = BuildHabitDayUseCase(journalOf(memos.toList()), date, TimeZone.UTC)?.habitStatuses

  private fun changes(
    vararg memos: Memo,
    marks: Map<String, Boolean>,
  ) = dailyMemoChanges(memos.toList(), date, marks)

  // Statuses

  @Test
  fun `when habit was renamed to a name with a bar then its old marks are done`() {
    val list = list("#habits/config\n\nGym | evening | #habits/gym | #4CAF50\n")

    assertEquals(listOf(HabitStatus("gym", "Gym | evening", done = true)), statuses(list, gymInMain))
  }

  @Test
  fun `when old app wrote marks with bars in the tag then they are still done`() {
    val list = list("#habits/config\n\nGym | | #habits/Gym_| | #4CAF50\n| Run | #habits/|_Run | #4CAF50\n")
    val main = main("#habits/daily 2026-12-30\n\n#habits/Gym_|_|_#4CAF50\n#habits/|_Run_|_#4CAF50\n")

    assertEquals(
      listOf(HabitStatus("Gym_|_|_#4CAF50", "Gym", done = true), HabitStatus("|_Run_|_#4CAF50", "Run", done = true)),
      statuses(list, main),
    )
  }

  // Marking

  @Test
  fun `when the extra memo has the mark then marking changes nothing`() {
    assertEquals(emptyList(), changes(gymInMain, readInExtra, marks = mapOf("#habits/read" to true)))
  }

  @Test
  fun `when no memo has the mark then marking adds it to the main memo in any order of the list`() {
    val expected = listOf(DailyMemoChange.Update("memos/1", "#habits/daily 2026-12-30\n\n#habits/gym\n#habits/water\n"))

    assertEquals(expected, changes(gymInMain, readInExtra, marks = mapOf("#habits/water" to true)))
    assertEquals(expected, changes(readInExtra, gymInMain, marks = mapOf("#habits/water" to true)))
  }

  @Test
  fun `when one of two new marks is in the extra memo then only the other is added to the main memo`() {
    assertEquals(
      listOf(DailyMemoChange.Update("memos/1", "#habits/daily 2026-12-30\n\n#habits/gym\n#habits/water\n")),
      changes(gymInMain, readInExtra, marks = mapOf("#habits/read" to true, "#habits/water" to true)),
    )
  }

  // Unmarking

  @Test
  fun `when only the main memo has the mark then unmarking changes only the main memo`() {
    val main = main("#habits/daily 2026-12-30\n\n#habits/gym\n#habits/water\n")

    assertEquals(
      listOf(DailyMemoChange.Update("memos/1", "#habits/daily 2026-12-30\n\n#habits/water\n")),
      changes(main, readInExtra, marks = mapOf("#habits/gym" to false)),
    )
  }

  @Test
  fun `when only the extra memo has the mark then unmarking changes only the extra memo`() {
    val extra = extra("#habits/daily 2026-12-30\n\n#habits/read\n#habits/water\n")

    assertEquals(
      listOf(DailyMemoChange.Update("memos/2", "#habits/daily 2026-12-30\n\n#habits/water\n")),
      changes(gymInMain, extra, marks = mapOf("#habits/read" to false)),
    )
  }

  @Test
  fun `when both memos have the mark then unmarking removes it from both and keeps their text`() {
    val main = main("#habits/daily 2026-12-30\n\n#habits/gym\nknee hurts\n")
    val extra = extra("#daily 2026-12-30 evening\n- [x] #habits/gym\n- [ ] #habits/read\nslept well")

    assertEquals(
      listOf(
        DailyMemoChange.Update("memos/1", "#habits/daily 2026-12-30\n\nknee hurts\n"),
        DailyMemoChange.Update("memos/2", "#daily 2026-12-30 evening\n- [ ] #habits/read\nslept well"),
      ),
      changes(main, extra, marks = mapOf("#habits/gym" to false)),
    )
  }

  @Test
  fun `when one mark is set and another removed then the main memo gets both and the extra memo only the removal`() {
    val extra = extra("#habits/daily 2026-12-30\n\n#habits/gym\n#habits/read\n")

    assertEquals(
      listOf(
        DailyMemoChange.Update("memos/1", "#habits/daily 2026-12-30\n\n#habits/water\n"),
        DailyMemoChange.Update("memos/2", "#habits/daily 2026-12-30\n\n#habits/read\n"),
      ),
      changes(gymInMain, extra, marks = mapOf("#habits/gym" to false, "#habits/water" to true)),
    )
  }

  @Test
  fun `when no memo has the mark then unmarking changes nothing`() {
    assertEquals(emptyList(), changes(gymInMain, readInExtra, marks = mapOf("#habits/water" to false)))
  }

  // Delete

  @Test
  fun `when the last mark of the only memo is removed then the memo is deleted`() {
    assertEquals(listOf(DailyMemoChange.Delete("memos/1")), changes(gymInMain, marks = mapOf("#habits/gym" to false)))
  }

  @Test
  fun `when text is left in the only memo then it is not deleted`() {
    val main = main("#habits/daily 2026-12-30\n\n#habits/gym\nknee hurts\n")

    assertEquals(
      listOf(DailyMemoChange.Update("memos/1", "#habits/daily 2026-12-30\n\nknee hurts\n")),
      changes(main, marks = mapOf("#habits/gym" to false)),
    )
  }

  @Test
  fun `when the last marks of two memos are removed then both keep their header`() {
    assertEquals(
      listOf(
        DailyMemoChange.Update("memos/1", "#habits/daily 2026-12-30\n\n"),
        DailyMemoChange.Update("memos/2", "#habits/daily 2026-12-30\n\n"),
      ),
      changes(gymInMain, readInExtra, marks = mapOf("#habits/gym" to false, "#habits/read" to false)),
    )
  }

  // A day without a memo

  @Test
  fun `when the day has no memo then the new marks create one`() {
    assertEquals(
      listOf(DailyMemoChange.Create("#habits/daily 2026-12-30\n\n#habits/gym\n")),
      changes(marks = mapOf("#habits/gym" to true, "#habits/read" to false)),
    )
  }

  @Test
  fun `when the day has no memo then unmarking changes nothing`() {
    assertEquals(emptyList(), changes(marks = mapOf("#habits/gym" to false)))
  }

  // Marks are sent until they change nothing more

  @Test
  fun `when marks are set in a day then a second time they change nothing`() {
    listOf(
      Case("on and off", "$A\n$B\n", mapOf(C to true, A to false), "$B\n$C\n"),
      Case("the last mark, another goes on", "$A\n", mapOf(A to false, B to true), "$B\n"),
      Case("no marks", "$A\n", emptyMap(), null),
      Case(
        "unknown tags, text and checkboxes",
        "#habits/dropped\nknee hurts\n- [ ] #habit/c\n- [x] $A\n",
        mapOf(B to true),
        "#habits/dropped\nknee hurts\n- [ ] #habit/c\n- [x] $A\n$B\n",
      ),
      Case("b before the box of a, a on, b off", "$B - [ ] $A\n", mapOf(B to false, A to true), "- [ ] $A\n$A\n"),
      Case("b before the box of a, b off", "$B - [ ] $A\n", mapOf(B to false), "- [ ] $A\n$A\n"),
      Case(
        "b before the box of a, a box of a below, b off",
        "$B - [ ] $A\n- [ ] #habit/a\n",
        mapOf(B to false),
        "- [ ] $A\n- [ ] #habit/a\n$A\n",
      ),
      Case("a habit tagged config on", "$A\n", mapOf("#habits/config" to true), "$A\n#habits/config\n"),
      Case("a habit tagged config off", "$A\n#habits/config\n", mapOf("#habits/config" to false), "$A\n"),
    ).forEach { it.assertSettles() }
  }

  @Test
  fun `when a tag is not read back as it is written then it is left alone`() {
    listOf(
      Case("a tag without a name on", "$A\n", mapOf("#habits/" to true), null),
      Case("a tag without a name off", "$A\n#habits/\n", mapOf("#habits/" to false), null),
      Case("a tag without a name next to a good one", "$A\n", mapOf("#habits/" to true, B to true), "$A\n$B\n"),
      Case("a tag that ends at a space", "$A\n", mapOf("#habits/b c" to true), null),
    ).forEach { it.assertSettles() }
    assertEquals(emptyList(), changes(marks = mapOf("#habits/" to true)), "a day without a memo")
    assertEquals(emptyList(), changes(gymInMain, readInExtra, marks = mapOf("#habits/" to true)), "a day with two memos")
  }

  private class Case(
    val description: String,
    val body: String,
    val marks: Map<HabitTag, IsSelected>,
    val newBody: String?,
  )

  private fun Case.assertSettles() {
    val change = newBody?.let { DailyMemoChange.Update("memos/1", day(it)) }
    assertEquals(listOfNotNull(change), changes(main(day(body)), marks = marks), description)
    assertEquals(emptyList(), changes(main(day(newBody ?: body)), marks = marks), "$description, a second time")
  }

  private fun day(body: String) = "#habits/daily 2026-12-30\n\n$body"

  // Other memos

  @Test
  fun `when other dates and the config have the same tags then only the memo of the date changes`() {
    val yesterday = Memo("memos/0", "#habits/daily 2026-12-29\n\n#habits/gym\n", createTime = Instant.parse("2026-12-29T08:00:00Z"))
    val config = Memo("memos/c", "#habits/config\n\nGym | #habits/gym\n", createTime = Instant.parse("2026-12-01T08:00:00Z"))
    val note = Memo("memos/n", "#habits/gym was closed", createTime = Instant.parse("2026-12-30T07:00:00Z"))

    assertEquals(
      listOf(DailyMemoChange.Delete("memos/1")),
      changes(yesterday, config, note, gymInMain, marks = mapOf("#habits/gym" to false)),
    )
    assertEquals(
      listOf(DailyMemoChange.Create("#habits/daily 2026-12-30\n\n#habits/gym\n")),
      changes(yesterday, config, note, marks = mapOf("#habits/gym" to true)),
    )
  }
}
