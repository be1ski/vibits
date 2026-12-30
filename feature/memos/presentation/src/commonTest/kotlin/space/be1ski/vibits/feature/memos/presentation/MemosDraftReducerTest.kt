package space.be1ski.vibits.feature.memos.presentation

import space.be1ski.vibits.core.elm.test.ReducerTestScope
import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.reducer.memosReducer
import space.be1ski.vibits.feature.memos.presentation.state.EditDraft
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.WriteFailure
import space.be1ski.vibits.feature.memos.presentation.state.restoreDrafts
import space.be1ski.vibits.feature.memos.presentation.state.saveDrafts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Instant

private typealias MemosTestScope = ReducerTestScope<MemosAction, MemosState, MemosEffect, Nothing>

class MemosDraftReducerTest {
  private val milk = Memo(name = "memos/1", content = "Buy milk", updateTime = Instant.fromEpochMilliseconds(1000L))
  private val mom = Memo(name = "memos/2", content = "Call mom", updateTime = Instant.fromEpochMilliseconds(2000L))
  private val bothMemos = MemosState(memos = listOf(milk, mom))

  // region New memo

  @Test
  fun `when the create dialog closes without a decision then reopening shows the text without the old failure`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk", createDialogFailed = true)) {
      send(MemosAction.CreateDialog.CloseCreateDialog)
      assertState(MemosState(createDialogContent = "Buy milk"))
      assertNoEffects()

