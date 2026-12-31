package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.ui.celebration.CelebrationAnimation
import space.be1ski.vibits.core.ui.celebration.CelebrationOverlay
import space.be1ski.vibits.core.ui.date.rememberDateFormatter
import space.be1ski.vibits.core.ui.theme.LocalWideLayout
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.LogEntry
import space.be1ski.vibits.feature.changelog.domain.model.ChangelogEntry
import space.be1ski.vibits.feature.changelog.domain.model.UpdateAvailability
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.view.components.rememberHabitsConfigTimeline
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.TodayHabits
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.view.FeedScreenState
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import space.be1ski.vibits.feature.settings.presentation.view.SettingsConfirmations
import space.be1ski.vibits.feature.settings.presentation.view.SettingsDialog

@Composable
internal fun VibitsApp(
  features: AppFeatures,
  justFinishedOnboarding: Boolean = false,
  config: AppContentConfig,
  testLogs: List<LogEntry>? = null,
  clock: () -> LocalDate = ::currentLocalDate,
  today: LocalDate = rememberToday(clock),
) {
  val appState by features.app.state.collectAsState()
  val memosState by features.memos.state.collectAsState()
  val habitsState by features.habits.state.collectAsState()
  val settingsState by features.settings.state.collectAsState()

  val habitsTimeline = rememberHabitsConfigTimeline(memosState.memos)
  val todayHabits = rememberTodayHabits(habitsTimeline, memosState.memos, today)

  val celebrationAnimation = rememberCelebrationState(todayHabits, today, justFinishedOnboarding)
  val changelogEntries = rememberChangelogEntries(config)
  val updateState = rememberUpdateState(config)

  FeatureCoordinator(
    features = features,
    appState = appState,
    memosState = memosState,
    settingsState = settingsState,
  )

  val wideLayout = LocalWideLayout.current
  VibitsAppShell(
    wideLayout = wideLayout,
    features = features,
    appState = appState,
    memosState = memosState,
    habitsState = habitsState,
    settingsState = settingsState,
    config = config,
    testLogs = testLogs,
    updateState = updateState,
    today = today,
    clock = clock,
  )

  VibitsAppDialogs(
    features = features,
    appState = appState,
    memosState = memosState,
    habitsState = habitsState,
    settingsState = settingsState,
    config = config,
    testLogs = testLogs,
    wideLayout = wideLayout,
    changelogEntries = changelogEntries.value,
    onDismissChangelog = { changelogEntries.value = null },
    celebrationAnimation = celebrationAnimation.value,
    onCelebrationFinished = { celebrationAnimation.value = null },
  )
}

@Composable
private fun VibitsAppShell(
  wideLayout: Boolean,
  features: AppFeatures,
  appState: AppState,
  memosState: MemosState,
  habitsState: HabitsState,
  settingsState: SettingsState,
  config: AppContentConfig,
  testLogs: List<LogEntry>?,
  updateState: AppUpdateState,
  today: LocalDate,
  clock: () -> LocalDate,
) {
  val feedListState = rememberLazyListState()
  // New for every screen and for Settings: an open question about a delete must not wait for the next visit to the feed
  val feedState = remember(feedListState, appState.selectedScreen, settingsState.isOpen) { FeedScreenState(feedListState) }
  if (wideLayout) {
    VibitsDesktopShell(
      features = features,
      appState = appState,
      memosState = memosState,
      habitsState = habitsState,
      settingsState = settingsState,
      exportService = config.exportService,
      testLogs = testLogs,
      updateAvailability = updateState.availability,
      upgradeState = updateState.upgradeState,
      onUpgrade = updateState.onUpgrade,
      onRestart = updateState.onRestart,
      today = today,
      clock = clock,
      feedState = feedState,
    )
  } else {
    VibitsAppScaffold(
      features = features,
      appState = appState,
      memosState = memosState,
      habitsState = habitsState,
      today = today,
      clock = clock,
      feedState = feedState,
    )
  }
}

