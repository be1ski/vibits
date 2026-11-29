package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test
import kotlin.test.assertEquals

class TabRangesTest {
  private val today = LocalDate(2026, 11, 30)
  private val currentWeek = ActivityRange.Week(LocalDate(2026, 11, 30))

  @Test
  fun `when today is monday then the week range starts that monday`() {
    assertEquals(currentWeek, activityRangeForAppState(AppState(periodStartDate = LocalDate(2026, 11, 30)), today))
  }

  @Test
  fun `when the selected week is after the current week then the current week is used`() {
    assertEquals(currentWeek, activityRangeForAppState(AppState(periodStartDate = LocalDate(2026, 12, 7)), today))
    assertEquals(
      ActivityRange.Month(2026, Month.NOVEMBER),
      activityRangeForAppState(
        AppState(habitsTimeRangeTab = TimeRangeTab.MONTHS, periodStartDate = LocalDate(2027, 1, 10)),
        today,
      ),
    )
  }
}
