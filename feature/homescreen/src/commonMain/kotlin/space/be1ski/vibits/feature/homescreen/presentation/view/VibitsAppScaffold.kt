package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_create_memo
import space.be1ski.vibits.core.strings.generated.action_track_today
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.ui.date.DateFormatter
import space.be1ski.vibits.core.ui.icons.Icons
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.view.FeedScreenState
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.usecase.FirstDayUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.IsActivityRangeBeforeUseCase
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.TodayHabits
import space.be1ski.vibits.feature.homescreen.presentation.currentRangeForTab
import space.be1ski.vibits.feature.homescreen.presentation.minRangeForTab
import space.be1ski.vibits.feature.homescreen.presentation.resolveStatusLine

@Composable
internal fun VibitsAppScaffold(
  features: AppFeatures,
  appState: AppState,
  feedState: FeedState,
  habitsState: HabitsState,
  today: LocalDate,
  clock: () -> LocalDate,
  feedScreenState: FeedScreenState,
) {
  val shell = rememberAppShellState(features, appState, feedState, habitsState, today, clock, feedScreenState)

  Scaffold(
    floatingActionButton = { AppFab(appState, shell.todayHabits, shell.callbacks) },
    bottomBar = {
      MemosBottomNavigation(appState, features.app::send, shell.callbacks.onClearSelection, shell.callbacks.onFeedScrollToTop)
    },
  ) { padding ->
    ScaffoldContent(
      padding = padding,
      features = features,
      appState = appState,
      feedState = feedState,
      habitsState = habitsState,
      activityRange = shell.activityRange,
      timeZone = shell.timeZone,
      today = shell.today,
      prewarmInputs = shell.prewarmInputs,
      callbacks = shell.callbacks,
      feedScreenState = shell.feedScreenState,
      dateFormatter = shell.dateFormatter,
    )
  }
}

@Composable
private fun AppFab(
  appState: AppState,
  todayHabits: TodayHabits,
  callbacks: ScaffoldCallbacks,
) {
  when (appState.selectedScreen) {
    Screen.HABITS -> {
      if (todayHabits.config.isNotEmpty() && todayHabits.day != null) {
        FloatingActionButton(onClick = callbacks.onOpenTodayEditor) {
          Icon(Icons.Filled.AddTask, contentDescription = stringResource(Res.string.action_track_today))
        }
      }
    }
    else -> {
      FloatingActionButton(onClick = callbacks.onShowCreateMemoDialog) {
        Icon(Icons.Filled.Edit, contentDescription = stringResource(Res.string.action_create_memo))
      }
    }
  }
}

@Composable
private fun ScaffoldContent(
  padding: PaddingValues,
  features: AppFeatures,
  appState: AppState,
  feedState: FeedState,
  habitsState: HabitsState,
  activityRange: ActivityRange,
  timeZone: TimeZone,
  today: LocalDate,
  prewarmInputs: PrewarmInputs,
  callbacks: ScaffoldCallbacks,
  feedScreenState: FeedScreenState,
  dateFormatter: DateFormatter,
) {
  val selectedTab = appState.currentTimeRangeTab
  val currentRange = currentRangeForTab(selectedTab, today)
  val firstDay = remember(feedState.journal) { FirstDayUseCase(feedState.journal, timeZone) }
  val minRange = minRangeForTab(selectedTab, firstDay)
  val canGoBack = minRange?.let { IsActivityRangeBeforeUseCase(it, activityRange) } ?: true
  val canGoForward = IsActivityRangeBeforeUseCase(activityRange, currentRange)

  Column(
    modifier = Modifier.padding(padding).padding(Indent.m).fillMaxSize(),
    verticalArrangement = Arrangement.spacedBy(Indent.s),
  ) {
    MemosHeader(appState.isOnline, feedState, features.feed::send, features::openSettings)
    StatusLines(feedState, resolveStatusLine(feedState, habitsState, prewarmInputs), features.feed::send)

    if (appState.selectedScreen != Screen.FEED) {
      val successPercent = rememberSuccessPercentIfNeeded(appState, activityRange, feedState, habitsState, prewarmInputs)
      TimeRangeControls(
        selectedTab = selectedTab,
        rangeLabel = formatRangeLabel(activityRange, dateFormatter, today),
        successPercent = successPercent,
        canGoBack = canGoBack,
        canGoForward = canGoForward,
        onTabChange = callbacks.onTabChange,
        onNavigateBack = callbacks.onNavigateBack,
        onNavigateForward = callbacks.onNavigateForward,
      )
    }

    SwipeableTabContent(
      feedState = feedState,
      appState = appState,
      currentRange = currentRange,
      minRange = minRange,
      activityRange = activityRange,
      habitsState = habitsState,
      onHabitsAction = features.habits::send,
      onAppAction = features.app::send,
      dateFormatter = dateFormatter,
      dispatchFeed = features.feed::send,
      feedScreenState = feedScreenState,
      today = today,
      prewarmInputs = prewarmInputs,
      onTrackToday = callbacks.onOpenTodayEditor,
    )
  }
}
