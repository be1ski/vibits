package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FirstDayUseCaseTest {
  private val timeZone = TimeZone.UTC

  @Test
  fun `when the journal is empty then returns null`() {
    assertNull(FirstDayUseCase(emptyJournal, timeZone))
  }

  @Test
  fun `when there are only days then returns null`() {
    assertNull(FirstDayUseCase(journal(days = listOf(day("2024-04-15", "gym"))), timeZone))
  }

  @Test
  fun `when there are several thoughts then returns the day of the first`() {
    val thoughts =
      listOf(
        thought("First", "2024-01-10T10:00:00Z"),
        thought("Second", "2024-02-20T10:00:00Z"),
        thought("Third", "2024-03-15T10:00:00Z"),
      )

    assertEquals(LocalDate(2024, 1, 10), FirstDayUseCase(journal(thoughts = thoughts), timeZone))
  }

  @Test
  fun `when there is a list and a thought then returns the day of the earlier one`() {
    val early = "2024-03-10T10:00:00Z"
    val late = "2024-06-15T10:00:00Z"
    val listFirst = journal(lists = listOf(habitList(early, "gym" to "Gym")), thoughts = listOf(thought("Text", late)))
    val thoughtFirst = journal(lists = listOf(habitList(late, "gym" to "Gym")), thoughts = listOf(thought("Text", early)))

    assertEquals(LocalDate(2024, 3, 10), FirstDayUseCase(listFirst, timeZone))
    assertEquals(LocalDate(2024, 3, 10), FirstDayUseCase(thoughtFirst, timeZone))
  }

  @Test
  fun `when a day is earlier than the first thought then returns the day of the thought`() {
    val journal = journal(days = listOf(day("0226-06-01", "gym")), thoughts = listOf(thought("Text", "2024-03-10T10:00:00Z")))

    assertEquals(LocalDate(2024, 3, 10), FirstDayUseCase(journal, timeZone))
  }

  @Test
  fun `when the zone is ahead of UTC then the day is that of the zone`() {
    val journal = journal(thoughts = listOf(thought("Text", "2024-01-15T23:00:00Z")))

    assertEquals(LocalDate(2024, 1, 16), FirstDayUseCase(journal, TimeZoneContext.System.get("Asia/Tokyo")))
  }
}
