package space.be1ski.vibits.feature.mode.presentation.view

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertAll
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_cancel
import space.be1ski.vibits.core.strings.generated.action_discard_and_switch
import space.be1ski.vibits.core.strings.generated.action_use_saved
import space.be1ski.vibits.core.strings.generated.msg_connection_failed
import space.be1ski.vibits.core.strings.generated.msg_save_failed
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.core.ui.form.DISCARD_UNSENT_CHANGES_TEST_TAG
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ModeSelectionConnectionUiTest {
  private val credentialsDialog =
    ModeSelectionState(showCredentialsDialog = true, isKeychainAvailable = true, baseUrl = "https://b.example", token = "token-b")
  private val quickEntry = ModeSelectionState(showQuickOnlineDialog = true, hasStoredCredentials = true)
  private val both = listOf(credentialsDialog, quickEntry)

  @Test
  fun `when unsent changes would be lost then the question lies on top and each button sends only its answer`() =
    inBothLayouts { wideLayout ->
      mapOf(
        Res.string.action_discard_and_switch to ModeSelectionAction.Connection.ConfirmDiscard,
        Res.string.action_cancel to ModeSelectionAction.Connection.CancelDiscard,
      ).forEach { (label, answer) ->
        both.forEach { dialog ->
          val feature = start(dialog.copy(showDiscardQuestion = true), wideLayout)
          onNodeWithTag(DISCARD_UNSENT_CHANGES_TEST_TAG).assertIsDisplayed()

          textIn(DISCARD_UNSENT_CHANGES_TEST_TAG, label).assertIsDisplayed().performClick()
          waitForIdle()

          assertEquals(listOf<ModeSelectionAction>(answer), feature.actions)
        }
      }
    }

  @Test
  fun `when a check or the connect step runs then no button and no field of the dialogs is enabled`() =
    inBothLayouts { wideLayout ->
      listOf<ModeSelectionState.() -> ModeSelectionState>(
        { copy(isValidating = true) },
        { copy(isConnecting = true) },
        { copy(isConnecting = true, showDiscardQuestion = true) },
      ).forEach { busy ->
        start(credentialsDialog.busy(), wideLayout)
        buttonsIn(ModeSelectionTestTags.CREDENTIALS_DIALOG).assertCountEquals(3).assertAll(isNotEnabled())
        fields().assertCountEquals(2).assertAll(isNotEnabled())

        start(quickEntry.busy(), wideLayout)
        buttonsIn(ModeSelectionTestTags.QUICK_ONLINE_DIALOG).assertCountEquals(2).assertAll(isNotEnabled())
      }
      buttonsIn(DISCARD_UNSENT_CHANGES_TEST_TAG).assertCountEquals(2).assertAll(isNotEnabled())
    }

  @Test
  fun `when nothing runs then the buttons and fields of the dialogs are enabled`() =
    inBothLayouts { wideLayout ->
      start(credentialsDialog, wideLayout)
      buttonsIn(ModeSelectionTestTags.CREDENTIALS_DIALOG).assertCountEquals(3).assertAll(isEnabled())
      fields().assertCountEquals(2).assertAll(isEnabled())

      start(quickEntry, wideLayout)
      buttonsIn(ModeSelectionTestTags.QUICK_ONLINE_DIALOG).assertCountEquals(2).assertAll(isEnabled())
    }

  @Test
  fun `when the quick entry failed then its dialog says why and Use saved tries again`() =
    inBothLayouts { wideLayout ->
      mapOf(
        CredentialValidationError.CONNECTION_FAILED to Res.string.msg_connection_failed,
        CredentialValidationError.SAVE_FAILED to Res.string.msg_save_failed,
      ).forEach { (error, message) ->
        val feature = start(quickEntry.copy(error = error), wideLayout)
        textIn(ModeSelectionTestTags.QUICK_ONLINE_DIALOG, message).assertIsDisplayed()

        textIn(ModeSelectionTestTags.QUICK_ONLINE_DIALOG, Res.string.action_use_saved).performClick()
        waitForIdle()

        assertEquals(listOf<ModeSelectionAction>(ModeSelectionAction.QuickOnline.UseStoredCredentials), feature.actions)
      }
    }

  private fun inBothLayouts(test: suspend ComposeUiTest.(Boolean) -> Unit) =
    listOf(true, false).forEach { wideLayout -> runWideUiTest { test(wideLayout) } }

  private fun ComposeUiTest.start(
    state: ModeSelectionState,
    wideLayout: Boolean,
  ): RecordingFeature<ModeSelectionAction, ModeSelectionState, ModeSelectionEffect.Command, ModeSelectionEffect.Notification> {
    val feature =
      RecordingFeature<ModeSelectionAction, ModeSelectionState, ModeSelectionEffect.Command, ModeSelectionEffect.Notification>(state)
    setThemedContent(wideLayout = wideLayout) { ModeSelectionScreen(feature) }
    waitForIdle()
    return feature
  }

  private suspend fun ComposeUiTest.textIn(
    dialogTag: String,
    text: StringResource,
  ): SemanticsNodeInteraction = onNode(hasText(getString(text)) and hasAnyAncestor(hasTestTag(dialogTag)))

  private fun ComposeUiTest.buttonsIn(dialogTag: String) =
    onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button) and hasAnyAncestor(hasTestTag(dialogTag)))

  // Not hasSetTextAction: a disabled field has none.
  private fun ComposeUiTest.fields() = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
}
