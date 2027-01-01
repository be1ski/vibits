package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.utils.logging.LogEntry
import space.be1ski.vibits.feature.changelog.domain.model.UpdateAvailability
import space.be1ski.vibits.feature.habits.domain.usecase.FirstDayUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.IsActivityRangeBeforeUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.currentRangeForTab
import space.be1ski.vibits.feature.homescreen.presentation.minRangeForTab
import space.be1ski.vibits.feature.homescreen.presentation.resolveStatusLine
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.memos.domain.repository.ExportService
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.view.FeedScreenState
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import space.be1ski.vibits.feature.settings.presentation.view.SettingsPage

private val DESKTOP_CONTENT_MAX_WIDTH = 900.dp

/**
 * The edges that the content of both panes keeps clear of. Not `safeDrawing`, which includes the keyboard: Android already moves
 * the window for it, and a pane that also shrinks pushes the focused field out of sight.
 */
internal val paneInsets: WindowInsets
  @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

@Composable
internal fun VibitsDesktopShell(
  features: AppFeatures,
  appState: AppState,
  memosState: MemosState,
  habitsState: HabitsState,
  settingsState: SettingsState,
  exportService: ExportService,
  testLogs: List<LogEntry>? = null,
  updateAvailability: UpdateAvailability? = null,
  upgradeState: UpgradeState = UpgradeState.IDLE,
  onUpgrade: () -> Unit = {},
  onRestart: () -> Unit = {},
  today: LocalDate,
  clock: () -> LocalDate,
  feedState: FeedScreenState,
) {
  val shell = rememberAppShellState(features, appState, memosState, habitsState, today, clock, feedState)

  Surface(modifier = Modifier.fillMaxSize()) {
    Row(modifier = Modifier.fillMaxSize()) {
      DesktopSidebar(
        selectedScreen = appState.selectedScreen.takeUnless { settingsState.isOpen },
        settingsOpen = settingsState.isOpen,
        todayHabits = shell.todayHabits,
        memosState = memosState,
        onAppAction = features.app::send,
        dispatchMemos = features.memos::send,
        callbacks =
          rememberDesktopSidebarCallbacks(
            shell = shell,
            journal = memosState.journal,
            features = features,
            onUpgrade = onUpgrade,
            onRestart = onRestart,
          ),
        updateAvailability = updateAvailability,
        upgradeState = upgradeState,
      )
      VerticalDivider()
      Box(
        modifier =
          Modifier
            .weight(1f)
            .fillMaxSize()
            .windowInsetsPadding(paneInsets.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)),
        contentAlignment = Alignment.TopCenter,
      ) {
        DesktopContent(
          modifier = Modifier.widthIn(max = DESKTOP_CONTENT_MAX_WIDTH),
          features = features,
          appState = appState,
          memosState = memosState,
          habitsState = habitsState,
          settingsState = settingsState,
          exportService = exportService,
          testLogs = testLogs,
          shell = shell,
        )
      }
    }
  }

  SyncDialogs(memosState = memosState, dispatchMemos = features.memos::send)
}

@Composable
private fun rememberDesktopSidebarCallbacks(
  shell: AppShellState,
  journal: Journal,
  features: AppFeatures,
  onUpgrade: () -> Unit,
  onRestart: () -> Unit,
): SidebarCallbacks =
  SidebarCallbacks(
    onClearSelection = shell.callbacks.onClearSelection,
    onFeedScrollToTop = shell.callbacks.onFeedScrollToTop,
    onOpenTodayEditor = shell.callbacks.onOpenTodayEditor,
    onOpenConfigDialog = {
      features.habits.send(
        HabitsAction.Config.OpenConfigDialog(journal, shell.owner, list = null),
      )
    },
    onShowCreateMemoDialog = shell.callbacks.onShowCreateMemoDialog,
    onSelectScreen = features::selectScreen,
    onSettingsClick = features::openSettings,
    onUpgrade = onUpgrade,
    onRestart = onRestart,
  )

@Suppress("LongParameterList")
@Composable
private fun DesktopContent(
  modifier: Modifier = Modifier,
  features: AppFeatures,
  appState: AppState,
  memosState: MemosState,
  habitsState: HabitsState,
  settingsState: SettingsState,
  exportService: ExportService,
  testLogs: List<LogEntry>?,
  shell: AppShellState,
) {
  if (settingsState.isOpen) {
    SettingsPage(
      modifier = modifier.fillMaxSize(),
      state = settingsState,
      dispatch = features.settings::send,
      exportService = exportService,
      testLogs = testLogs,
    )
    return
  }

  val selectedTab = appState.currentTimeRangeTab
  val currentRange = currentRangeForTab(selectedTab, shell.today)
  val firstDay = remember(memosState.journal) { FirstDayUseCase(memosState.journal, shell.timeZone) }
  val minRange = minRangeForTab(selectedTab, firstDay)
  val canGoBack = minRange?.let { IsActivityRangeBeforeUseCase(it, shell.activityRange) } ?: true
  val canGoForward = IsActivityRangeBeforeUseCase(shell.activityRange, currentRange)

  Column(
    modifier = modifier.fillMaxSize().padding(horizontal = Indent.m, vertical = Indent.xs),
    verticalArrangement = Arrangement.spacedBy(Indent.xs),
  ) {
    StatusLines(memosState, resolveStatusLine(memosState, habitsState, shell.prewarmInputs), features.memos::send)

    if (appState.selectedScreen != Screen.FEED) {
      val successPercent = rememberSuccessPercentIfNeeded(appState, shell.activityRange, memosState, habitsState, shell.prewarmInputs)
      TimeRangeControls(
        selectedTab = selectedTab,
        rangeLabel = formatRangeLabel(shell.activityRange, shell.dateFormatter, shell.today),
        successPercent = successPercent,
        canGoBack = canGoBack,
        canGoForward = canGoForward,
        onTabChange = shell.callbacks.onTabChange,
        onNavigateBack = shell.callbacks.onNavigateBack,
        onNavigateForward = shell.callbacks.onNavigateForward,
      )
    }

    SwipeableTabContent(
      memosState = memosState,
      owner = shell.owner,
      appState = appState,
      currentRange = currentRange,
      minRange = minRange,
      activityRange = shell.activityRange,
      habitsState = habitsState,
      onHabitsAction = features.habits::send,
      onAppAction = features.app::send,
      dateFormatter = shell.dateFormatter,
      dispatchMemos = features.memos::send,
      feedState = shell.feedState,
      today = shell.today,
      prewarmInputs = shell.prewarmInputs,
      onTrackToday = shell.callbacks.onOpenTodayEditor,
    )
  }
}
