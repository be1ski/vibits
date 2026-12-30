package space.be1ski.vibits.feature.onboarding.presentation.view

import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.core.utils.habits.DemoHabit
import space.be1ski.vibits.feature.onboarding.domain.model.HabitPreset
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingError
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingState
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingStep
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class OnboardingUiTest {
  @Test
  fun `when Enter is pressed in the name field then no line break is added`() =
    runCompactUiTest {
      var state by mutableStateOf(OnboardingState(currentStep = OnboardingStep.HabitSetup, habitName = "Gym"))
      setThemedContent {
        OnboardingScreen(
          state = state,
          onAction = { if (it is OnboardingAction.Habit.UpdateHabitName) state = state.copy(habitName = it.name) },
        )
      }

      onNodeWithTag(OnboardingTestTags.HABIT_SETUP_NAME_FIELD).performClick()
      onNodeWithTag(OnboardingTestTags.HABIT_SETUP_NAME_FIELD).performKeyInput { pressKey(Key.Enter) }
      waitForIdle()

      assertEquals("Gym", state.habitName)
    }

  @Test
  fun `when the check-in is being written then both buttons of the success step are disabled`() =
    runCompactUiTest {
      setThemedContent {
        OnboardingScreen(
          state = OnboardingState(currentStep = OnboardingStep.Success, isFinishingOnboarding = true),
          onAction = {},
        )
      }

      onNodeWithTag(OnboardingTestTags.SUCCESS_CHECKIN_BUTTON).assertIsNotEnabled()
      onNodeWithTag(OnboardingTestTags.SUCCESS_DASHBOARD_BUTTON).assertIsNotEnabled()
    }

  @Test
  fun `when the check-in failed then the same button retries it`() =
    runCompactUiTest {
      val actions = mutableListOf<OnboardingAction>()
      setThemedContent {
        OnboardingScreen(
          state = OnboardingState(currentStep = OnboardingStep.Success, error = OnboardingError.SaveFailed),
          onAction = { actions += it },
        )
      }
      waitForIdle()
      actions.clear()

      onNodeWithTag(OnboardingTestTags.SUCCESS_CHECKIN_BUTTON).performClick()

      assertEquals(listOf<OnboardingAction>(OnboardingAction.Completion.MarkFirstCheckIn), actions)
    }

  @Test
  fun `when a preset habit is being created then Continue and Back are disabled`() =
    runCompactUiTest {
      var state by mutableStateOf(
        OnboardingState(
          currentStep = OnboardingStep.ChoosePreset,
          presets = listOf(HabitPreset(DemoHabit.WATER)),
          selectedPresetId = "water",
        ),
      )
      setThemedContent { OnboardingScreen(state = state, onAction = {}) }
      onNodeWithTag(OnboardingTestTags.CHOOSE_PRESET_CONTINUE_BUTTON).assertIsEnabled()
      onNodeWithTag(OnboardingTestTags.CHOOSE_PRESET_BACK_BUTTON).assertIsEnabled()

      state = state.copy(isCreatingHabit = true)
      waitForIdle()

      onNodeWithTag(OnboardingTestTags.CHOOSE_PRESET_CONTINUE_BUTTON).assertIsNotEnabled()
      onNodeWithTag(OnboardingTestTags.CHOOSE_PRESET_BACK_BUTTON).assertIsNotEnabled()
    }

  @Test
  fun `when a preset habit is being created then the preset cards are disabled`() =
    withLocale(Locale.ENGLISH) {
      runCompactUiTest {
        var state by mutableStateOf(presetStep)
        setThemedContent { OnboardingScreen(state = state, onAction = {}) }
        onNodeWithText("Reading").assertIsEnabled()

        state = state.copy(isCreatingHabit = true)
        waitForIdle()

        onNodeWithText("Reading").assertIsNotEnabled()
      }
    }

  @Test
  fun `when the check-in failed on a low window then the error and both buttons are displayed`() =
    onLowWindowsAfterFailure(OnboardingState(currentStep = OnboardingStep.Success)) {
      onNodeWithTag(OnboardingTestTags.SUCCESS_ERROR).assertIsDisplayed()
      assertButtonIsDisplayed(OnboardingTestTags.SUCCESS_CHECKIN_BUTTON)
      assertButtonIsDisplayed(OnboardingTestTags.SUCCESS_DASHBOARD_BUTTON)
    }

  @Test
  fun `when a custom habit failed on a low window then the error and the create button are displayed`() =
    onLowWindowsAfterFailure(OnboardingState(currentStep = OnboardingStep.HabitSetup, habitName = "Gym")) {
      onNodeWithText("Das Speichern ist fehlgeschlagen. Versuchen Sie es erneut.", useUnmergedTree = true).assertIsDisplayed()
      assertButtonIsDisplayed(OnboardingTestTags.HABIT_SETUP_CREATE_BUTTON)
    }

  @Test
  fun `when a preset habit failed on a low window then the error and Continue are displayed`() =
    onLowWindowsAfterFailure(presetStep) {
      onNodeWithTag(OnboardingTestTags.CHOOSE_PRESET_ERROR).assertIsDisplayed()
      assertButtonIsDisplayed(OnboardingTestTags.CHOOSE_PRESET_CONTINUE_BUTTON)
    }

  private val presetStep =
    OnboardingState(
      currentStep = OnboardingStep.ChoosePreset,
      presets = listOf(HabitPreset(DemoHabit.WATER), HabitPreset(DemoHabit.READING)),
      selectedPresetId = "water",
    )

  /** With the long German texts the error used to take the place of the button at these sizes. */
  private fun onLowWindowsAfterFailure(
    initialState: OnboardingState,
    assertions: ComposeUiTest.() -> Unit,
  ) = withLocale(Locale.GERMAN) {
    listOf(720 to 320, 360 to 470).forEach { (width, height) ->
      runDesktopComposeUiTest(width = width, height = height) {
        var state by mutableStateOf(initialState)
        setThemedContent(wideLayout = false) { OnboardingScreen(state = state, onAction = {}) }
        waitForIdle()
        state = state.copy(error = OnboardingError.SaveFailed)
        waitForIdle()
        assertions()
      }
    }
  }

  private fun ComposeUiTest.assertButtonIsDisplayed(tag: String) {
    onNodeWithTag(tag).assertIsDisplayed().assertHeightIsEqualTo(ButtonDefaults.MinHeight)
  }

  private fun withLocale(
    locale: Locale,
    block: () -> Unit,
  ) {
    val previous = Locale.getDefault()
    Locale.setDefault(locale)
    try {
      block()
    } finally {
      Locale.setDefault(previous)
    }
  }
}
