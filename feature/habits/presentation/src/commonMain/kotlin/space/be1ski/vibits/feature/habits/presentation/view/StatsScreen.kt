@file:OptIn(androidx.compose.material.ExperimentalMaterialApi::class)

package space.be1ski.vibits.feature.habits.presentation.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.msg_loading_checkins
import space.be1ski.vibits.core.strings.generated.title_state_loading
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.ui.date.DateFormatter
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.ActivitySummary
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitsConfigEntry
import space.be1ski.vibits.feature.habits.domain.model.SuccessRate
import space.be1ski.vibits.feature.habits.domain.model.findDayByDate
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractDailyMemosUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.GetPeriodPostsUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PeriodContent
import space.be1ski.vibits.feature.habits.presentation.state.getActivityData
import space.be1ski.vibits.feature.habits.presentation.view.components.HabitPicker
import space.be1ski.vibits.feature.memos.domain.model.Memo

/**
 * Stats tab with activity charts.
 */
@Composable
fun StatsScreen(
  state: StatsScreenState,
  appMode: AppMode,
  periodContent: PeriodContent,
  dateFormatter: DateFormatter,
  habitsState: HabitsState = HabitsState(),
  onHabitsAction: (HabitsAction) -> Unit = {},
  onTrackToday: () -> Unit,
  onPostsListExpandedChange: (Boolean) -> Unit = {},
  onSelectedHabitTagChange: (String?) -> Unit = {},
) {
  val derived = rememberStatsScreenDerived(state, appMode, periodContent, habitsState, dateFormatter)
  when (periodContent) {
    PeriodContent.DATA, PeriodContent.EMPTY ->
      StatsScreenContent(derived, onHabitsAction, onTrackToday, onPostsListExpandedChange, onSelectedHabitTagChange)
    PeriodContent.LOADING -> StatsPeriodLoading(state.activityMode)
    PeriodContent.CALC_ERROR -> Unit
  }
  StatsScreenDialogs(derived, onHabitsAction)
}

@Composable
private fun rememberStatsScreenDerived(
  state: StatsScreenState,
  appMode: AppMode,
  periodContent: PeriodContent,
  habitsState: HabitsState,
  dateFormatter: DateFormatter,
): StatsScreenDerivedState {
  val range = state.range
  val activityMode = state.activityMode

  val cached = rememberCachedActivityData(habitsState, range, activityMode, appMode, periodContent)
  val currentHabitsConfig =
    remember(cached.habitsConfigTimeline) {
      cached.habitsConfigTimeline.lastOrNull()?.habits ?: emptyList()
    }
  val timeZone = remember { TimeZone.currentSystemDefault() }
  val todayData = rememberTodayData(state.memos, cached.habitsConfigTimeline, timeZone, state.today)

  val showLast7DaysMatrix =
    activityMode == ActivityMode.HABITS &&
      range is ActivityRange.Week &&
      currentHabitsConfig.isNotEmpty()

  return StatsScreenDerivedState(
    state = state,
    habitsState = habitsState,
    habitsConfigTimeline = cached.habitsConfigTimeline,
    currentHabitsConfig = currentHabitsConfig,
    weekData = cached.weekData,
    showWeekdayLegend = range is ActivityRange.Week || range is ActivityRange.Month || range is ActivityRange.Quarter,
    useCompactHeight = range !is ActivityRange.Week,
    collapseHabits = activityMode == ActivityMode.HABITS && range is ActivityRange.Year,
    showLast7DaysMatrix = showLast7DaysMatrix,
    showHabitSections = !showLast7DaysMatrix && activityMode == ActivityMode.HABITS && currentHabitsConfig.isNotEmpty(),
    useHabitPicker = state.wideLayout && activityMode == ActivityMode.HABITS && currentHabitsConfig.isNotEmpty(),
    fitYearGridsToPixels = state.wideLayout && activityMode == ActivityMode.HABITS && range is ActivityRange.Year,
    selectedDay =
      remember(cached.weekData.weeks, habitsState.selectedDate) {
        habitsState.selectedDate?.let { date -> cached.weekData.findDayByDate(date) }
      },
    todayConfig = todayData.todayConfig,
    todayDay = todayData.todayDay,
    today = state.today,
    timeZone = timeZone,
    successRate = cached.successRate,
    periodPosts = remember(state.memos, range, timeZone) { GetPeriodPostsUseCase(state.memos, range, timeZone) },
    dateFormatter = dateFormatter,
    configStartDate = remember(cached.habitsConfigTimeline) { cached.habitsConfigTimeline.firstOrNull()?.date },
  )
}

