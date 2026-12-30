package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.core.ui.date.DateFormatter
import space.be1ski.vibits.core.ui.date.rememberDateFormatter
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PeriodContent
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.habits.presentation.state.shouldStartPrewarm
import space.be1ski.vibits.feature.habits.presentation.view.components.rememberHabitsConfigTimeline
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.TodayHabits
import space.be1ski.vibits.feature.homescreen.presentation.activityRangeForAppState
import space.be1ski.vibits.feature.homescreen.presentation.resolvePeriodContent
import space.be1ski.vibits.feature.memos.presentation.state.MemosState

@Suppress("LongParameterList")
internal class AppShellState(
  val timeZone: TimeZone,
  val today: LocalDate,
  val dateFormatter: DateFormatter,
  val todayHabits: TodayHabits,
  val activityRange: ActivityRange,
  val prewarmInputs: PrewarmInputs,
  val feedListState: LazyListState,
  val callbacks: ScaffoldCallbacks,
)

@Composable
internal fun rememberAppShellState(
  features: AppFeatures,
  appState: AppState,
  memosState: MemosState,
  habitsState: HabitsState,
  today: LocalDate,
  clock: () -> LocalDate,
): AppShellState {
  val timeZone = remember { TimeZoneContext.System.currentTimeZone() }
  val dateFormatter = rememberDateFormatter()
  val habitsTimeline = rememberHabitsConfigTimeline(memosState.memos)
  val todayHabits = rememberTodayHabits(habitsTimeline, memosState.memos, today)

  val activityRange = activityRangeForAppState(appState, today)
  val prewarmInputs = PrewarmInputs(memosState.memosRevision, appState.appMode, today)
  val feedListState = rememberLazyListState()
  val scope = rememberCoroutineScope()
  val callbacks =
    rememberScaffoldCallbacks(
      appState = appState,
      activityRange = activityRange,
      onAppAction = features.app::send,
      onHabitsAction = features.habits::send,
      onMemosAction = features.memos::send,
      feedListState = feedListState,
      scope = scope,
      habitsTimeline = habitsTimeline,
      memos = memosState.memos,
      clock = clock,
    )

  PrewarmCacheEffects(features, memosState, habitsState, prewarmInputs)

  return AppShellState(
    timeZone = timeZone,
    today = today,
    dateFormatter = dateFormatter,
    todayHabits = todayHabits,
    activityRange = activityRange,
    prewarmInputs = prewarmInputs,
    feedListState = feedListState,
    callbacks = callbacks,
  )
}

@Composable
private fun PrewarmCacheEffects(
  features: AppFeatures,
  memosState: MemosState,
  habitsState: HabitsState,
  inputs: PrewarmInputs,
) {
  val hasMemos = memosState.memos.isNotEmpty()
  // lastStartedPrewarm/isInitialLoading re-run this on the idle snapshot after each prewarm to re-send a request dropped while one ran.
  LaunchedEffect(inputs, hasMemos, habitsState.needsCacheRefresh, habitsState.lastStartedPrewarm, habitsState.isInitialLoading) {
    if (habitsState.shouldStartPrewarm(inputs, hasMemos)) {
      features.habits.send(HabitsAction.Cache.RequestPrewarmAllRanges(memosState.memos, inputs))
    }
  }
}

@Composable
internal fun rememberSuccessRateIfNeeded(
  appState: AppState,
  activityRange: ActivityRange,
  memosState: MemosState,
  habitsState: HabitsState,
  prewarmInputs: PrewarmInputs,
): Float? {
  val isHabitsScreen = appState.selectedScreen == Screen.HABITS
  val key = ActivityCacheKey(activityRange, ActivityMode.HABITS, appState.appMode)
  val shouldCalculate = isHabitsScreen && resolvePeriodContent(key, memosState, habitsState, prewarmInputs) == PeriodContent.DATA
  val cached = habitsState.activityDataCache[key]
  val hasHabits =
    cached
      ?.configTimeline
      ?.lastOrNull()
      ?.habits
      ?.isNotEmpty() == true
  return if (shouldCalculate && hasHabits) cached.successRate?.rate else null
}
