package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.contract.listOn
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
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.TodayHabits
import space.be1ski.vibits.feature.homescreen.presentation.activityRangeForAppState
import space.be1ski.vibits.feature.homescreen.presentation.resolvePeriodContent
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.view.FeedScreenState

@Suppress("LongParameterList")
internal class AppShellState(
  val timeZone: TimeZone,
  val today: LocalDate,
  val dateFormatter: DateFormatter,
  val todayHabits: TodayHabits,
  /** Whose journal the screens show. */
  val owner: String?,
  val activityRange: ActivityRange,
  val prewarmInputs: PrewarmInputs,
  val feedState: FeedScreenState,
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
  feedState: FeedScreenState,
): AppShellState {
  val timeZone = remember { TimeZoneContext.System.currentTimeZone() }
  val dateFormatter = rememberDateFormatter()
  val todayHabits = rememberTodayHabits(memosState, today)
  // Asked again with every change of the screens: the account can become known while they are shown
  val isAccountAsked by features.owners.isAccountAsked.collectAsState()
  val settingsState by features.settings.state.collectAsState()
  val owner =
    remember(features, isAccountAsked, appState, memosState, habitsState, settingsState) { features.owners.ownerIn(appState.appMode) }

  val activityRange = activityRangeForAppState(appState, today)
  val prewarmInputs = PrewarmInputs(memosState.memosRevision, appState.appMode, today)
  val scope = rememberCoroutineScope()
  val callbacks =
    rememberScaffoldCallbacks(
      appState = appState,
      activityRange = activityRange,
      onAppAction = features.app::send,
      onHabitsAction = features.habits::send,
      onMemosAction = features.memos::send,
      feedListState = feedState.listState,
      scope = scope,
      journal = memosState.journal,
      owner = owner,
      timeZone = timeZone,
      clock = clock,
    )

  PrewarmCacheEffects(features, memosState, habitsState, prewarmInputs)

  return AppShellState(
    timeZone = timeZone,
    today = today,
    dateFormatter = dateFormatter,
    todayHabits = todayHabits,
    owner = owner,
    activityRange = activityRange,
    prewarmInputs = prewarmInputs,
    feedState = feedState,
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
  val hasRecords = memosState.journal != emptyJournal
  // lastStartedPrewarm/isInitialLoading re-run this on the idle snapshot after each prewarm to re-send a request dropped while one ran.
  LaunchedEffect(inputs, hasRecords, habitsState.lastStartedPrewarm, habitsState.isInitialLoading) {
    if (habitsState.shouldStartPrewarm(inputs, hasRecords)) {
      features.habits.send(HabitsAction.Cache.RequestPrewarmAllRanges(memosState.journal, inputs))
    }
  }
}

@Composable
internal fun rememberSuccessPercentIfNeeded(
  appState: AppState,
  activityRange: ActivityRange,
  memosState: MemosState,
  habitsState: HabitsState,
  prewarmInputs: PrewarmInputs,
): Int? {
  val isHabitsScreen = appState.selectedScreen == Screen.HABITS
  val key = ActivityCacheKey(activityRange, ActivityMode.HABITS, appState.appMode)
  val shouldCalculate = isHabitsScreen && resolvePeriodContent(key, memosState, habitsState, prewarmInputs) == PeriodContent.DATA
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