private class CachedActivityResult(
  val weekData: ActivitySummary,
  val habitsConfigTimeline: List<HabitsConfigEntry>,
  val successRate: SuccessRate?,
)

@Composable
private fun rememberCachedActivityData(
  habitsState: HabitsState,
  range: ActivityRange,
  activityMode: ActivityMode,
  appMode: AppMode,
  periodContent: PeriodContent,
): CachedActivityResult {
  val cachedData = if (periodContent == PeriodContent.DATA) habitsState.getActivityData(range, activityMode, appMode) else null
  val emptyWeekData =
    remember {
      ActivitySummary(weeks = emptyList(), maxDaily = 0, maxWeekly = 0)
    }
  return CachedActivityResult(
    weekData = cachedData?.weekData ?: emptyWeekData,
    habitsConfigTimeline = cachedData?.configTimeline.orEmpty(),
    successRate = cachedData?.successRate,
  )
}

private class TodayData(
  val todayConfig: List<HabitConfig>,
  val todayDay: ContributionDay?,
)

@Composable
private fun rememberTodayData(
  memos: List<Memo>,
  habitsConfigTimeline: List<HabitsConfigEntry>,
  timeZone: TimeZone,
  today: kotlinx.datetime.LocalDate,
): TodayData {
  val todayMemo =
    remember(memos, timeZone, today) {
      ExtractDailyMemosUseCase.forDate(memos, timeZone, today)
    }
  val todayConfig =
    remember(habitsConfigTimeline, today) {
      ExtractHabitsConfigUseCase.forDate(habitsConfigTimeline, today)?.habits.orEmpty()
    }
  val todayDay =
    remember(todayConfig, todayMemo, today) {
      buildHabitDay(date = today, habitsConfig = todayConfig, dailyMemo = todayMemo)
    }
  return TodayData(todayConfig = todayConfig, todayDay = todayDay)
}

@Composable
private fun StatsScreenContent(
  derived: StatsScreenDerivedState,
  dispatch: (HabitsAction) -> Unit,
  onTrackToday: () -> Unit,
  onPostsListExpandedChange: (Boolean) -> Unit,
  onSelectedHabitTagChange: (String?) -> Unit,
) {
  val state = derived.state
  val columnModifier =
    if (state.useVerticalScroll) {
      Modifier.verticalScroll(rememberScrollState())
    } else {
      Modifier
    }

  val selectedHabitTag = state.selectedHabitTag
  LaunchedEffect(derived.currentHabitsConfig, selectedHabitTag) {
    if (selectedHabitTag != null &&
      derived.currentHabitsConfig.none { it.tag == selectedHabitTag }
    ) {
      onSelectedHabitTagChange(null)
    }
  }

  val verticalSpacing = if (state.wideLayout) Indent.xs else Indent.s
  Column(
    verticalArrangement = Arrangement.spacedBy(verticalSpacing),
    modifier = Modifier.fillMaxSize().then(columnModifier).testTag(StatsTestTags.STATS_SCREEN),
  ) {
    StatsHabitsEmptyState(derived, dispatch)
    StatsInfoCard(derived, dispatch, onTrackToday)
    StatsPostsInfoCard(derived)
    if (derived.useHabitPicker && !derived.showLast7DaysMatrix) {
      HabitPicker(
        habits = derived.currentHabitsConfig,
        selectedHabitTag = selectedHabitTag,
        demoMode = state.demoMode,
        onSelect = onSelectedHabitTagChange,
      )
      if (selectedHabitTag != null) {
        StatsSelectedHabitChart(derived, dispatch, selectedHabitTag)
      } else {
        StatsMainChart(derived, dispatch)
      }
    } else {
      if (derived.showHabitSections) {
        StatsSummaryTitle()
      }
      StatsMainChart(derived, dispatch)
      StatsWeeklyChart(derived, dispatch)
      StatsCollapsiblePosts(derived, state.postsListExpanded, onPostsListExpandedChange)
      StatsHabitSections(derived, dispatch)
    }
  }
}

@Composable
private fun StatsPeriodLoading(activityMode: ActivityMode) {
  val text = if (activityMode == ActivityMode.HABITS) Res.string.msg_loading_checkins else Res.string.title_state_loading
  Column(modifier = Modifier.fillMaxSize().testTag(StatsTestTags.STATS_SCREEN)) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(Indent.xs),
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.testTag(StatsTestTags.PERIOD_LOADING),
    ) {
      CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
      Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

@Composable
private fun StatsScreenDialogs(
  derived: StatsScreenDerivedState,
  dispatch: (HabitsAction) -> Unit,
) {
  EmptyDeleteDialog(derived, dispatch)
  SingleHabitToggleDialog(derived, dispatch)
}
