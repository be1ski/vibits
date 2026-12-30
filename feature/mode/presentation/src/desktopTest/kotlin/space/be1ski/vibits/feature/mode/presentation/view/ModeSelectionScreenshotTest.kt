package space.be1ski.vibits.feature.mode.presentation.view

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.msg_save_failed
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.core.ui.form.DISCARD_UNSENT_CHANGES_TEST_TAG
import space.be1ski.vibits.core.ui.test.captureAllVariants
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class ModeSelectionScreenshotTest {
  private fun createFeature(state: ModeSelectionState = ModeSelectionState()) =
    RecordingFeature<
      ModeSelectionAction,
      ModeSelectionState,
      ModeSelectionEffect.Command,
      ModeSelectionEffect.Notification,
    >(state)

  @Test
  fun `when default state then captures mode selection screen`() =
    captureAllVariants(
      "mode_selection_default",
      assertions = { onNodeWithTag(ModeSelectionTestTags.ONLINE_CARD).assertIsDisplayed() },
    ) { ModeSelectionScreen(createFeature()) }

  @Test
  fun `when the chosen mode could not be stored then captures the message on its card`() =
    captureAllVariants(
      "mode_selection_save_failed",
      assertions = {
        val message = hasText(runBlocking { getString(Res.string.msg_save_failed) })
        onNode(message and hasAnyAncestor(hasTestTag(ModeSelectionTestTags.OFFLINE_CARD)), useUnmergedTree = true).assertIsDisplayed()
      },
    ) {
      ModeSelectionScreen(createFeature(ModeSelectionState(unsavedMode = AppMode.OFFLINE)))
    }

  @Test
  fun `when quick online dialog shown then captures dialog`() =
    captureAllVariants(
      "mode_selection_quick_online_dialog",
      assertions = { onNodeWithTag(ModeSelectionTestTags.QUICK_ONLINE_DIALOG).assertIsDisplayed() },
    ) {
      ModeSelectionScreen(createFeature(ModeSelectionState(showQuickOnlineDialog = true)))
    }

  @Test
  fun `when credentials dialog shown then captures dialog`() =
    captureAllVariants(
      "mode_selection_credentials_dialog",
      assertions = { onNodeWithTag(ModeSelectionTestTags.CREDENTIALS_DIALOG).assertIsDisplayed() },
    ) {
      ModeSelectionScreen(createFeature(ModeSelectionState(showCredentialsDialog = true)))
    }

  @Test
  fun `when credentials dialog has error then captures error state`() =
    captureAllVariants(
      "mode_selection_credentials_error",
      assertions = { onNodeWithTag(ModeSelectionTestTags.CREDENTIALS_DIALOG).assertIsDisplayed() },
    ) {
      ModeSelectionScreen(
        createFeature(
          ModeSelectionState(
            showCredentialsDialog = true,
            error = CredentialValidationError.CONNECTION_FAILED,
          ),
        ),
      )
    }

  @Test
  fun `when the platform refuses an http address then captures the credentials dialog`() =
    captureAllVariants(
      "mode_selection_credentials_https_required",
      assertions = { onNodeWithTag(ModeSelectionTestTags.CREDENTIALS_DIALOG).assertIsDisplayed() },
    ) {
      ModeSelectionScreen(
        createFeature(
          ModeSelectionState(
            showCredentialsDialog = true,
            baseUrl = "http://memos.example.com",
            token = "token",
            error = CredentialValidationError.HTTPS_REQUIRED,
          ),
        ),
      )
    }

  @Test
  fun `when unsent changes would be lost then captures the question over the credentials dialog`() =
    captureAllVariants(
      "mode_selection_discard_question",
      assertions = { onNodeWithTag(DISCARD_UNSENT_CHANGES_TEST_TAG).assertIsDisplayed() },
    ) {
      ModeSelectionScreen(
        createFeature(
          ModeSelectionState(
            showCredentialsDialog = true,
            baseUrl = "https://memos.example.com",
            token = "token",
            showDiscardQuestion = true,
          ),
        ),
      )
    }

  @Test
  fun `when the quick entry has an error then captures it`() =
    captureAllVariants(
      "mode_selection_quick_online_error",
      assertions = { onNodeWithTag(ModeSelectionTestTags.QUICK_ONLINE_DIALOG).assertIsDisplayed() },
    ) {
      ModeSelectionScreen(
        createFeature(ModeSelectionState(showQuickOnlineDialog = true, error = CredentialValidationError.CONNECTION_FAILED)),
      )
    }

  @Test
  fun `when the quick entry is being checked then captures its dialog with the spinner`() =
    captureAllVariants(
      "mode_selection_quick_online_checking",
      assertions = { onNodeWithTag(ModeSelectionTestTags.QUICK_ONLINE_DIALOG).assertIsDisplayed() },
    ) {
      ModeSelectionScreen(createFeature(ModeSelectionState(showQuickOnlineDialog = true, isValidating = true)))
    }
}
