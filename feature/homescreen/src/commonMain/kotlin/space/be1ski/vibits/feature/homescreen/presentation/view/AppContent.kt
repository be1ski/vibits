package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_retry
import space.be1ski.vibits.core.strings.generated.msg_connection_failed_hint
import space.be1ski.vibits.core.strings.generated.msg_state_loading
import space.be1ski.vibits.core.strings.generated.nav_settings
import space.be1ski.vibits.core.strings.generated.title_state_loading
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.ui.StatePanel
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.state.shownIn
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.mode.presentation.view.ModeSelectionScreen
import space.be1ski.vibits.feature.onboarding.presentation.view.OnboardingScreen
import space.be1ski.vibits.feature.settings.presentation.view.SettingsConfirmations
import space.be1ski.vibits.feature.settings.presentation.view.SettingsDialog

@Composable
internal fun SyncAppMode(
  featuresState: FeaturesState,
  currentAppMode: AppMode,
  onModeUpdated: (AppMode) -> Unit,
) {
  val appState by featuresState.app.app.state
    .collectAsState()
  LaunchedEffect(appState.appMode) {
    if (appState.appMode != AppMode.NOT_SELECTED && appState.appMode != currentAppMode) {
      onModeUpdated(appState.appMode)
    }
  }
}

@Composable
internal fun AppContent(
  appMode: AppMode,
  showOnboarding: Boolean,
  justFinishedOnboarding: Boolean,
  featuresState: FeaturesState,
  config: AppContentConfig,
  callbacks: AppContentCallbacks,
) {
  // For every mode: a reset that ended while no screen was shown has already stored NOT_SELECTED
  ObserveSettingsNotifications(featuresState.app, callbacks)

  // Starts after the observer above, so what waited for this screen is handled by then and no frame shows the old list
  var isCatchingUp by featuresState.isCatchingUp
  LaunchedEffect(featuresState.isCatchingUp) { isCatchingUp = false }
  if (isCatchingUp) {
    LoadingScreen()
    return
  }

  when (appMode) {
    AppMode.NOT_SELECTED -> ModeSelectionScreen(feature = featuresState.modeSelection)
    AppMode.OFFLINE ->
      if (showOnboarding) {
        val onboardingState by featuresState.onboarding.state.collectAsState()
        OnboardingScreen(
          state = onboardingState,
          onAction = featuresState.onboarding::send,
        )
      } else {
        AppWithLoadingScreen(
          features = featuresState.app,
          justFinishedOnboarding = justFinishedOnboarding,
          config = config,
          callbacks = callbacks,
        )
      }
    AppMode.ONLINE, AppMode.DEMO -> {
      AppWithLoadingScreen(
        features = featuresState.app,
        justFinishedOnboarding = justFinishedOnboarding,
        config = config,
        callbacks = callbacks,
      )
    }
  }
}

@Composable
private fun AppWithLoadingScreen(
  features: AppFeatures,
  justFinishedOnboarding: Boolean,
  config: AppContentConfig,
  callbacks: AppContentCallbacks,
) {
  // Also when the screen is composed anew: Android can recreate it over features that have been alive for hours
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { features.feed.send(FeedAction.Sync.AppResumed) }

  val feedState = shownFeedState(features)
  if (feedState.initialDataLoaded) {
    VibitsApp(
      features = features,
      justFinishedOnboarding = justFinishedOnboarding,
      config = config,
    )
    LaunchedEffect(Unit) { callbacks.onHomeScreenShown() }
  } else {
    val failure = failureText(feedState)
    if (failure == null) LoadingScreen() else FirstLoadFailureScreen(failure, feedState, features)
    // Over both: a pass that begins while the connection is being corrected must not close the dialog
    val settingsState by features.settings.state.collectAsState()
    SettingsDialog(state = settingsState, dispatch = features.settings::send, exportService = config.exportService)
    SettingsConfirmations(state = settingsState, dispatch = features.settings::send)
  }
}

/** What the screens show of the feed: only what belongs to the mode they are in. */
@Composable
internal fun shownFeedState(features: AppFeatures): FeedState {
  val appState by features.app.state.collectAsState()
  val feedState by features.feed.state.collectAsState()
  return feedState.shownIn(appState.appMode)
}

@Composable
private fun LoadingScreen() {
  FullScreenState(AppShellTestTags.LOADING_SCREEN) {
    StatePanel(
      title = stringResource(Res.string.title_state_loading),
      message = stringResource(Res.string.msg_state_loading),
      icon = { CircularProgressIndicator() },
    )
  }
}

@Composable
private fun FirstLoadFailureScreen(
  failure: String,
  feedState: FeedState,
  features: AppFeatures,
) {
  FullScreenState(AppShellTestTags.FIRST_LOAD_FAILURE) {
    StatePanel(
      title = failure,
      message = stringResource(Res.string.msg_connection_failed_hint).takeIf { feedState.failure in failuresOfConnection },
      primaryActionLabel = stringResource(Res.string.action_retry),
      onPrimaryAction = { features.feed.send(FeedAction.Loading.Retry) },
      secondaryActionLabel = stringResource(Res.string.nav_settings),
      onSecondaryAction = features::openSettings,
    )
  }
}

/** Those a wrong address or key can cause. */
private val failuresOfConnection = setOf(SyncState.NoConnection, SyncState.Key)

@Composable
private fun FullScreenState(
  testTag: String,
  content: @Composable () -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxSize(),
    color = MaterialTheme.colorScheme.background,
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .padding(Indent.xl)
          .testTag(testTag),
      contentAlignment = Alignment.Center,
    ) {
      content()
    }
  }
}
