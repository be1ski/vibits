package space.be1ski.vibits.feature.onboarding.presentation.view

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingState
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The windows are 400 wide with density 1, so a dp is a pixel. */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class OnboardingInsetsUiTest {
  private val phone =
    object : PlatformWindowInsets {
      override val displayCutout = PlatformInsets(left = 40, top = 0, right = 0, bottom = 0)
      override val systemBars = PlatformInsets(left = 0, top = 30, right = 50, bottom = 20)
    }
  private val phoneWithKeyboard =
    object : PlatformWindowInsets by phone {
      override val ime = PlatformInsets(left = 0, top = 0, right = 0, bottom = 260)
    }

  @Test
  fun `when the keyboard opens in a low window then the name field keeps its bounds`() =
    listOf(448, 479).forEach { height ->
      habitSetupTest(height) { openKeyboard ->
        val before = boundsOf(OnboardingTestTags.HABIT_SETUP_NAME_FIELD)
        openKeyboard()
        assertEquals(before, boundsOf(OnboardingTestTags.HABIT_SETUP_NAME_FIELD), "window height $height")
      }
    }

  @Test
  fun `when the keyboard opens in a low window then the create button keeps its bounds`() =
    listOf(448, 479).forEach { height ->
      habitSetupTest(height) { openKeyboard ->
        val before = boundsOf(OnboardingTestTags.HABIT_SETUP_CREATE_BUTTON)
        openKeyboard()
        assertEquals(before, boundsOf(OnboardingTestTags.HABIT_SETUP_CREATE_BUTTON), "window height $height")
      }
    }

  @Test
  fun `when the keyboard opens in a high window then the create button stands above it`() =
    listOf(480 to 220f, 997 to 737f).forEach { (height, keyboardTop) ->
      habitSetupTest(height) { openKeyboard ->
        openKeyboard()
        val button = boundsOf(OnboardingTestTags.HABIT_SETUP_CREATE_BUTTON)
        assertTrue(button.bottom <= keyboardTop, "window height $height: $button is not above $keyboardTop")
      }
    }

  @Test
  fun `when system bars and a cutout cover the edges of a low window then the content keeps clear of them`() =
    habitSetupTest(height = 448) {
      assertEquals(Rect(left = 40f, top = 30f, right = 350f, bottom = 428f), boundsOf(OnboardingTestTags.HABIT_SETUP_SCREEN))
    }

  private fun ComposeUiTest.boundsOf(tag: String): Rect = onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInWindow

  private fun habitSetupTest(
    height: Int,
    block: ComposeUiTest.(openKeyboard: () -> Unit) -> Unit,
  ) = runDesktopComposeUiTest(width = 400, height = height) {
    var insets by mutableStateOf<PlatformWindowInsets>(phone)
    setThemedContent(wideLayout = false) {
      CompositionLocalProvider(LocalPlatformWindowInsets provides insets) {
        OnboardingScreen(state = OnboardingState(currentStep = OnboardingStep.HabitSetup), onAction = {})
      }
    }
    waitForIdle()
    block {
      insets = phoneWithKeyboard
      waitForIdle()
    }
  }
}
