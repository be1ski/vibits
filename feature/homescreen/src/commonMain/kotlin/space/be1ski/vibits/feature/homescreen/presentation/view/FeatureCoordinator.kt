package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.flow.first
import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingEffect
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingState
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState

@Composable
internal fun FeatureCoordinator(
  features: AppFeatures,
  appState: AppState,
  memosState: MemosState,
  settingsState: SettingsState,
) {
  // Auto-open settings when credentials required (skip for DEMO/OFFLINE modes)
  LaunchedEffect(memosState.credentialsMode, settingsState.isOpen, appState.appMode) {
    val skipCredentialsCheck = appState.skipCredentialsCheck
    if (!skipCredentialsCheck && memosState.credentialsMode && !settingsState.isOpen) {
      features.openSettings()
    }
  }
  // Also when the screen is composed anew: Android can recreate it over features that have been alive for hours
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { features.memos.send(MemosAction.Sync.AppResumed) }
}

@Composable
internal fun ObserveSettingsNotifications(
  features: AppFeatures,
  callbacks: AppContentCallbacks,
) {
  LaunchedEffect(features.settings) {
    val dispatchers = features.dispatchers()
    features.settings.notifications.collect { notification ->
      handleNotification(notification, features.app.state.value.appMode, dispatchers, callbacks)
    }
  }
}

@Composable
internal fun ObserveOnboardingNotifications(
  onboarding: Feature<OnboardingAction, OnboardingState, OnboardingEffect.Command, OnboardingEffect.Notification>,
  features: AppFeatures,
  onOnboardingCompleted: () -> Unit,
) {
  LaunchedEffect(onboarding) {
    onboarding.notifications.collect { notification ->
      when (notification) {
        is OnboardingEffect.Notification.Completed,
        is OnboardingEffect.Notification.Skipped,
        -> {
          features.memos.send(MemosAction.Loading.LoadMemos)
          onOnboardingCompleted()
        }
      }
    }
  }
  LaunchedEffect(onboarding) {
    // Not left to Completed: a recreation of the screen ends the onboarding without it, and the memos feature lives on
    onboarding.state.first { it.habitCreated }
    features.memos.send(MemosAction.Loading.RefreshMemos)
  }
}

private fun AppFeatures.dispatchers() =
  FeatureDispatchers(
    dispatchApp = app::send,
    dispatchMemos = memos::send,
    dispatchHabits = habits::send,
  )

private fun handleNotification(
  effect: SettingsEffect.Notification,
  appMode: AppMode,
  dispatchers: FeatureDispatchers,
  callbacks: AppContentCallbacks,
) {
  when (effect) {
    is SettingsEffect.Notification.ModeChanged -> dispatchers.enterMode(effect.newMode)
    is SettingsEffect.Notification.ResetCompleted -> callbacks.onResetApp(true)
    is SettingsEffect.Notification.ResetIncomplete -> callbacks.onResetApp(false)
    is SettingsEffect.Notification.OnlineConnected -> {
      dispatchers.dispatchMemos(MemosAction.Credentials.UpdateBaseUrl(effect.credentials.baseUrl))
      dispatchers.dispatchMemos(MemosAction.Credentials.UpdateToken(effect.credentials.token))
      if (effect.accountChanged || appMode != AppMode.ONLINE) {
        dispatchers.enterMode(AppMode.ONLINE)
      } else {
        dispatchers.dispatchMemos(MemosAction.Loading.LoadMemos)
      }
    }
    is SettingsEffect.Notification.ThemeChanged -> callbacks.onThemeChanged(effect.theme)
    is SettingsEffect.Notification.LanguageChanged -> callbacks.onLanguageChanged(effect.language)
  }
}

// The reset empties the list and starts the load of the mode itself.
private fun FeatureDispatchers.enterMode(mode: AppMode) {
  dispatchApp(AppAction.Mode.SetAppMode(mode))
  dispatchMemos(MemosAction.Loading.ResetForModeChange(mode))
  dispatchHabits(HabitsAction.Cache.InvalidateAllCache)
}
