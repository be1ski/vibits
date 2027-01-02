package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import kotlin.test.Test
import kotlin.test.assertEquals

class CountDailyPostsUseCaseTest {
  private val timeZone = TimeZone.UTC

  @Test
  fun `when several days have notes then counts them per day`() {
    val journal =
      journal(
        thoughts =
          listOf(
            thought("Test content", "2024-01-15T10:00:00Z"),
            thought("Test content", "2024-01-15T15:00:00Z"),
            thought("Test content", "2024-01-16T10:00:00Z"),
          ),
      )

    val result = CountDailyPostsUseCase(journal, timeZone)

    assertEquals(mapOf(LocalDate(2024, 1, 15) to 2, LocalDate(2024, 1, 16) to 1), result)
  }

  @Test
  fun `when thoughts list is empty then returns empty map`() {
    val result = CountDailyPostsUseCase(journal(), timeZone)

    assertEquals(0, result.size)
  }

  @Test
  fun `when the notes of a month are counted then the map and the list agree`() {
    val journal =
      journal(
        lists = listOf(habitList("2024-05-01T09:00:00Z", "gym" to "Gym")),
        days = listOf(day("2024-05-02", "gym")),
        thoughts = listOf(thought("Met Ann", "2024-05-10T10:00:00Z"), thought("Back to #habits/gym after a break", "2024-05-12T10:00:00Z")),
      )
    val may = ActivityRange.Month(2024, Month.MAY)
    val june = ActivityRange.Month(2024, Month.JUNE)

    assertEquals(mapOf(LocalDate(2024, 5, 10) to 1, LocalDate(2024, 5, 12) to 1), CountDailyPostsUseCase(journal, timeZone))
    assertEquals(2, GetPeriodPostsUseCase(journal, may, timeZone).size)
    assertEquals(0, GetPeriodPostsUseCase(journal, june, timeZone).size)
  }
}
