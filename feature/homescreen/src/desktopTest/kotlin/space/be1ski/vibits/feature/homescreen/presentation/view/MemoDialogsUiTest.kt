package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.reducer.memosReducer
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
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
        host.dispatch(MemosAction.Crud.OperationFailed("disk I/O error", 1))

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
        host.dispatch(MemosAction.Crud.OperationFailed("disk I/O error", 1))

        onNodeWithText("Buy oat milk").assertIsDisplayed()
        onNodeWithText(SAVE_FAILED).assertIsDisplayed()
        onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(
          listOf<MemosEffect.Write>(
            MemosEffect.UpdateMemo("memos/1", "Buy oat milk", 1),
            MemosEffect.UpdateMemo("memos/1", "Buy oat milk", 2),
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

        host.dispatch(MemosAction.Crud.OperationFailed("disk I/O error", 1))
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

        host.dispatch(MemosAction.Crud.OperationFailed("disk I/O error", 1))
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
}

private class MemoDialogHost(
  initialState: MemosState,
) {
  var state by mutableStateOf(initialState)
    private set
  val writes = mutableListOf<MemosEffect.Write>()

  fun dispatch(action: MemosAction) {
    val result = memosReducer(action, state)
    state = result.state
    writes += result.commands.filterIsInstance<MemosEffect.Write>()
  }
}
