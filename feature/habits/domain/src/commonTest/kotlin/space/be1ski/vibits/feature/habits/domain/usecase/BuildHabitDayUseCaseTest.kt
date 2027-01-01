package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BuildHabitDayUseCaseTest {
  private val useCase = BuildHabitDayUseCase

  @Test
  fun `when there are neither habits nor a day then returns null`() {
    assertNull(useCase(journal(), LocalDate(2024, 1, 15), TimeZone.UTC))
  }

  @Test
  fun `when a day has two memos then a habit done in either is done and in none is not`() {
    val list = habitList("2026-12-01T12:00:00Z", "gym" to "gym", "read" to "read", "water" to "water")
    val memos =
      listOf(
        Memo("memos/1", "#habits/daily 2026-12-30\n\n#habits/gym\n- [ ] #habits/read\n"),
        Memo("memos/2", "#habits/daily 2026-12-30\n\n#habits/read\n- [ ] #habits/water\n"),
      )

    val days = journalOf(memos).days

    val result = assertNotNull(useCase(journal(lists = listOf(list), days = days), LocalDate(2026, 12, 30), TimeZone.UTC))

    assertEquals(listOf(true, true, false), result.habitStatuses.map { it.done })
    assertEquals(2, result.count)
    assertEquals(days.single(), result.day)
  }

  @Test
  fun `when a day has two memos then their headers do not mark a habit called daily`() {
    val memos =
      listOf(
        Memo("memos/1", "#habits/daily 2026-12-30\n\n#habits/gym\n"),
        Memo("memos/2", "#habits/daily 2026-12-30\n\n#habits/read\n"),
      )

    val list = habitList("2026-12-01T12:00:00Z", "daily" to "Daily")
    val journal = journal(lists = listOf(list), days = journalOf(memos).days)

    val result = assertNotNull(useCase(journal, LocalDate(2026, 12, 30), TimeZone.UTC))

    assertEquals(listOf(false), result.habitStatuses.map { it.done })
  }

  @Test
  fun `when the memo of a day names no habit and there is no list then returns null`() {
    val journal = journalOf(listOf(Memo(name = "test", content = "#daily 2024-01-15\nknee hurts")))

    assertNull(useCase(journal, LocalDate(2024, 1, 15), TimeZone.UTC))
  }

  @Test
  fun `when a day has no list then returns its own marks and nothing to count`() {
    val day = Day(LocalDate(2024, 1, 15), listOf(Mark("morning_run", done = true), Mark("gym", done = false)))

    val result = assertNotNull(useCase(journal(days = listOf(day)), day.date, TimeZone.UTC))

    assertEquals(day, result.day)
    assertEquals(
      listOf(HabitStatus("morning_run", "morning run", done = true), HabitStatus("gym", "gym", done = false)),
      result.habitStatuses,
    )
    assertEquals(0, result.count)
    assertEquals(0, result.totalHabits)
    assertEquals(0f, result.completionRatio)
  }

  @Test
  fun `when all habits completed then completionRatio is 1`() {
    val date = LocalDate(2024, 1, 15)
    val list = habitList("2024-01-01T12:00:00Z", "exercise" to "Exercise", "reading" to "Reading")

    val result = useCase(journal(lists = listOf(list), days = listOf(day("2024-01-15", "exercise", "reading"))), date, TimeZone.UTC)

    assertNotNull(result)
    assertEquals(date, result.date)
    assertEquals(2, result.count)
    assertEquals(2, result.totalHabits)
    assertEquals(1f, result.completionRatio)
    assertTrue(result.inRange)
  }

  @Test
  fun `when some habits completed then completionRatio is partial`() {
    val date = LocalDate(2024, 1, 15)
    val list = habitList("2024-01-01T12:00:00Z", "exercise" to "Exercise", "reading" to "Reading", "meditation" to "Meditation")

    val result = useCase(journal(lists = listOf(list), days = listOf(day("2024-01-15", "exercise"))), date, TimeZone.UTC)

    assertNotNull(result)
    assertEquals(1, result.count)
    assertEquals(3, result.totalHabits)
    assertEquals(0.333f, result.completionRatio, 0.01f)
  }

  @Test
  fun `when no habits completed then completionRatio is 0`() {
    val date = LocalDate(2024, 1, 15)
    val list = habitList("2024-01-01T12:00:00Z", "exercise" to "Exercise")

    val result = useCase(journal(lists = listOf(list), days = listOf(day("2024-01-15"))), date, TimeZone.UTC)

    assertNotNull(result)
    assertEquals(0, result.count)
    assertEquals(1, result.totalHabits)
    assertEquals(0f, result.completionRatio)
  }

  @Test
  fun `when there is no day then returns day with zero completion`() {
    val date = LocalDate(2024, 1, 15)
    val list = habitList("2024-01-01T12:00:00Z", "exercise" to "Exercise")

    val result = useCase(journal(lists = listOf(list)), date, TimeZone.UTC)

    assertNotNull(result)
    assertEquals(0, result.count)
    assertEquals(1, result.totalHabits)
    assertEquals(0f, result.completionRatio)
    assertNull(result.day)
  }

  @Test
  fun `when habit is in the marks then habitStatus is done`() {
    val date = LocalDate(2024, 1, 15)
    val list = habitList("2024-01-01T12:00:00Z", "exercise" to "Exercise", "reading" to "Reading")

    val result = useCase(journal(lists = listOf(list), days = listOf(day("2024-01-15", "exercise"))), date, TimeZone.UTC)

    assertNotNull(result)
    assertEquals(2, result.habitStatuses.size)

    val exerciseStatus = result.habitStatuses.find { it.tag == "exercise" }
    assertNotNull(exerciseStatus)
    assertTrue(exerciseStatus.done)

    val readingStatus = result.habitStatuses.find { it.tag == "reading" }
    assertNotNull(readingStatus)
    assertTrue(!readingStatus.done)
  }

  @Test
  fun `when completionRatio calculated then it is clamped to 0-1 range`() {
    val date = LocalDate(2024, 1, 15)
    val list = habitList("2024-01-01T12:00:00Z", "exercise" to "Exercise")

    val result = useCase(journal(lists = listOf(list), days = listOf(day("2024-01-15", "exercise"))), date, TimeZone.UTC)

    assertNotNull(result)
    assertTrue(result.completionRatio >= 0f)
    assertTrue(result.completionRatio <= 1f)
  }
}
