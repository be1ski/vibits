package space.be1ski.vibits.feature.onboarding.presentation

import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.utils.habits.DemoHabit
import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.onboarding.domain.model.HabitPreset
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingEffect.Command
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingEffect.Notification
import space.be1ski.vibits.feature.onboarding.presentation.reducer.onboardingReducer
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingError
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingState
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingStep
import kotlin.test.Test
import kotlin.test.assertEquals

class OnboardingReducerTest {
  private val waterPresetSelected =
    OnboardingState(
      currentStep = OnboardingStep.ChoosePreset,
      selectedPresetId = "water",
      selectedPresetName = "Drink Water",
      selectedColor = DefaultHabitColor,
    )

  @Test
  fun `when StartOnboarding then sets currentStep to Welcome`() =
    onboardingReducer.test(OnboardingState()) {
      send(OnboardingAction.Navigation.StartOnboarding)

      assertState { currentStep == OnboardingStep.Welcome }
      assertHasCommand<Command.LoadPresets>()
    }

  @Test
  fun `when Continue from Welcome then moves to ChoosePreset`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.Welcome)) {
      send(OnboardingAction.Navigation.Continue)

      assertState { currentStep == OnboardingStep.ChoosePreset }
      assertNoEffects()
    }

  @Test
  fun `when Continue from ChoosePreset with regular preset then creates habit directly`() =
    onboardingReducer.test(
      OnboardingState(
        currentStep = OnboardingStep.ChoosePreset,
        selectedPresetId = "water",
        selectedPresetName = "Drink Water",
        selectedColor = DefaultHabitColor,
      ),
    ) {
      send(OnboardingAction.Navigation.Continue)

      assertState {
        isCreatingHabit &&
          habitName == "Drink Water" &&
          error == null
      }
      val effect = assertHasCommand<Command.CreateFirstHabit>()
      assertEquals("Drink Water", effect.name)
      assertEquals("water", effect.presetId)
      assertEquals(DefaultHabitColor, effect.color)
    }

  @Test
  fun `when Continue from ChoosePreset with custom preset then moves to HabitSetup`() =
    onboardingReducer.test(
      OnboardingState(
        currentStep = OnboardingStep.ChoosePreset,
        selectedPresetId = "custom",
        selectedPresetName = "Create your own",
      ),
    ) {
      send(OnboardingAction.Navigation.Continue)

      assertState { currentStep == OnboardingStep.HabitSetup }
      assertNoEffects()
    }

  @Test
  fun `when Continue from ChoosePreset without preset then stays on ChoosePreset`() =
    onboardingReducer.test(
      OnboardingState(
        currentStep = OnboardingStep.ChoosePreset,
        selectedPresetId = null,
      ),
    ) {
      send(OnboardingAction.Navigation.Continue)

      assertState { currentStep == OnboardingStep.ChoosePreset }
      assertNoEffects()
    }

  @Test
  fun `when PresetsLoaded then updates presets in state`() =
    onboardingReducer.test(OnboardingState()) {
      val presets =
        listOf(
          HabitPreset(demoHabit = DemoHabit.WATER),
          HabitPreset(demoHabit = DemoHabit.WALKING),
        )
      send(OnboardingAction.Preset.PresetsLoaded(presets))

      assertState { this.presets == presets }
      assertNoEffects()
    }

  @Test
  fun `when SelectPreset then updates selectedPresetId and selectedPresetName`() =
    onboardingReducer.test(OnboardingState()) {
      send(OnboardingAction.Preset.SelectPreset("water", "Drink Water"))

      assertState {
        selectedPresetId == "water" &&
          selectedPresetName == "Drink Water"
      }
      assertNoEffects()
    }

  @Test
  fun `when UpdateHabitName then updates habitName and clears error`() =
    onboardingReducer.test(
      OnboardingState(
        habitName = "",
        error = OnboardingError.HabitNameRequired,
      ),
    ) {
      send(OnboardingAction.Habit.UpdateHabitName("Morning exercise"))

      assertState {
        habitName == "Morning exercise" &&
          error == null
      }
      assertNoEffects()
    }

  @Test
  fun `when UpdateHabitColor then updates selectedColor`() =
    onboardingReducer.test(OnboardingState()) {
      send(OnboardingAction.Habit.UpdateHabitColor(HabitColor(0xFF2196F3L)))

      assertState { selectedColor == HabitColor(0xFF2196F3L) }
      assertNoEffects()
    }

  @Test
  fun `when CreateHabit with valid name then starts creation`() =
    onboardingReducer.test(
      OnboardingState(
        currentStep = OnboardingStep.HabitSetup,
        habitName = "Exercise",
        selectedPresetId = "custom",
        selectedColor = HabitColor(0xFF4CAF50L),
      ),
    ) {
      send(OnboardingAction.Habit.CreateHabit)

      assertState { isCreatingHabit }
      val effect = assertHasCommand<Command.CreateFirstHabit>()
      assertEquals("Exercise", effect.name)
      assertEquals("custom", effect.presetId)
      assertEquals(HabitColor(0xFF4CAF50L), effect.color)
    }

  @Test
  fun `when CreateHabit with blank name then shows error`() =
    onboardingReducer.test(
      OnboardingState(
        currentStep = OnboardingStep.HabitSetup,
        habitName = "   ",
      ),
    ) {
      send(OnboardingAction.Habit.CreateHabit)

      assertState {
        !isCreatingHabit &&
          error == OnboardingError.HabitNameRequired
      }
      assertNoEffects()
    }

  @Test
  fun `when HabitCreated then moves to Success step`() =
    onboardingReducer.test(
      OnboardingState(
        currentStep = OnboardingStep.HabitSetup,
        isCreatingHabit = true,
      ),
    ) {
      send(OnboardingAction.Habit.HabitCreated)

      assertState {
        !isCreatingHabit &&
          habitCreated &&
          currentStep == OnboardingStep.Success
      }
      assertNoEffects()
    }

  @Test
  fun `when HabitCreationFailed then shows error`() =
    onboardingReducer.test(
      OnboardingState(
        isCreatingHabit = true,
      ),
    ) {
      send(OnboardingAction.Habit.HabitCreationFailed)

      assertState {
        !isCreatingHabit &&
          error == OnboardingError.SaveFailed
      }
      assertNoEffects()
    }

  @Test
  fun `when Skip then emits Skipped notification`() =
    onboardingReducer.test(OnboardingState()) {
      send(OnboardingAction.Navigation.Skip)

      assertHasNotification<Notification.Skipped>()
    }

  @Test
  fun `when GoToDashboard then marks completed and emits Completed`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.Success)) {
      send(OnboardingAction.Completion.GoToDashboard)

      assertHasCommand<Command.MarkOnboardingCompleted>()
      assertHasNotification<Notification.Completed>()
    }

  @Test
  fun `when MarkFirstCheckIn then writes the check-in and does not complete onboarding`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.Success)) {
      send(OnboardingAction.Completion.MarkFirstCheckIn)

      assertCommands(Command.MarkFirstCheckIn)
      assertNoNotifications()
    }

  @Test
  fun `when FirstCheckInCreated then emits notification and completes onboarding`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.Success)) {
      send(OnboardingAction.Completion.FirstCheckInCreated)

      assertCommands(Command.MarkOnboardingCompleted)
      assertNotifications(Notification.FirstCheckInCreated, Notification.Completed)
    }

  @Test
  fun `when the check-in fails and the retry succeeds then onboarding is completed only after the retry`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.Success)) {
      send(OnboardingAction.Completion.MarkFirstCheckIn)
      send(OnboardingAction.Completion.FirstCheckInFailed)
      assertState { currentStep == OnboardingStep.Success && error == OnboardingError.SaveFailed }
      assertNoEffects()

      send(OnboardingAction.Completion.MarkFirstCheckIn)
      assertState { error == null }
      assertCommands(Command.MarkFirstCheckIn)
      assertNoNotifications()

      send(OnboardingAction.Completion.FirstCheckInCreated)
      assertEquals(
        listOf(Command.MarkFirstCheckIn, Command.MarkFirstCheckIn, Command.MarkOnboardingCompleted),
        allEmittedCommands,
      )
      assertEquals(listOf(Notification.FirstCheckInCreated, Notification.Completed), allEmittedNotifications)
    }

  @Test
  fun `when the check-in is being written then a second tap and GoToDashboard do nothing`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.Success)) {
      send(OnboardingAction.Completion.MarkFirstCheckIn)

      send(OnboardingAction.Completion.MarkFirstCheckIn)
      assertNoEffects()

      send(OnboardingAction.Completion.GoToDashboard)
      assertNoEffects()
    }

  @Test
  fun `when the check-in is already created then a late tap does not write another one`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.Success)) {
      send(OnboardingAction.Completion.MarkFirstCheckIn)
      send(OnboardingAction.Completion.FirstCheckInCreated)

      send(OnboardingAction.Completion.MarkFirstCheckIn)

      assertNoEffects()
    }

  @Test
  fun `when GoToDashboard is tapped then a late tap on either button does nothing`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.Success)) {
      send(OnboardingAction.Completion.GoToDashboard)

      send(OnboardingAction.Completion.MarkFirstCheckIn)
      assertNoEffects()

      send(OnboardingAction.Completion.GoToDashboard)
      assertNoEffects()
    }

  @Test
  fun `when the check-in failed then GoToDashboard completes onboarding and clears the error`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.Success)) {
      send(OnboardingAction.Completion.MarkFirstCheckIn)
      send(OnboardingAction.Completion.FirstCheckInFailed)

      send(OnboardingAction.Completion.GoToDashboard)

      assertState { error == null }
      assertCommands(Command.MarkOnboardingCompleted)
      assertNotifications(Notification.Completed)
    }

  @Test
  fun `when a preset habit is being created then a second Continue and Back do nothing`() =
    onboardingReducer.test(waterPresetSelected) {
      send(OnboardingAction.Navigation.Continue)

      send(OnboardingAction.Navigation.Continue)
      assertNoEffects()

      send(OnboardingAction.Navigation.Back)
      assertState { currentStep == OnboardingStep.ChoosePreset }
    }

  @Test
  fun `when a preset habit is being created then the selection does not change`() =
    onboardingReducer.test(waterPresetSelected) {
      send(OnboardingAction.Navigation.Continue)

      send(OnboardingAction.Preset.SelectPreset("reading", "Reading"))
      assertState { selectedPresetId == "water" && selectedPresetName == "Drink Water" }

      send(OnboardingAction.Habit.HabitCreationFailed)
      send(OnboardingAction.Navigation.Continue)
      assertCommands(Command.CreateFirstHabit("Drink Water", "water", DefaultHabitColor))
    }

  @Test
  fun `when a preset habit fails then the error stays on the preset step until the next attempt`() =
    onboardingReducer.test(waterPresetSelected) {
      send(OnboardingAction.Navigation.Continue)
      send(OnboardingAction.Habit.HabitCreationFailed)
      assertState { currentStep == OnboardingStep.ChoosePreset && error == OnboardingError.SaveFailed }

      send(OnboardingAction.Navigation.Continue)

      assertState { error == null }
      assertCommands(Command.CreateFirstHabit("Drink Water", "water", DefaultHabitColor))
    }

  @Test
  fun `when Back from ChoosePreset then clears the error`() =
    onboardingReducer.test(waterPresetSelected.copy(error = OnboardingError.SaveFailed)) {
      send(OnboardingAction.Navigation.Back)

      assertState { currentStep == OnboardingStep.Welcome && error == null }
    }

  @Test
  fun `when Continue from ChoosePreset to HabitSetup then clears the error`() =
    onboardingReducer.test(
      OnboardingState(
        currentStep = OnboardingStep.ChoosePreset,
        selectedPresetId = "custom",
        selectedPresetName = "Create your own",
        error = OnboardingError.SaveFailed,
      ),
    ) {
      send(OnboardingAction.Navigation.Continue)

      assertState { currentStep == OnboardingStep.HabitSetup && error == null }
    }

  @Test
  fun `when Back from HabitSetup then clears the error`() =
    onboardingReducer.test(
      OnboardingState(currentStep = OnboardingStep.HabitSetup, error = OnboardingError.HabitNameRequired),
    ) {
      send(OnboardingAction.Navigation.Back)

      assertState { currentStep == OnboardingStep.ChoosePreset && error == null }
    }

  @Test
  fun `when the habit is already created then late CreateHabit and Continue do not create another one`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.HabitSetup, habitName = "Exercise")) {
      send(OnboardingAction.Habit.CreateHabit)
      send(OnboardingAction.Habit.HabitCreated)

      send(OnboardingAction.Habit.CreateHabit)
      assertNoEffects()

      send(OnboardingAction.Navigation.Continue)
      assertNoEffects()
      assertState { currentStep == OnboardingStep.Success && !isCreatingHabit }
    }

  @Test
  fun `when a custom habit is being created then a second CreateHabit and Back do nothing`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.HabitSetup, habitName = "Exercise")) {
      send(OnboardingAction.Habit.CreateHabit)

      send(OnboardingAction.Habit.CreateHabit)
      assertNoEffects()

      send(OnboardingAction.Navigation.Back)
      assertState { currentStep == OnboardingStep.HabitSetup }
    }

  @Test
  fun `when Back from ChoosePreset then moves to Welcome`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.ChoosePreset)) {
      send(OnboardingAction.Navigation.Back)

      assertState { currentStep == OnboardingStep.Welcome }
      assertNoEffects()
    }

  @Test
  fun `when Back from HabitSetup then moves to ChoosePreset`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.HabitSetup)) {
      send(OnboardingAction.Navigation.Back)

      assertState { currentStep == OnboardingStep.ChoosePreset }
      assertNoEffects()
    }

  @Test
  fun `when Back from Welcome then stays on Welcome`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.Welcome)) {
      send(OnboardingAction.Navigation.Back)

      assertState { currentStep == OnboardingStep.Welcome }
      assertNoEffects()
    }

  @Test
  fun `when Back from Success then stays on Success`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.Success)) {
      send(OnboardingAction.Navigation.Back)

      assertState { currentStep == OnboardingStep.Success }
      assertNoEffects()
    }

  @Test
  fun `when Continue from HabitSetup with valid name then creates habit`() =
    onboardingReducer.test(
      OnboardingState(
        currentStep = OnboardingStep.HabitSetup,
        habitName = "Exercise",
        selectedPresetId = "custom",
        selectedColor = HabitColor(0xFF4CAF50L),
      ),
    ) {
      send(OnboardingAction.Navigation.Continue)

      assertState { isCreatingHabit && error == null }
      val effect = assertHasCommand<Command.CreateFirstHabit>()
      assertEquals("Exercise", effect.name)
      assertEquals("custom", effect.presetId)
      assertEquals(HabitColor(0xFF4CAF50L), effect.color)
    }

  @Test
  fun `when Continue from HabitSetup with blank name then shows error`() =
    onboardingReducer.test(
      OnboardingState(
        currentStep = OnboardingStep.HabitSetup,
        habitName = "  ",
      ),
    ) {
      send(OnboardingAction.Navigation.Continue)

      assertState {
        !isCreatingHabit &&
          error == OnboardingError.HabitNameRequired
      }
      assertNoEffects()
    }

  @Test
  fun `when Continue from Success then does nothing`() =
    onboardingReducer.test(OnboardingState(currentStep = OnboardingStep.Success)) {
      send(OnboardingAction.Navigation.Continue)

      assertState { currentStep == OnboardingStep.Success }
      assertNoEffects()
    }
}
