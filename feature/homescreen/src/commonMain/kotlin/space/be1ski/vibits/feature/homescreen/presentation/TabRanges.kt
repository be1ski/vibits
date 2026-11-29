package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.utils.date.quarterIndex
import space.be1ski.vibits.core.utils.date.startOfWeek
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.usecase.IsActivityRangeBeforeUseCase
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab

internal fun activityRangeForAppState(
  appState: AppState,
  today: LocalDate,
): ActivityRange {
  val date = appState.periodStartDate
  val selected =
    when (appState.currentTimeRangeTab) {
      TimeRangeTab.WEEKS -> ActivityRange.Week(startOfWeek(date))
      TimeRangeTab.MONTHS -> ActivityRange.Month(date.year, date.month)
      TimeRangeTab.QUARTERS -> ActivityRange.Quarter(date.year, quarterIndex(date))
      TimeRangeTab.YEARS -> ActivityRange.Year(date.year)
    }
  val current = currentRangeForTab(appState.currentTimeRangeTab, today)
  return if (IsActivityRangeBeforeUseCase(current, selected)) current else selected
}

internal fun currentRangeForTab(
  tab: TimeRangeTab,
  today: LocalDate,
): ActivityRange =
  when (tab) {
    TimeRangeTab.WEEKS -> ActivityRange.Week(startOfWeek(today))
    TimeRangeTab.MONTHS -> ActivityRange.Month(today.year, today.month)
    TimeRangeTab.QUARTERS -> ActivityRange.Quarter(today.year, quarterIndex(today))
    TimeRangeTab.YEARS -> ActivityRange.Year(today.year)
  }

internal fun minRangeForTab(
  tab: TimeRangeTab,
  earliestDate: LocalDate?,
): ActivityRange? {
  if (earliestDate == null) {
    return null
  }
  return when (tab) {
    TimeRangeTab.WEEKS -> ActivityRange.Week(startOfWeek(earliestDate))
    TimeRangeTab.MONTHS -> ActivityRange.Month(earliestDate.year, earliestDate.month)
    TimeRangeTab.QUARTERS -> ActivityRange.Quarter(earliestDate.year, quarterIndex(earliestDate))
    TimeRangeTab.YEARS -> ActivityRange.Year(earliestDate.year)
  }
}