      send(MemosAction.CreateDialog.ShowCreateDialog)
      assertState(MemosState(showCreateDialog = true, createDialogOpeningId = 1, createDialogContent = "Buy milk"))
      assertNoEffects()
    }

  @Test
  fun `when the create dialog is cancelled then reopening shows an empty text`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.DismissCreateDialog)
      send(MemosAction.CreateDialog.ShowCreateDialog)

      assertState(MemosState(showCreateDialog = true, createDialogOpeningId = 1))
    }

  @Test
  fun `when a reopened draft is created then the next new memo is empty`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.CloseCreateDialog)
      send(MemosAction.CreateDialog.ShowCreateDialog)
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      assertCommands(MemosEffect.CreateMemo("Buy milk", 1))
      send(MemosAction.Crud.MemoCreated(milk, 1))
      send(MemosAction.CreateDialog.ShowCreateDialog)

      assertState { showCreateDialog && createDialogContent == "" }
    }

  @Test
  fun `when the create dialog is open then opening it again changes nothing`() {
    val open = MemosState(showCreateDialog = true, createDialogContent = "Buy milk", createDialogFailed = true)
    memosReducer.test(open) {
      send(MemosAction.CreateDialog.ShowCreateDialog)

      assertState(open)
      assertNoEffects()
    }
  }

  @Test
  fun `when the create dialog is saving then closing without a decision does nothing and Cancel closes it`() {
    val saving = MemosState(showCreateDialog = true, createDialogContent = "Buy milk", createDialogAttemptId = 1)
    memosReducer.test(saving) {
      send(MemosAction.CreateDialog.CloseCreateDialog)
      assertState(saving)
      assertNoEffects()

      send(MemosAction.CreateDialog.DismissCreateDialog)
      assertState(MemosState())
    }
  }

  @Test
  fun `when text arrives after Cancel then the discarded new memo does not come back`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.DismissCreateDialog)
      send(MemosAction.CreateDialog.UpdateCreateContent("Buy milk"))

      assertState(MemosState())
    }

  @Test
  fun `when Create arrives after the dialog closed then the draft is not saved`() =
    memosReducer.test(MemosState(createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)

      assertState(MemosState(createDialogContent = "Buy milk"))
      assertNoEffects()
    }

  // endregion

  // region Edit

  @Test
  fun `when the edit dialog closes without a decision then reopening the memo shows the text without the old failure`() {
    val failed = bothMemos.copy(showEditDialog = true, editDialogMemo = milk, editDialogContent = "Oat milk", editDialogFailed = true)
    memosReducer.test(failed) {
      send(MemosAction.EditDialog.CloseEditDialog)
      assertState(bothMemos.copy(editDrafts = mapOf("memos/1" to EditDraft(milk, "Oat milk"))))
      assertNoEffects()

      send(MemosAction.EditDialog.ShowEditDialog(milk))
      assertState { showEditDialog && editDialogContent == "Oat milk" && editDialogMemo == milk && !editDialogFailed }
      assertNoEffects()
    }
  }

  @Test
  fun `when another memo is edited then the first memo keeps its draft`() =
    memosReducer.test(bothMemos) {
      leaveDraft(milk, "Oat milk")
      send(MemosAction.EditDialog.ShowEditDialog(mom))
      assertState { editDialogMemo == mom && editDialogContent == "Call mom" }
      send(MemosAction.EditDialog.UpdateEditContent("Call dad"))
      send(MemosAction.EditDialog.CloseEditDialog)

      send(MemosAction.EditDialog.ShowEditDialog(milk))
      assertState { editDialogMemo == milk && editDialogContent == "Oat milk" }
      send(MemosAction.EditDialog.CloseEditDialog)

      send(MemosAction.EditDialog.ShowEditDialog(mom))
      assertState { editDialogMemo == mom && editDialogContent == "Call dad" }
    }

  @Test
  fun `when the memo changed since the draft then reopening restores the memo the edit started from`() =
    memosReducer.test(bothMemos) {
      leaveDraft(milk, "Oat milk")
      send(MemosAction.EditDialog.ShowEditDialog(milk.copy(content = "Buy bread", updateTime = Instant.fromEpochMilliseconds(3000L))))

      assertState { editDialogMemo == milk && editDialogContent == "Oat milk" }
    }

  @Test
  fun `when the memo changed since the draft then saving the reopened draft sends the text the edit started from`() =
    memosReducer.test(bothMemos) {
      leaveDraft(milk, "Oat milk")
      send(MemosAction.EditDialog.ShowEditDialog(milk.copy(content = "Buy bread", updateTime = Instant.fromEpochMilliseconds(3000L))))
      send(MemosAction.EditDialog.ConfirmEditDialog)

      assertCommands(MemosEffect.UpdateMemo(milk, "Oat milk", 1))
    }

  @Test
  fun `when the memo changed while the app was dead then saving the restored edit sends the text the edit started from`() {
    val newer = milk.copy(content = "Buy bread", updateTime = Instant.fromEpochMilliseconds(3000L))
    val openEdit = bothMemos.copy(showEditDialog = true, editDialogMemo = milk, editDialogContent = "Oat milk")
    val closedEdit = bothMemos.copy(editDrafts = mapOf("memos/1" to EditDraft(milk, "Oat milk")))
    listOf(openEdit, closedEdit).forEach { killed ->
      memosReducer.test(MemosState().restoreDrafts(assertNotNull(killed.saveDrafts(user = null)), user = null)) {
        send(MemosAction.Loading.MemosLoaded(listOf(newer, mom)))
        send(MemosAction.EditDialog.ShowEditDialog(newer))
        send(MemosAction.EditDialog.ConfirmEditDialog)

        assertCommands(MemosEffect.UpdateMemo(milk, "Oat milk", 1))
      }
    }
  }

  @Test
  fun `when a reopened draft is changed back to the memo and saved then nothing is written and no draft is left`() =
    memosReducer.test(bothMemos) {
      leaveDraft(milk, "Oat milk")
      send(MemosAction.EditDialog.ShowEditDialog(milk))
      send(MemosAction.EditDialog.UpdateEditContent("Buy milk"))
      send(MemosAction.EditDialog.ConfirmEditDialog)

      assertState(bothMemos.copy(editDialogOpeningId = 2))
      assertNoEffects()
    }

  @Test
  fun `when the edit dialog closes with an unchanged text then no draft is left`() =
    memosReducer.test(bothMemos) {
      leaveDraft(milk, "Buy milk")

      assertState(bothMemos.copy(editDialogOpeningId = 1))
    }

  @Test
  fun `when a reopened draft is changed back to the memo then no draft is left`() =
    memosReducer.test(bothMemos) {
      leaveDraft(milk, "Oat milk")
      leaveDraft(milk, "Buy milk")

      assertState(bothMemos.copy(editDialogOpeningId = 2))
    }

  @Test
  fun `when a reopened draft is cancelled then the memo opens with its own text`() =
    memosReducer.test(bothMemos) {
      leaveDraft(milk, "Oat milk")
      send(MemosAction.EditDialog.ShowEditDialog(milk))
      send(MemosAction.EditDialog.DismissEditDialog)
      assertState(bothMemos.copy(editDialogOpeningId = 2))

      send(MemosAction.EditDialog.ShowEditDialog(milk))
      assertState { editDialogContent == "Buy milk" }
    }

  @Test
  fun `when a reopened draft is saved then the memo opens with the saved text`() =
    memosReducer.test(bothMemos) {
      leaveDraft(milk, "Oat milk")
      send(MemosAction.EditDialog.ShowEditDialog(milk))
      send(MemosAction.EditDialog.ConfirmEditDialog)
      assertCommands(MemosEffect.UpdateMemo(milk, "Oat milk", 1))
      val saved = milk.copy(content = "Oat milk")
      send(MemosAction.Crud.MemoUpdated(saved, "memos/1", 1))
      assertState { !showEditDialog && editDrafts.isEmpty() }

      send(MemosAction.EditDialog.ShowEditDialog(saved))
      assertState { editDialogMemo == saved && editDialogContent == "Oat milk" }
    }

  @Test
  fun `when the save of an edit fails then the dialog keeps the text and closing it leaves a draft`() =
    memosReducer.test(bothMemos) {
      send(MemosAction.EditDialog.ShowEditDialog(milk))
      send(MemosAction.EditDialog.UpdateEditContent("Oat milk"))
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
      assertState { showEditDialog && editDialogContent == "Oat milk" && editDialogFailed }

      send(MemosAction.EditDialog.CloseEditDialog)
      assertState { editDrafts == mapOf("memos/1" to EditDraft(milk, "Oat milk")) }
    }

  @Test
  fun `when a memo is deleted then only its draft is dropped`() =
    memosReducer.test(bothMemos) {
      leaveDraft(milk, "Oat milk")
      leaveDraft(mom, "Call dad")
      send(MemosAction.Crud.DeleteMemo(milk))
      send(MemosAction.Crud.MemoDeleted("memos/1", "memos/1"))

      assertState { editDrafts == mapOf("memos/2" to EditDraft(mom, "Call dad")) }
    }

  @Test
  fun `when a delete fails then the draft stays`() =
    memosReducer.test(bothMemos) {
      leaveDraft(milk, "Oat milk")
      send(MemosAction.Crud.DeleteMemo(milk))
      send(MemosAction.Crud.OperationFailed(WriteFailure.DELETE, null))

      assertState { editDrafts == mapOf("memos/1" to EditDraft(milk, "Oat milk")) }
    }

  @Test
  fun `when the memo in the open editor is deleted then the editor closes and leaves no draft`() =
    memosReducer.test(bothMemos) {
      send(MemosAction.EditDialog.ShowEditDialog(milk))
      send(MemosAction.EditDialog.UpdateEditContent("Oat milk"))
      send(MemosAction.Crud.MemoDeleted("memos/1", "memos/1"))
      assertState { memos == listOf(mom) && !showEditDialog && editDialogMemo == null && editDialogContent == "" }

      send(MemosAction.EditDialog.CloseEditDialog)
      assertState { editDrafts.isEmpty() }
    }

  @Test
  fun `when a memo is deleted while another one is edited then the editor stays open with its text`() =
    memosReducer.test(bothMemos) {
      send(MemosAction.EditDialog.ShowEditDialog(mom))
      send(MemosAction.EditDialog.UpdateEditContent("Call dad"))
      send(MemosAction.Crud.MemoDeleted("memos/1", "memos/1"))

      assertState { memos == listOf(mom) && showEditDialog && editDialogMemo == mom && editDialogContent == "Call dad" }
    }

  @Test
  fun `when the delete of the memo in the open editor fails then the editor stays open with its text`() =
    memosReducer.test(bothMemos) {
      send(MemosAction.EditDialog.ShowEditDialog(milk))
      send(MemosAction.EditDialog.UpdateEditContent("Oat milk"))
      send(MemosAction.Crud.OperationFailed(WriteFailure.DELETE, null))

      assertState { showEditDialog && editDialogMemo == milk && editDialogContent == "Oat milk" }
    }

  @Test
  fun `when the edit dialog is open then opening a memo again changes nothing`() {
    val open = bothMemos.copy(showEditDialog = true, editDialogMemo = milk, editDialogContent = "Oat milk")
    memosReducer.test(open) {
      send(MemosAction.EditDialog.ShowEditDialog(milk))
      send(MemosAction.EditDialog.ShowEditDialog(mom))

      assertState(open)
      assertNoEffects()
    }
  }

  @Test
  fun `when the edit dialog is saving then closing without a decision does nothing and Cancel closes it`() {
    val saving = bothMemos.copy(showEditDialog = true, editDialogMemo = milk, editDialogContent = "Oat milk", editDialogAttemptId = 1)
    memosReducer.test(saving) {
      send(MemosAction.EditDialog.CloseEditDialog)
      assertState(saving)
      assertNoEffects()

      send(MemosAction.EditDialog.DismissEditDialog)
      assertState(bothMemos)
    }
  }

  @Test
  fun `when text arrives after Cancel then the discarded edit does not come back`() =
    memosReducer.test(bothMemos) {
      send(MemosAction.EditDialog.ShowEditDialog(milk))
      send(MemosAction.EditDialog.DismissEditDialog)
      send(MemosAction.EditDialog.UpdateEditContent("Oat milk"))
      send(MemosAction.EditDialog.CloseEditDialog)

      assertState(bothMemos.copy(editDialogOpeningId = 1))
    }

  // endregion

  // region Mode change

  @Test
  fun `when the mode changes then the edit drafts are dropped and the new memo draft stays`() =
    memosReducer.test(bothMemos.copy(createDialogContent = "Buy bread")) {
      leaveDraft(milk, "Oat milk")
      send(MemosAction.Loading.ResetForModeChange(AppMode.OFFLINE))

      assertState { editDrafts.isEmpty() && createDialogContent == "Buy bread" }
    }

  @Test
  fun `when the mode changes while a memo is edited then the edit closes and leaves no draft`() =
    memosReducer.test(bothMemos) {
      send(MemosAction.EditDialog.ShowEditDialog(milk))
      send(MemosAction.EditDialog.UpdateEditContent("Oat milk"))
      send(MemosAction.Loading.ResetForModeChange(AppMode.OFFLINE))
      assertState { !showEditDialog && editDialogMemo == null }

      send(MemosAction.EditDialog.CloseEditDialog)
      assertEquals(emptyMap(), state.editDrafts)
    }

  // endregion

  private fun MemosTestScope.leaveDraft(
    memo: Memo,
    text: String,
  ) {
    send(MemosAction.EditDialog.ShowEditDialog(memo))
    send(MemosAction.EditDialog.UpdateEditContent(text))
    send(MemosAction.EditDialog.CloseEditDialog)
  }
}
