package space.be1ski.vibits.feature.onboarding.presentation.state

import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.onboarding.domain.model.HabitPreset

data class OnboardingState(
  val currentStep: OnboardingStep = OnboardingStep.Welcome,
  val presets: List<HabitPreset> = emptyList(),
  val selectedPresetId: String? = null,
  val selectedPresetName: String? = null,
  val habitName: String = "",
  val selectedColor: HabitColor = DefaultHabitColor,
  val isCreatingHabit: Boolean = false,
  val habitCreated: Boolean = false,
  /** Set by both ways out of the success step. Only a failed check-in clears it: a tap before the step closes must do nothing. */
  val isFinishingOnboarding: Boolean = false,
  val error: OnboardingError? = null,
)

enum class OnboardingError {
  HabitNameRequired,
  SaveFailed,
}

enum class OnboardingStep {
  Welcome,
  ChoosePreset,
  HabitSetup,
  Success,
}
