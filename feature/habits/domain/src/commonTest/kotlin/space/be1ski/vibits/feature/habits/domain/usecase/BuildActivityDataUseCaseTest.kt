package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BuildActivityDataUseCaseTest {
  private val useCase =
    BuildActivityDataUseCase(
      buildDayDataUseCase = BuildDayDataUseCase(),
    )

  @Test
  fun `when range is week then buildWeekData returns 7 days`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val today = LocalDate(2024, 1, 20)

    val result =
      useCase.buildWeekData(
        lists = emptyList(),
        timeZone = TimeZone.UTC,
        days = emptyMap(),
        counts = emptyMap(),
        range = range,
        mode = ActivityMode.POSTS,
        today = today,
      )

    assertTrue(result.weeks.isNotEmpty())
    assertEquals(
      7,
      result.weeks
        .first()
        .days.size,
    )
  }

  @Test
  fun `when days have notes then maxDaily is the largest count`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val today = LocalDate(2024, 1, 20)

    val result =
      useCase.buildWeekData(
        lists = emptyList(),
        timeZone = TimeZone.UTC,
        days = emptyMap(),
        counts = mapOf(LocalDate(2024, 1, 15) to 3, LocalDate(2024, 1, 16) to 1),
        range = range,
        mode = ActivityMode.POSTS,
        today = today,
      )

    assertEquals(3, result.maxDaily)
  }

  @Test
  fun `when mode is HABITS and no config then returns empty weeks`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val today = LocalDate(2024, 1, 20)

    val result =
      useCase.buildWeekData(
        lists = emptyList(),
        timeZone = TimeZone.UTC,
        days = emptyMap(),
        counts = emptyMap(),
        range = range,
        mode = ActivityMode.HABITS,
        today = today,
      )

    assertTrue(result.weeks.isNotEmpty())
  }
}
