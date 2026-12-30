package space.be1ski.vibits.feature.onboarding.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingEffect
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingError
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingState

internal val completionReducer:
  Reducer<OnboardingAction.Completion, OnboardingState, OnboardingEffect.Command, OnboardingEffect.Notification> =
  reducer { action, state ->
    when (action) {
      is OnboardingAction.Completion.MarkFirstCheckIn -> {
        if (state.isFinishingOnboarding) return@reducer
        state { state.copy(isFinishingOnboarding = true, error = null) }
        command(OnboardingEffect.Command.MarkFirstCheckIn)
      }

      is OnboardingAction.Completion.FirstCheckInCreated -> {
        command(OnboardingEffect.Command.MarkOnboardingCompleted)
        notify(OnboardingEffect.Notification.FirstCheckInCreated)
        notify(OnboardingEffect.Notification.Completed)
      }

      is OnboardingAction.Completion.FirstCheckInFailed -> {
        state { state.copy(isFinishingOnboarding = false, error = OnboardingError.SaveFailed) }
      }

      is OnboardingAction.Completion.GoToDashboard -> {
        if (state.isFinishingOnboarding) return@reducer
        state { state.copy(isFinishingOnboarding = true, error = null) }
        command(OnboardingEffect.Command.MarkOnboardingCompleted)
        notify(OnboardingEffect.Notification.Completed)
      }
    }
  }
