package space.be1ski.vibits.feature.onboarding.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.onboarding.domain.model.CUSTOM_PRESET_ID
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingEffect
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingError
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingState
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingStep

internal val navigationReducer:
  Reducer<OnboardingAction.Navigation, OnboardingState, OnboardingEffect.Command, OnboardingEffect.Notification> =
  reducer { action, state ->
    when (action) {
      is OnboardingAction.Navigation.StartOnboarding -> {
        state { state.copy(currentStep = OnboardingStep.Welcome) }
        command(OnboardingEffect.Command.LoadPresets)
      }

      is OnboardingAction.Navigation.Continue -> {
        if (state.isCreatingHabit || state.habitCreated) return@reducer
        when (state.currentStep) {
          OnboardingStep.Welcome -> state { state.copy(currentStep = OnboardingStep.ChoosePreset) }
          OnboardingStep.ChoosePreset -> {
            val presetId = state.selectedPresetId
            val presetName = state.selectedPresetName
            if (presetId != null && presetName != null) {
              if (presetId == CUSTOM_PRESET_ID) {
                state { state.copy(currentStep = OnboardingStep.HabitSetup, error = null) }
              } else {
                state { state.copy(isCreatingHabit = true, habitName = presetName, error = null) }
                command(
                  OnboardingEffect.Command.CreateFirstHabit(
                    presetName,
                    presetId,
                    state.selectedColor,
                  ),
                )
              }
            }
          }
          OnboardingStep.HabitSetup -> {
            if (state.habitName.isNotBlank()) {
              state { state.copy(isCreatingHabit = true, error = null) }
              command(
                OnboardingEffect.Command.CreateFirstHabit(
                  state.habitName,
                  state.selectedPresetId,
                  state.selectedColor,
                ),
              )
            } else {
              state { state.copy(error = OnboardingError.HabitNameRequired) }
            }
          }
          OnboardingStep.Success -> {
            // Do nothing, should use GoToDashboard
          }
        }
      }

      is OnboardingAction.Navigation.Back -> {
        if (state.isCreatingHabit) return@reducer
        when (state.currentStep) {
          OnboardingStep.ChoosePreset -> state { state.copy(currentStep = OnboardingStep.Welcome, error = null) }
          OnboardingStep.HabitSetup -> state { state.copy(currentStep = OnboardingStep.ChoosePreset, error = null) }
          else -> {}
        }
      }

      is OnboardingAction.Navigation.Skip -> {
        notify(OnboardingEffect.Notification.Skipped)
      }
    }
  }
