package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.contract.listOn
import space.be1ski.vibits.core.ui.date.DateFormatter
import space.be1ski.vibits.core.ui.date.rememberDateFormatter
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.view.FeedScreenState
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PeriodContent
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.habits.presentation.state.shouldStartPrewarm
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.TodayHabits
import space.be1ski.vibits.feature.homescreen.presentation.activityRangeForAppState
import space.be1ski.vibits.feature.homescreen.presentation.resolvePeriodContent
import space.be1ski.vibits.feature.journal.domain.emptyJournal

@Suppress("LongParameterList")
internal class AppShellState(
  val timeZone: TimeZone,
  val today: LocalDate,
  val dateFormatter: DateFormatter,
  val todayHabits: TodayHabits,
  val activityRange: ActivityRange,
  val prewarmInputs: PrewarmInputs,
  val feedScreenState: FeedScreenState,
  val callbacks: ScaffoldCallbacks,
)

@Composable
internal fun rememberAppShellState(
  features: AppFeatures,
  appState: AppState,
  feedState: FeedState,
  habitsState: HabitsState,
  today: LocalDate,
  clock: () -> LocalDate,
  feedScreenState: FeedScreenState,
): AppShellState {
  val timeZone = remember { TimeZoneContext.System.currentTimeZone() }
  val dateFormatter = rememberDateFormatter()
  val todayHabits = rememberTodayHabits(feedState.journal, today)

  val activityRange = activityRangeForAppState(appState, today)
  val prewarmInputs = PrewarmInputs(feedState.journalRevision, appState.appMode, today)
  val scope = rememberCoroutineScope()
  val callbacks =
    rememberScaffoldCallbacks(
      appState = appState,
      activityRange = activityRange,
      onAppAction = features.app::send,
      onHabitsAction = features.habits::send,
      onFeedAction = features.feed::send,
      feedListState = feedScreenState.listState,
      scope = scope,
      journal = feedState.journal,
      owner = feedState.owner,
      timeZone = timeZone,
      clock = clock,
    )

  PrewarmCacheEffects(features, feedState, habitsState, prewarmInputs)

  return AppShellState(
    timeZone = timeZone,
    today = today,
    dateFormatter = dateFormatter,
    todayHabits = todayHabits,
    activityRange = activityRange,
    prewarmInputs = prewarmInputs,
    feedScreenState = feedScreenState,
    callbacks = callbacks,
  )
}

@Composable
private fun PrewarmCacheEffects(
  features: AppFeatures,
  feedState: FeedState,
  habitsState: HabitsState,
  inputs: PrewarmInputs,
) {
  val hasRecords = feedState.journal != emptyJournal
  // lastStartedPrewarm/isInitialLoading re-run this on the idle snapshot after each prewarm to re-send a request dropped while one ran.
  LaunchedEffect(inputs, hasRecords, habitsState.lastStartedPrewarm, habitsState.isInitialLoading) {
    if (habitsState.shouldStartPrewarm(inputs, hasRecords)) {
      features.habits.send(HabitsAction.Cache.RequestPrewarmAllRanges(feedState.journal, inputs))
    }
  }
}

@Composable
internal fun rememberSuccessPercentIfNeeded(
  appState: AppState,
  activityRange: ActivityRange,
  feedState: FeedState,
  habitsState: HabitsState,
  prewarmInputs: PrewarmInputs,
): Int? {
  val isHabitsScreen = appState.selectedScreen == Screen.HABITS
  val key = ActivityCacheKey(activityRange, ActivityMode.HABITS, appState.appMode)
  val shouldCalculate = isHabitsScreen && resolvePeriodContent(key, feedState, habitsState, prewarmInputs) == PeriodContent.DATA
  val cached = habitsState.activityDataCache[key]
  val timeZone = remember { TimeZoneContext.System.currentTimeZone() }
  val hasHabits =
    cached
      ?.lists
      ?.listOn(prewarmInputs.today, timeZone)
      ?.habits
      ?.isNotEmpty() == true
  return if (shouldCalculate && hasHabits) cached.successRate?.percent else null
}
