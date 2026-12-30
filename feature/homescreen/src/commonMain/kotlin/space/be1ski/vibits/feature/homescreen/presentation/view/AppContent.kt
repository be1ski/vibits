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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_retry
import space.be1ski.vibits.core.strings.generated.msg_connection_failed_hint
import space.be1ski.vibits.core.strings.generated.msg_data_load_failure
import space.be1ski.vibits.core.strings.generated.msg_state_loading
import space.be1ski.vibits.core.strings.generated.nav_settings
import space.be1ski.vibits.core.strings.generated.title_state_loading
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.ui.StatePanel
import space.be1ski.vibits.feature.homescreen.di.AppDependencies
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.mode.presentation.view.ModeSelectionScreen
import space.be1ski.vibits.feature.onboarding.presentation.view.OnboardingScreen
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.view.ResetConfirmationDialog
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
internal fun ObserveOnboardingCheck(
  appMode: AppMode,
  dependencies: AppDependencies,
  onShowOnboarding: (Boolean) -> Unit,
) {
  LaunchedEffect(appMode) {
    if (appMode == AppMode.OFFLINE) {
      onShowOnboarding(dependencies.shouldShowOnboarding())
    } else {
      onShowOnboarding(false)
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
  val memosState by features.memos.state.collectAsState()
  val firstLoadFailure = memosState.firstLoadFailure
  ObserveSettingsNotifications(features, callbacks)

  when {
    memosState.initialDataLoaded ->
      VibitsApp(
        features = features,
        justFinishedOnboarding = justFinishedOnboarding,
        config = config,
      )
    firstLoadFailure != null -> FirstLoadFailureScreen(firstLoadFailure, memosState, features, config)
    else -> LoadingScreen()
  }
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
  serverFailure: ServerFailure,
  memosState: MemosState,
  features: AppFeatures,
  config: AppContentConfig,
) {
  val appState by features.app.state.collectAsState()
  val settingsState by features.settings.state.collectAsState()
  val offline = memosState.isOfflineMode
  val retrying = memosState.hasRequestInFlight

  FullScreenState(AppShellTestTags.FIRST_LOAD_FAILURE) {
    StatePanel(
      title = if (offline) stringResource(Res.string.msg_data_load_failure) else serverFailureText(serverFailure),
      message = stringResource(Res.string.msg_connection_failed_hint).takeIf { !offline && serverFailure.mayBeCredentials() },
      icon = if (retrying) ({ CircularProgressIndicator() }) else null,
      primaryActionLabel = if (retrying) null else stringResource(Res.string.action_retry),
      onPrimaryAction = { features.memos.send(MemosAction.Loading.Retry) },
      secondaryActionLabel = stringResource(Res.string.nav_settings),
      onSecondaryAction = {
        features.settings.send(
          SettingsAction.Dialog.Open(
            baseUrl = memosState.baseUrl,
            token = memosState.token,
            appMode = appState.appMode,
            language = config.appLanguage,
            theme = config.appTheme,
            syncDebounceSeconds = settingsState.selectedSyncDebounceSeconds,
          ),
        )
      },
    )
  }
  SettingsDialog(state = settingsState, dispatch = features.settings::send, exportService = config.exportService)
  ResetConfirmationDialog(state = settingsState, dispatch = features.settings::send)
}

private const val FIRST_CLIENT_ERROR = 400
private const val LAST_CLIENT_ERROR = 499

// No answer or a refused request may come from a wrong URL or token; a 5xx is the server's own failure.
private fun ServerFailure.mayBeCredentials(): Boolean = httpStatus == null || httpStatus in FIRST_CLIENT_ERROR..LAST_CLIENT_ERROR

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
