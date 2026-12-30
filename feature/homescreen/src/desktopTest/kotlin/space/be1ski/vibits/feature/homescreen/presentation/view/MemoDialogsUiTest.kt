package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.reducer.memosReducer
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.WriteFailure
import kotlin.test.Test
import kotlin.test.assertEquals

private const val SAVE_FAILED = "Couldn't save the memo. Try again."
private const val SHORT_WINDOW_WIDTH = 600
private const val SHORT_WINDOW_HEIGHT = 360

@OptIn(ExperimentalTestApi::class)
class MemoDialogsUiTest {
  private val memo = Memo(name = "memos/1", content = "Buy milk")
  private val longDraft = (1..40).joinToString("\n") { "Line $it" }
  private val isReadOnly = SemanticsMatcher.expectValue(SemanticsProperties.IsEditable, false)

  @Test
  fun `when creating a memo fails then the draft and the error stay and Create sends a new write`() =
    withEnglishLocale {
      runWideUiTest {
        val host = MemoDialogHost(MemosState(showCreateDialog = true, createDialogContent = "Buy milk"))
        setThemedContent { MemoCreateDialog(host.state, host::dispatch) }

        onNodeWithText("Create").performClick()
        host.dispatch(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))

        onNodeWithText("Buy milk").assertIsDisplayed()
        onNodeWithText(SAVE_FAILED).assertIsDisplayed()
        onNodeWithText("Create").assertIsEnabled().performClick()
        assertEquals(listOf<MemosEffect.Write>(MemosEffect.CreateMemo("Buy milk", 1), MemosEffect.CreateMemo("Buy milk", 2)), host.writes)
      }
    }

  @Test
  fun `when editing a memo fails then the draft and the error stay and Save sends a new write`() =
    withEnglishLocale {
      runWideUiTest {
        val host =
          MemoDialogHost(
            MemosState(memos = listOf(memo), showEditDialog = true, editDialogContent = "Buy oat milk", editDialogMemo = memo),
          )
        setThemedContent { MemoEditDialog(host.state, host::dispatch) }

        onNodeWithText("Save").performClick()
        host.dispatch(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))

        onNodeWithText("Buy oat milk").assertIsDisplayed()
        onNodeWithText(SAVE_FAILED).assertIsDisplayed()
        onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(
          listOf<MemosEffect.Write>(
            MemosEffect.UpdateMemo(memo, "Buy oat milk", 1),
            MemosEffect.UpdateMemo(memo, "Buy oat milk", 2),
          ),
          host.writes,
        )
      }
    }

  @Test
  fun `when the create dialog is saving then the draft is read-only until the write fails`() =
    withEnglishLocale {
      runWideUiTest {
        val host = MemoDialogHost(MemosState(showCreateDialog = true, createDialogContent = "Buy milk"))
        setThemedContent { MemoCreateDialog(host.state, host::dispatch) }

        onNodeWithText("Create").performClick()
        onNodeWithText("Buy milk").assertIsEnabled().assert(isReadOnly)
        onNodeWithText("Create").assertIsNotEnabled()

        host.dispatch(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
        onNodeWithText("Buy milk").performTextReplacement("Call mom")
        assertEquals("Call mom", host.state.createDialogContent)
      }
    }

  @Test
  fun `when the edit dialog is saving then the draft is read-only until the write fails`() =
    withEnglishLocale {
      runWideUiTest {
        val host =
          MemoDialogHost(
            MemosState(memos = listOf(memo), showEditDialog = true, editDialogContent = "Buy oat milk", editDialogMemo = memo),
          )
        setThemedContent { MemoEditDialog(host.state, host::dispatch) }

        onNodeWithText("Save").performClick()
        onNodeWithText("Buy oat milk").assertIsEnabled().assert(isReadOnly)
        onNodeWithText("Save").assertIsNotEnabled()

        host.dispatch(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
        onNodeWithText("Buy oat milk").performTextReplacement("Buy eggs")
        assertEquals("Buy eggs", host.state.editDialogContent)
      }
    }

  @Test
  fun `when a long draft fails to create in a short window then the error is visible`() =
    withEnglishLocale {
      runDesktopComposeUiTest(width = SHORT_WINDOW_WIDTH, height = SHORT_WINDOW_HEIGHT) {
        val state = MemosState(showCreateDialog = true, createDialogContent = longDraft, createDialogFailed = true)
        setThemedContent { MemoCreateDialog(state) {} }

        onNodeWithText(SAVE_FAILED).assertIsDisplayed()
        onNodeWithText("Create").assertIsDisplayed()
      }
    }

  @Test
  fun `when a long draft fails to save in a short window then the error is visible`() =
    withEnglishLocale {
      runDesktopComposeUiTest(width = SHORT_WINDOW_WIDTH, height = SHORT_WINDOW_HEIGHT) {
        val state = MemosState(showEditDialog = true, editDialogContent = longDraft, editDialogMemo = memo, editDialogFailed = true)
        setThemedContent { MemoEditDialog(state) {} }

        onNodeWithText(SAVE_FAILED).assertIsDisplayed()
        onNodeWithText("Save").assertIsDisplayed()
      }
    }

  @Test
  fun `when the create dialog is tapped outside and opened again then it shows the typed text`() =
    createDialogTest { host ->
      onNode(hasSetTextAction()).performTextInput("Buy milk")
      tapOutsideDialog()
      onNodeWithText("Create").assertDoesNotExist()

      host.dispatch(MemosAction.CreateDialog.ShowCreateDialog)
      onNodeWithText("Buy milk").assertIsDisplayed()
    }

  @Test
  fun `when the edit dialog is tapped outside and opened again then it shows the typed text`() =
    editDialogTest { host ->
      onNode(hasSetTextAction()).performTextReplacement("Buy oat milk")
      tapOutsideDialog()
      onNodeWithText("Save").assertDoesNotExist()

      host.dispatch(MemosAction.EditDialog.ShowEditDialog(memo))
      onNodeWithText("Buy oat milk").assertIsDisplayed()
    }

  @Test
  fun `when the create dialog is cancelled and opened again then it is empty`() =
    createDialogTest { host ->
      onNode(hasSetTextAction()).performTextInput("Buy milk")
      onNodeWithText("Cancel").performClick()
      onNodeWithText("Create").assertDoesNotExist()

      host.dispatch(MemosAction.CreateDialog.ShowCreateDialog)
      onNode(hasSetTextAction()).assert(hasEditableText(""))
    }

  @Test
  fun `when the edit dialog is cancelled and opened again then it shows the memo`() =
    editDialogTest { host ->
      onNode(hasSetTextAction()).performTextReplacement("Buy oat milk")
      onNodeWithText("Cancel").performClick()
      onNodeWithText("Save").assertDoesNotExist()

      host.dispatch(MemosAction.EditDialog.ShowEditDialog(memo))
      onNode(hasSetTextAction()).assert(hasEditableText("Buy milk"))
    }

  @Test
  fun `when a new memo is typed faster than the state answers then Create sends every letter`() =
    createDialogTest { host ->
      host.holdActions()
      typeOneLetterPerFrame("abc")
      onNode(hasSetTextAction()).assert(hasEditableText("abc"))
      onNodeWithText("Create").assertIsEnabled().performClick()
      host.releaseActions()

      assertEquals(listOf<MemosEffect.Write>(MemosEffect.CreateMemo("abc", 1)), host.writes)
    }

  @Test
  fun `when an edit is typed faster than the state answers then Save sends every letter`() =
    editDialogTest { host ->
      onNode(hasSetTextAction()).performTextClearance()
      host.holdActions()
      typeOneLetterPerFrame("abc")
      onNode(hasSetTextAction()).assert(hasEditableText("abc"))
      onNodeWithText("Save").assertIsEnabled().performClick()
      host.releaseActions()

      assertEquals(listOf<MemosEffect.Write>(MemosEffect.UpdateMemo(memo, "abc", 1)), host.writes)
    }

  @Test
  fun `when a letter is typed right after Create then it is not shown and typing works again after a failure`() =
    createDialogTest { host ->
      confirmAndTypeAtOnce(host, "Create")
      showNextFrame()
      onNode(hasEditableText("abc")).assert(isReadOnly)

      host.releaseActions()
      host.dispatch(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
      onNode(hasSetTextAction()).performTextInput("d")
      onNodeWithText("Create").performClick()

      assertEquals(
        listOf<MemosEffect.Write>(MemosEffect.CreateMemo("abc", 1), MemosEffect.CreateMemo("abcd", 2)),
        host.writes,
      )
    }

  @Test
  fun `when a letter is typed right after Save then it is not shown and typing works again after a failure`() =
    editDialogTest { host ->
      onNode(hasSetTextAction()).performTextClearance()
      confirmAndTypeAtOnce(host, "Save")
      showNextFrame()
      onNode(hasEditableText("abc")).assert(isReadOnly)

      host.releaseActions()
      host.dispatch(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
      onNode(hasSetTextAction()).performTextInput("d")
      onNodeWithText("Save").performClick()

      assertEquals(
        listOf<MemosEffect.Write>(
          MemosEffect.UpdateMemo(memo, "abc", 1),
          MemosEffect.UpdateMemo(memo, "abcd", 2),
        ),
        host.writes,
      )
    }

  @Test
  fun `when Create fails before the next frame then the letter typed meanwhile is not shown and typing works again`() =
    createDialogTest { host ->
      confirmAndTypeAtOnce(host, "Create")
      host.releaseActions()
      host.dispatch(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
      showNextFrame()
      onNode(hasSetTextAction()).assert(hasEditableText("abc")).performTextInput("d")

      assertEquals("abcd", host.state.createDialogContent)
      onNode(hasSetTextAction()).assert(hasEditableText("abcd"))
    }

  @Test
  fun `when Save fails before the next frame then the letter typed meanwhile is not shown and typing works again`() =
    editDialogTest { host ->
      onNode(hasSetTextAction()).performTextClearance()
      confirmAndTypeAtOnce(host, "Save")
      host.releaseActions()
      host.dispatch(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
      showNextFrame()
      onNode(hasSetTextAction()).assert(hasEditableText("abc")).performTextInput("d")

      assertEquals("abcd", host.state.editDialogContent)
      onNode(hasSetTextAction()).assert(hasEditableText("abcd"))
    }

  @Test
  fun `when a letter is typed right after Create and the write succeeds then the letter was never shown`() =
    createDialogTest { host ->
      confirmAndTypeAtOnce(host, "Create")
      showNextFrame()
      onNodeWithText("abcd").assertDoesNotExist()
      onNodeWithText("abc").assertIsDisplayed()

      host.releaseActions()
      host.dispatch(MemosAction.Crud.MemoCreated(Memo(name = "memos/2", content = "abc"), 1))
      onNodeWithText("Create").assertDoesNotExist()
      assertEquals(listOf<MemosEffect.Write>(MemosEffect.CreateMemo("abc", 1)), host.writes)
    }

  @Test
  fun `when a letter is typed right after Save and the write succeeds then the letter was never shown`() =
    editDialogTest { host ->
      onNode(hasSetTextAction()).performTextClearance()
      confirmAndTypeAtOnce(host, "Save")
      showNextFrame()
      onNodeWithText("abcd").assertDoesNotExist()
      onNodeWithText("abc").assertIsDisplayed()

      host.releaseActions()
      host.dispatch(MemosAction.Crud.MemoUpdated(memo.copy(content = "abc"), "memos/1", 1))
      onNodeWithText("Save").assertDoesNotExist()
      assertEquals(listOf<MemosEffect.Write>(MemosEffect.UpdateMemo(memo, "abc", 1)), host.writes)
    }

  @Test
  fun `when the create dialog is cancelled and opened within one frame then it is empty`() =
    createDialogTest { host ->
      onNode(hasSetTextAction()).performTextInput("Buy milk")
      waitForIdle()
      mainClock.autoAdvance = false
      onNodeWithText("Cancel").performClick()
      host.dispatch(MemosAction.CreateDialog.ShowCreateDialog)
      showNextFrame()

      onNode(hasSetTextAction()).assert(hasEditableText(""))
      onNodeWithText("Create").assertIsNotEnabled()
    }

  @Test
  fun `when a memo is created and a new one is opened within one frame then it is empty and accepts text`() =
    createDialogTest { host ->
      onNode(hasSetTextAction()).performTextInput("Buy milk")
      waitForIdle()
      mainClock.autoAdvance = false
      onNodeWithText("Create").performClick()
      host.dispatch(MemosAction.Crud.MemoCreated(Memo(name = "memos/2", content = "Buy milk"), 1))
      host.dispatch(MemosAction.CreateDialog.ShowCreateDialog)
      showNextFrame()

      onNode(hasSetTextAction()).assert(hasEditableText("")).performTextInput("Call mom")
      assertEquals("Call mom", host.state.createDialogContent)
    }

  @Test
  fun `when the edit dialog is cancelled and opened within one frame then it shows the memo`() =
    editDialogTest { host ->
      onNode(hasSetTextAction()).performTextReplacement("Buy oat milk")
      waitForIdle()
      mainClock.autoAdvance = false
      onNodeWithText("Cancel").performClick()
      host.dispatch(MemosAction.EditDialog.ShowEditDialog(memo))
      showNextFrame()

      onNode(hasSetTextAction()).assert(hasEditableText("Buy milk"))
    }

  @Test
  fun `when another memo is opened for editing within one frame then it shows and saves its own text`() =
    editDialogTest { host ->
      onNode(hasSetTextAction()).performTextReplacement("Buy oat milk")
      waitForIdle()
      mainClock.autoAdvance = false
      onNodeWithText("Cancel").performClick()
      host.dispatch(MemosAction.EditDialog.ShowEditDialog(Memo(name = "memos/2", content = "Call mom")))
      showNextFrame()

      onNode(hasSetTextAction()).assert(hasEditableText("Call mom"))
      onNode(hasSetTextAction()).performTextReplacement("Call dad")
      onNodeWithText("Save").performClick()
      assertEquals(
        listOf<MemosEffect.Write>(MemosEffect.UpdateMemo(Memo(name = "memos/2", content = "Call mom"), "Call dad", 1)),
        host.writes,
      )
    }

  @Test
  fun `when typing is undone and Create is pressed at once then the text on the screen is created`() =
    createDialogTest { host ->
      typeInTwoSteps("a", "ab")
      val press = onNodeWithText("Create").preparedClick()
      inOneFrame {
        pressUndo()
        press()
      }

      assertEquals(listOf<MemosEffect.Write>(MemosEffect.CreateMemo("a", 1)), host.writes)
    }

  @Test
  fun `when typing is undone and Save is pressed at once then the text on the screen is saved`() =
    editDialogTest { host ->
      typeInTwoSteps("a", "ab")
      val press = onNodeWithText("Save").preparedClick()
      inOneFrame {
        pressUndo()
        press()
      }

      assertEquals(listOf<MemosEffect.Write>(MemosEffect.UpdateMemo(memo, "a", 1)), host.writes)
    }

  @Test
  fun `when typing is undone and the create dialog is tapped outside at once then the text on the screen is the draft`() =
    createDialogTest { host ->
      typeInTwoSteps("a", "ab")
      inOneFrame {
        pressUndo()
        tapOutsideAtOnce()
      }

      onNodeWithText("Create").assertDoesNotExist()
      assertEquals("a", host.state.createDialogContent)
    }

  @Test
  fun `when a letter is typed and undone before the next notification then both dialogs send the text on the screen`() {
    createDialogTest { host ->
      typeAndUndoAtOnce()
      assertEquals("a", host.state.createDialogContent)
    }
    editDialogTest { host ->
      typeAndUndoAtOnce()
      assertEquals("a", host.state.editDialogContent)
    }
  }

  @Test
  fun `when undo is pressed in a memo opened within one frame after another then its own text stays and is saved`() =
    editDialogTest { host ->
      typeInTwoSteps("Buy bread", "Buy oat milk")
      mainClock.autoAdvance = false
      onNodeWithText("Cancel").performClick()
      host.dispatch(MemosAction.EditDialog.ShowEditDialog(Memo(name = "memos/2", content = "Call mom")))
      showNextFrame()
      onNode(hasSetTextAction()).requestFocus()
      inOneFrame { pressUndo() }

      onNode(hasSetTextAction()).assert(hasEditableText("Call mom"))
      onNode(hasSetTextAction()).performTextReplacement("Call dad")
      onNodeWithText("Save").performClick()
      assertEquals(
        listOf<MemosEffect.Write>(MemosEffect.UpdateMemo(Memo(name = "memos/2", content = "Call mom"), "Call dad", 1)),
        host.writes,
      )
    }

  @Test
  fun `when undo is pressed in a new memo opened within one frame after a cancelled one then it stays empty`() =
    createDialogTest { host ->
      typeInTwoSteps("Buy bread", "Buy oat milk")
      mainClock.autoAdvance = false
      onNodeWithText("Cancel").performClick()
      host.dispatch(MemosAction.CreateDialog.ShowCreateDialog)
      showNextFrame()
      onNode(hasSetTextAction()).requestFocus()
      inOneFrame { pressUndo() }

      onNode(hasSetTextAction()).assert(hasEditableText(""))
      assertEquals("", host.state.createDialogContent)
    }

  @Test
  fun `when typing is undone right after Create then the undo is refused and typing works again after a failure`() =
    createDialogTest { host ->
      typeInTwoSteps("a", "ab")
      val press = onNodeWithText("Create").preparedClick()
      inOneFrame {
        press()
        pressUndo()
      }
      onNode(isReadOnly).assert(hasEditableText("ab"))

      host.dispatch(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
      onNodeWithText("Create").performClick()
      assertEquals(listOf<MemosEffect.Write>(MemosEffect.CreateMemo("ab", 1), MemosEffect.CreateMemo("ab", 2)), host.writes)

      host.dispatch(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 2))
      onNode(hasSetTextAction()).performTextInput("c")
      assertEquals("abc", host.state.createDialogContent)
    }

  @Test
  fun `when typing is redone right after Create then the field keeps the created text`() =
    createDialogTest { host ->
      confirmAndRedoAtOnce("Create")
      onNode(isReadOnly).assert(hasEditableText("a"))

      host.dispatch(MemosAction.Crud.MemoCreated(Memo(name = "memos/2", content = "a"), 1))
      onNodeWithText("Create").assertDoesNotExist()
      assertEquals(listOf<MemosEffect.Write>(MemosEffect.CreateMemo("a", 1)), host.writes)
    }

  @Test
  fun `when typing is redone right after Save then the field keeps the saved text`() =
    editDialogTest { host ->
      confirmAndRedoAtOnce("Save")
      onNode(isReadOnly).assert(hasEditableText("a"))

      host.dispatch(MemosAction.Crud.MemoUpdated(memo.copy(content = "a"), "memos/1", 1))
      onNodeWithText("Save").assertDoesNotExist()
      assertEquals(listOf<MemosEffect.Write>(MemosEffect.UpdateMemo(memo, "a", 1)), host.writes)
    }

  @Test
  fun `when typing is redone right after Create and the dialog is tapped outside at once then it stays open with the created text`() =
    createDialogTest { host ->
      confirmAndRedoAtOnce("Create") { tapOutsideAtOnce() }
      onNode(isReadOnly).assert(hasEditableText("a"))
      assertEquals("a", host.state.createDialogContent)

      host.dispatch(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
      tapOutsideDialog()
      onNodeWithText("Create").assertDoesNotExist()
      assertEquals("a", host.state.createDialogContent)
      assertEquals(listOf<MemosEffect.Write>(MemosEffect.CreateMemo("a", 1)), host.writes)
    }

  @Test
  fun `when typing is undone right after Create and the write fails at once then the second Create sends the whole text`() =
    createDialogTest { host ->
      confirmUndoAndFailAtOnce(host, "Create")
      onNode(hasSetTextAction()).assert(hasEditableText("ab"))
      assertEquals("ab", host.state.createDialogContent)

      onNodeWithText("Create").performClick()
      assertEquals(listOf<MemosEffect.Write>(MemosEffect.CreateMemo("ab", 1), MemosEffect.CreateMemo("ab", 2)), host.writes)
    }

  @Test
  fun `when typing is undone right after Save and the write fails at once then the second Save sends the whole text`() =
    editDialogTest { host ->
      confirmUndoAndFailAtOnce(host, "Save")
      onNode(hasSetTextAction()).assert(hasEditableText("ab"))
      assertEquals("ab", host.state.editDialogContent)

      onNodeWithText("Save").performClick()
      assertEquals(
        listOf<MemosEffect.Write>(
          MemosEffect.UpdateMemo(memo, "ab", 1),
          MemosEffect.UpdateMemo(memo, "ab", 2),
        ),
        host.writes,
      )
    }

  @Test
  fun `when typing is redone right after Create and the write fails then undo does not bring the refused text back`() =
    createDialogTest { host ->
      confirmAndRedoAtOnce("Create")
      host.dispatch(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
      onNode(hasSetTextAction()).assert(hasEditableText("a"))
      inOneFrame { pressUndo() }

      onNode(hasSetTextAction()).assert(hasEditableText("a"))
      assertEquals("a", host.state.createDialogContent)
    }

  @Test
  fun `when typing is redone right after Save and the write fails then undo does not bring the refused text back`() =
    editDialogTest { host ->
      confirmAndRedoAtOnce("Save")
      host.dispatch(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
      onNode(hasSetTextAction()).assert(hasEditableText("a"))
      inOneFrame { pressUndo() }

      onNode(hasSetTextAction()).assert(hasEditableText("a"))
      assertEquals("a", host.state.editDialogContent)
    }

  @Test
  fun `when a letter is typed after a failed Create then undo takes back only that letter`() =
    createDialogTest { host ->
      onNode(hasSetTextAction()).performTextInput("ab")
      onNodeWithText("Create").performClick()
      host.dispatch(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
      onNode(hasSetTextAction()).performTextInput("c")
      waitForIdle()
      inOneFrame { pressUndo() }

      onNode(hasSetTextAction()).assert(hasEditableText("ab"))
      assertEquals("ab", host.state.createDialogContent)
    }

  @Test
  fun `when the create dialog is saving then its text can still be selected`() =
    createDialogTest {
      onNode(hasSetTextAction()).performTextInput("Buy milk")
      onNodeWithText("Create").performClick()
      onNodeWithText("Buy milk").performTextInputSelection(TextRange(0, 3))

      onNodeWithText("Buy milk").assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(0, 3)))
    }

  @Test
  fun `when the last letter is deleted and typed again before the next frame then it is shown and created`() =
    createDialogTest { host ->
      deleteLastLetterAndTypeItAgain()

      onNode(hasSetTextAction()).assert(hasEditableText("a"))
      onNodeWithText("Create").performClick()
      assertEquals(listOf<MemosEffect.Write>(MemosEffect.CreateMemo("a", 1)), host.writes)
    }

  @Test
  fun `when the last letter is deleted and typed again before the next frame then it is shown and saved`() =
    editDialogTest { host ->
      onNode(hasSetTextAction()).performTextClearance()
      deleteLastLetterAndTypeItAgain()

      onNode(hasSetTextAction()).assert(hasEditableText("a"))
      onNodeWithText("Save").performClick()
      assertEquals(listOf<MemosEffect.Write>(MemosEffect.UpdateMemo(memo, "a", 1)), host.writes)
    }

  @Test
  fun `when the last letter is deleted and Create is pressed at once then nothing is written and typing still works`() =
    createDialogTest { host ->
      deleteLastLetterAndPress("Create")
      assertEquals(emptyList(), host.writes)

      onNode(hasSetTextAction()).performTextInput("b")
      onNodeWithText("Create").performClick()
      assertEquals(listOf<MemosEffect.Write>(MemosEffect.CreateMemo("b", 1)), host.writes)
    }

  @Test
  fun `when the last letter is deleted and Save is pressed at once then nothing is written and typing still works`() =
    editDialogTest { host ->
      onNode(hasSetTextAction()).performTextClearance()
      deleteLastLetterAndPress("Save")
      assertEquals(emptyList(), host.writes)

      onNode(hasSetTextAction()).performTextInput("b")
      onNodeWithText("Save").performClick()
      assertEquals(listOf<MemosEffect.Write>(MemosEffect.UpdateMemo(memo, "b", 1)), host.writes)
    }

  @Test
  fun `when a dialog is saving then a tap outside leaves it open`() {
    createDialogTest {
      onNode(hasSetTextAction()).performTextInput("Buy milk")
      onNodeWithText("Create").performClick()
      tapOutsideDialog()
      onNodeWithText("Buy milk").assertIsDisplayed()
    }
    editDialogTest {
      onNode(hasSetTextAction()).performTextReplacement("Buy oat milk")
      onNodeWithText("Save").performClick()
      tapOutsideDialog()
      onNodeWithText("Buy oat milk").assertIsDisplayed()
    }
  }

  private fun createDialogTest(block: DesktopComposeUiTest.(MemoDialogHost) -> Unit) =
    withEnglishLocale {
      runWideUiTest {
        val host = MemoDialogHost(MemosState())
        host.dispatch(MemosAction.CreateDialog.ShowCreateDialog)
        setThemedContent { MemoCreateDialog(host.state, host::dispatch) }
        block(host)
      }
    }

  private fun editDialogTest(block: DesktopComposeUiTest.(MemoDialogHost) -> Unit) =
    withEnglishLocale {
      runWideUiTest {
        val host = MemoDialogHost(MemosState(memos = listOf(memo)))
        host.dispatch(MemosAction.EditDialog.ShowEditDialog(memo))
        setThemedContent { MemoEditDialog(host.state, host::dispatch) }
        block(host)
      }
    }

  /** Leaves the clock stopped and the actions held, so neither a frame nor the state has seen the confirmation. */
  private fun ComposeUiTest.confirmAndTypeAtOnce(
    host: MemoDialogHost,
    confirmLabel: String,
  ) {
    onNode(hasSetTextAction()).performTextInput("abc")
    waitForIdle()
    host.holdActions()
    mainClock.autoAdvance = false
    onNodeWithText(confirmLabel).performClick()
    onNode(hasSetTextAction()).performTextInput("d")
  }

  /** Two undo steps, which letters typed in a row are not. */
  private fun ComposeUiTest.typeInTwoSteps(
    first: String,
    second: String,
  ) {
    onNode(hasSetTextAction()).performTextReplacement(first)
    waitForIdle()
    onNode(hasSetTextAction()).performTextReplacement(second)
    waitForIdle()
  }

  private fun DesktopComposeUiTest.typeAndUndoAtOnce() {
    onNode(hasSetTextAction()).performTextReplacement("a")
    waitForIdle()
    val replaceText = onNode(hasSetTextAction()).preparedTextAction(SemanticsActions.SetText)
    inOneFrame {
      replaceText("ab")
      pressUndo()
    }
  }

  private fun DesktopComposeUiTest.deleteLastLetterAndTypeItAgain() {
    onNode(hasSetTextAction()).performTextInput("a")
    waitForIdle()
    val insertText = onNode(hasSetTextAction()).preparedTextAction(SemanticsActions.InsertTextAtCursor)
    inOneFrame {
      pressKeyAtOnce(Key.Backspace)
      insertText("a")
    }
  }

  private fun DesktopComposeUiTest.deleteLastLetterAndPress(label: String) {
    onNode(hasSetTextAction()).performTextInput("a")
    waitForIdle()
    val press = onNodeWithText(label).preparedClick()
    inOneFrame {
      pressKeyAtOnce(Key.Backspace)
      press()
    }
  }

  private fun DesktopComposeUiTest.confirmUndoAndFailAtOnce(
    host: MemoDialogHost,
    confirmLabel: String,
  ) {
    typeInTwoSteps("a", "ab")
    val press = onNodeWithText(confirmLabel).preparedClick()
    inOneFrame {
      press()
      pressUndo()
      host.dispatch(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
    }
  }

  /** Leaves "a" on the screen after an undo and "ab" to redo, then confirms, redoes and runs [andThen] in one call. */
  private fun DesktopComposeUiTest.confirmAndRedoAtOnce(
    confirmLabel: String,
    andThen: () -> Unit = {},
  ) {
    typeInTwoSteps("a", "ab")
    inOneFrame { pressUndo() }
    val press = onNodeWithText(confirmLabel).preparedClick()
    inOneFrame {
      press()
      pressRedo()
      andThen()
    }
  }

  @OptIn(InternalComposeUiApi::class)
  private fun DesktopComposeUiTest.tapOutsideAtOnce() {
    for (type in listOf(PointerEventType.Press, PointerEventType.Release)) scene.sendPointerEvent(type, Offset(8f, 8f))
  }

  private fun ComposeUiTest.inOneFrame(block: () -> Unit) {
    inOneCall(block)
    showNextFrame()
  }

  private fun ComposeUiTest.showNextFrame() {
    mainClock.autoAdvance = true
    waitForIdle()
  }

  private fun ComposeUiTest.typeOneLetterPerFrame(text: String) =
    text.forEach {
      onNode(hasSetTextAction()).performTextInput(it.toString())
      waitForIdle()
    }

  private fun ComposeUiTest.tapOutsideDialog() {
    onNode(isRoot() and hasAnyDescendant(hasText("Cancel"))).performTouchInput { click(Offset(8f, 8f)) }
    waitForIdle()
  }

  private fun hasEditableText(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(text))
}

private class MemoDialogHost(
  initialState: MemosState,
) {
  var state by mutableStateOf(initialState)
    private set
  val writes = mutableListOf<MemosEffect.Write>()
  private val heldActions = mutableListOf<MemosAction>()
  private var holding = false

  fun dispatch(action: MemosAction) {
    if (holding) heldActions += action else reduce(action)
  }

  fun holdActions() {
    holding = true
  }

  fun releaseActions() {
    holding = false
    heldActions.forEach(::reduce)
    heldActions.clear()
  }

  private fun reduce(action: MemosAction) {
    val result = memosReducer(action, state)
    state = result.state
    writes += result.commands.filterIsInstance<MemosEffect.Write>()
  }
}
