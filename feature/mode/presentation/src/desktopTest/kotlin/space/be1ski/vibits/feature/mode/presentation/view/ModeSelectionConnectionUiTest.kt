package space.be1ski.vibits.feature.mode.presentation.view

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertAll
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.height
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_cancel
import space.be1ski.vibits.core.strings.generated.action_discard_and_switch
import space.be1ski.vibits.core.strings.generated.action_use_saved
import space.be1ski.vibits.core.strings.generated.mode_demo_desc
import space.be1ski.vibits.core.strings.generated.mode_offline_desc
import space.be1ski.vibits.core.strings.generated.msg_connection_failed
import space.be1ski.vibits.core.strings.generated.msg_connection_failed_hint
import space.be1ski.vibits.core.strings.generated.msg_https_required
import space.be1ski.vibits.core.strings.generated.msg_save_failed
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.core.ui.form.DISCARD_UNSENT_CHANGES_TEST_TAG
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ModeSelectionConnectionUiTest {
  private val credentialsDialog =
    ModeSelectionState(showCredentialsDialog = true, baseUrl = "https://b.example", token = "token-b")
  private val quickEntry = ModeSelectionState(showQuickOnlineDialog = true)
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
  fun `when a check runs then only Cancel is enabled and it closes the dialog like a tap outside`() =
    inBothLayouts { wideLayout ->
      mapOf(
        ModeSelectionTestTags.CREDENTIALS_DIALOG to Triple(credentialsDialog, 2, ModeSelectionAction.Dialog.Dismiss),
        ModeSelectionTestTags.QUICK_ONLINE_DIALOG to Triple(quickEntry, 0, ModeSelectionAction.QuickOnline.Dismiss),
      ).forEach { (dialogTag, entry) ->
        val (dialog, fieldCount, dismiss) = entry
        val feature = start(dialog.copy(isValidating = true), wideLayout)
        buttonsIn(dialogTag).assertCountEquals(2).filter(isEnabled()).assertCountEquals(1)
        fields().assertCountEquals(fieldCount).assertAll(isNotEnabled())

        textIn(dialogTag, Res.string.action_cancel).assertIsEnabled().performClick()
        waitForIdle()
        assertEquals(listOf(dismiss), feature.actions)

        tapOutside(dialogTag)
        assertEquals(listOf(dismiss, dismiss), feature.actions)
      }
    }

  @Test
  fun `when the connect step runs then a tap outside closes no dialog`() =
    inBothLayouts { wideLayout ->
      mapOf(
        ModeSelectionTestTags.CREDENTIALS_DIALOG to credentialsDialog,
        ModeSelectionTestTags.QUICK_ONLINE_DIALOG to quickEntry,
      ).forEach { (dialogTag, dialog) ->
        val feature = start(dialog.copy(isConnecting = true), wideLayout)

        tapOutside(dialogTag)

        assertEquals(emptyList(), feature.actions)
      }
    }

  @Test
  fun `when the connect step runs then no button and no field of the dialogs is enabled`() =
    inBothLayouts { wideLayout ->
      listOf<ModeSelectionState.() -> ModeSelectionState>(
        { copy(isConnecting = true) },
        { copy(isConnecting = true, showDiscardQuestion = true) },
      ).forEach { busy ->
        start(credentialsDialog.busy(), wideLayout)
        buttonsIn(ModeSelectionTestTags.CREDENTIALS_DIALOG).assertCountEquals(2).assertAll(isNotEnabled())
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
      buttonsIn(ModeSelectionTestTags.CREDENTIALS_DIALOG).assertCountEquals(2).assertAll(isEnabled())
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

  @Test
  fun `when the platform refuses an http address then both dialogs ask for https without the hint about address and token`() =
    inBothLayouts { wideLayout ->
      mapOf(
        ModeSelectionTestTags.CREDENTIALS_DIALOG to credentialsDialog,
        ModeSelectionTestTags.QUICK_ONLINE_DIALOG to quickEntry,
      ).forEach { (dialogTag, dialog) ->
        start(dialog.copy(error = CredentialValidationError.HTTPS_REQUIRED), wideLayout)

        textIn(dialogTag, Res.string.msg_https_required).assertIsDisplayed()
        textIn(dialogTag, Res.string.msg_connection_failed_hint).assertDoesNotExist()
      }
    }

  /** In Russian the descriptions take two lines on a phone and the message takes one. */
  @Test
  fun `when a chosen mode could not be stored then its card says so instead of the description and no card moves`() =
    listOf(true, false).forEach { wideLayout ->
      cardTest("ru", wideLayout) {
        start(ModeSelectionState(), wideLayout)
        val boundsBefore = cardBounds()

        mapOf(
          AppMode.OFFLINE to Res.string.mode_offline_desc,
          AppMode.DEMO to Res.string.mode_demo_desc,
        ).forEach { (mode, description) ->
          start(ModeSelectionState(unsavedMode = mode), wideLayout)

          onAllNodes(hasText(getString(Res.string.msg_save_failed)), useUnmergedTree = true).assertCountEquals(1)
          messageIn(cards.getValue(mode)).assertIsDisplayed()
          onNode(hasText(getString(description)), useUnmergedTree = true).assertDoesNotExist()
          assertEquals(boundsBefore, cardBounds(), "$mode, wide $wideLayout")
        }
      }
    }

  /** In German the description of Demo takes one line on a phone and the message takes two. */
  @Test
  fun `when the message is longer than the description then the card grows for it`() =
    cardTest("de", wideLayout = false) {
      start(ModeSelectionState(), wideLayout = false)
      val heightBefore = onNodeWithTag(ModeSelectionTestTags.DEMO_CARD).getUnclippedBoundsInRoot().height

      start(ModeSelectionState(unsavedMode = AppMode.DEMO), wideLayout = false)

      assertTrue(onNodeWithTag(ModeSelectionTestTags.DEMO_CARD).getUnclippedBoundsInRoot().height > heightBefore)
      val buttonTop = onNodeWithTag(ModeSelectionTestTags.DEMO_BUTTON).getUnclippedBoundsInRoot().top
      assertTrue(messageIn(ModeSelectionTestTags.DEMO_CARD).getUnclippedBoundsInRoot().bottom <= buttonTop)
    }

  private val cards =
    mapOf(
      AppMode.ONLINE to ModeSelectionTestTags.ONLINE_CARD,
      AppMode.OFFLINE to ModeSelectionTestTags.OFFLINE_CARD,
      AppMode.DEMO to ModeSelectionTestTags.DEMO_CARD,
    )

  private fun ComposeUiTest.cardBounds() = cards.mapValues { (_, card) -> onNodeWithTag(card).getUnclippedBoundsInRoot() }

  private suspend fun ComposeUiTest.messageIn(card: String): SemanticsNodeInteraction =
    onNode(hasText(getString(Res.string.msg_save_failed)) and hasAnyAncestor(hasTestTag(card)), useUnmergedTree = true)

  private fun cardTest(
    languageTag: String,
    wideLayout: Boolean,
    test: suspend ComposeUiTest.() -> Unit,
  ) {
    val previous = Locale.getDefault()
    Locale.setDefault(Locale.forLanguageTag(languageTag))
    try {
      if (wideLayout) runWideUiTest(test) else runDesktopComposeUiTest(width = 360, height = 840, block = test)
    } finally {
      Locale.setDefault(previous)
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

  private fun ComposeUiTest.tapOutside(dialogTag: String) {
    onNode(isRoot() and hasAnyDescendant(hasTestTag(dialogTag))).performTouchInput { click(Offset(8f, 8f)) }
    waitForIdle()
  }

  // Not hasSetTextAction: a disabled field has none.
  private fun ComposeUiTest.fields() = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
}
