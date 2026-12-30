package space.be1ski.vibits.feature.homescreen.domain.usecase

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.utils.date.quarterIndex
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.usecase.GetRangeBoundsUseCase
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab

/**
 * Adjusts the period start date when changing time range tabs.
 *
 * When switching from larger to smaller granularity (e.g., year to month),
 * moves the date to the end of the current period so we show the LAST
 * sub-period instead of the first.
 */
object AdjustDateForTabChangeUseCase {
  operator fun invoke(
    currentDate: LocalDate,
    oldTab: TimeRangeTab,
    newTab: TimeRangeTab,
  ): LocalDate {
    val oldRange = if (oldTab.ordinal <= newTab.ordinal) null else activityRangeForTab(oldTab, currentDate)
    return if (oldRange == null) currentDate else GetRangeBoundsUseCase(oldRange).end
  }

  private fun activityRangeForTab(
    tab: TimeRangeTab,
    date: LocalDate,
  ): ActivityRange? =
    when (tab) {
      TimeRangeTab.WEEKS -> null
      TimeRangeTab.MONTHS -> ActivityRange.Month(date.year, date.month)
      TimeRangeTab.QUARTERS -> ActivityRange.Quarter(date.year, quarterIndex(date))
      TimeRangeTab.YEARS -> ActivityRange.Year(date.year)
    }
}
