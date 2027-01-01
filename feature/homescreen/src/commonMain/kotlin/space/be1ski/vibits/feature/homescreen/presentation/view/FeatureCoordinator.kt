package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.first
import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingEffect
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingState
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect

@Composable
internal fun ObserveSettingsNotifications(
  features: AppFeatures,
  callbacks: AppContentCallbacks,
) {
  LaunchedEffect(features.settings) {
    features.settings.notifications.collect { handleNotification(it, features, callbacks) }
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
          features.feed.send(FeedAction.Loading.Retry)
          onOnboardingCompleted()
        }
      }
    }
  }
  LaunchedEffect(onboarding) {
    // Not left to Completed: a recreation of the screen ends the onboarding without it, and the feed lives on
    onboarding.state.first { it.habitCreated }
    features.feed.send(FeedAction.Loading.Retry)
  }
}

private fun handleNotification(
  effect: SettingsEffect.Notification,
  features: AppFeatures,
  callbacks: AppContentCallbacks,
) {
  when (effect) {
    is SettingsEffect.Notification.ModeChanged -> features.enterMode(effect.newMode)
    is SettingsEffect.Notification.ResetCompleted -> callbacks.onResetApp(true)
    is SettingsEffect.Notification.ResetIncomplete -> callbacks.onResetApp(false)
    is SettingsEffect.Notification.OnlineConnected -> features.connect(effect.credentials, effect.accountChanged)
    is SettingsEffect.Notification.ThemeChanged -> callbacks.onThemeChanged(effect.theme)
    is SettingsEffect.Notification.LanguageChanged -> callbacks.onLanguageChanged(effect.language)
  }
}