@Composable
private fun rememberCelebrationState(
  todayHabits: TodayHabits,
  today: LocalDate,
  justFinishedOnboarding: Boolean,
): MutableState<CelebrationAnimation?> {
  val state = remember { mutableStateOf<CelebrationAnimation?>(null) }
  val allJustCompleted = rememberAllHabitsJustCompleted(todayHabits, today, justFinishedOnboarding)
  LaunchedEffect(allJustCompleted) {
    if (allJustCompleted) state.value = CelebrationAnimation.Confetti
  }
  return state
}

@Composable
private fun rememberChangelogEntries(config: AppContentConfig): MutableState<List<ChangelogEntry>?> {
  val state = remember { mutableStateOf<List<ChangelogEntry>?>(null) }
  LaunchedEffect(Unit) {
    val entries = config.getChangelog(config.currentVersion)
    if (entries.isNotEmpty()) {
      state.value = entries
    }
  }
  return state
}

private class AppUpdateState(
  val availability: UpdateAvailability?,
  val upgradeState: UpgradeState,
  val onUpgrade: () -> Unit,
  val onRestart: () -> Unit,
)

private const val APP_UPDATER_TAG = "AppUpdater"

@Composable
private fun rememberUpdateState(config: AppContentConfig): AppUpdateState {
  var updateAvailability by remember { mutableStateOf<UpdateAvailability?>(null) }
  var upgradeState by remember { mutableStateOf(UpgradeState.IDLE) }
  val coroutineScope = rememberCoroutineScope()

  LaunchedEffect(Unit) {
    val checkForUpdate = config.checkForUpdate
    if (checkForUpdate != null) {
      updateAvailability = checkForUpdate(config.currentVersion)
    }
  }

  return AppUpdateState(
    availability = updateAvailability,
    upgradeState = upgradeState,
    onUpgrade = {
      val appUpdater = config.appUpdater
      if (appUpdater != null) {
        upgradeState = UpgradeState.UPGRADING
        coroutineScope.launch {
          val success = appUpdater.upgrade()
          if (!success) {
            val logs = appUpdater.lastUpgradeLogs()
            if (logs.isEmpty()) {
              Log.e(APP_UPDATER_TAG, "Upgrade failed with no diagnostic logs")
            } else {
              logs.forEach { line -> Log.e(APP_UPDATER_TAG, line) }
            }
          }
          upgradeState = if (success) UpgradeState.DONE else UpgradeState.FAILED
        }
      }
    },
    onRestart = { config.appUpdater?.restart() },
  )
}

@Composable
private fun VibitsAppDialogs(
  features: AppFeatures,
  appState: AppState,
  memosState: MemosState,
  habitsState: HabitsState,
  settingsState: SettingsState,
  config: AppContentConfig,
  testLogs: List<LogEntry>?,
  wideLayout: Boolean,
  changelogEntries: List<ChangelogEntry>?,
  onDismissChangelog: () -> Unit,
  celebrationAnimation: CelebrationAnimation?,
  onCelebrationFinished: () -> Unit,
) {
  val dateFormatter = rememberDateFormatter()

  if (!wideLayout) {
    SettingsDialog(state = settingsState, dispatch = features.settings::send, exportService = config.exportService, testLogs = testLogs)
  }
  // The dialog opened last lies on top, and SettingsDialog opens when the window narrows: open these again after it.
  key(wideLayout) {
    SettingsConfirmations(state = settingsState, dispatch = features.settings::send)
  }
  MemoCreateDialog(state = memosState, dispatch = features.memos::send)
  MemoEditDialog(state = memosState, dispatch = features.memos::send)
  HabitsDialogs(appState = appState, habitsState = habitsState, dateFormatter = dateFormatter, dispatch = features.habits::send)

  changelogEntries?.let { entries ->
    ChangelogDialog(
      entries = entries,
      dateFormatter = dateFormatter,
      onDismiss = onDismissChangelog,
    )
  }

  CelebrationOverlay(
    animation = celebrationAnimation,
    onFinished = onCelebrationFinished,
  )
}
