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
import space.be1ski.vibits.core.strings.generated.msg_reset_failed
import space.be1ski.vibits.core.strings.generated.msg_save_failed
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.core.ui.form.OTHER_DATA_TEST_TAG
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
  fun `when a reset left something behind then captures the message`() =
    captureAllVariants(
      "mode_selection_reset_failed",
      assertions = { onNode(hasText(runBlocking { getString(Res.string.msg_reset_failed) })).assertIsDisplayed() },
    ) {
      ModeSelectionScreen(createFeature(ModeSelectionState(isResetFailed = true)))
    }

  @Test
  fun `when the offline data of an old version was saved then captures its button and the path`() =
    captureAllVariants(
      "mode_selection_old_data",
      assertions = { onNodeWithTag(ModeSelectionTestTags.OLD_DATA_BUTTON).assertIsDisplayed() },
    ) {
      val path = "/Users/alice/Documents/Vibits/vibits_old_2026-12-31T10-00-00.json"
      ModeSelectionScreen(createFeature(ModeSelectionState(hasOldData = true, oldDataFile = path)))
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
            error = CredentialValidationError.NoServer,
          ),
        ),
      )
    }

  @Test
  fun `when the storage of the server is down then captures the credentials dialog`() =
    captureAllVariants(
      "mode_selection_storage_down",
      assertions = { onNodeWithTag(ModeSelectionTestTags.CREDENTIALS_DIALOG).assertIsDisplayed() },
    ) {
      ModeSelectionScreen(
        createFeature(
          ModeSelectionState(
            showCredentialsDialog = true,
            baseUrl = "https://vibits.example.com",
            token = "key",
            error = CredentialValidationError.StorageDown("unreachable"),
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
            baseUrl = "http://vibits.example.com",
            token = "key",
            error = CredentialValidationError.HttpsRequired,
          ),
        ),
      )
    }

  @Test
  fun `when the address leads to other data then captures the question over the credentials dialog`() =
    captureAllVariants(
      "mode_selection_discard_question",
      assertions = { onNodeWithTag(OTHER_DATA_TEST_TAG).assertIsDisplayed() },
    ) {
      ModeSelectionScreen(
        createFeature(
          ModeSelectionState(
            showCredentialsDialog = true,
            baseUrl = "https://vibits.example.com",
            token = "key",
            unsentToDrop = 3,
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
        createFeature(ModeSelectionState(showQuickOnlineDialog = true, error = CredentialValidationError.NoServer)),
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
