package space.be1ski.vibits.feature.memos.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.state.EditDraft
import space.be1ski.vibits.feature.memos.presentation.state.MemosState

internal val editDialogReducer: Reducer<MemosAction.EditDialog, MemosState, MemosEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is MemosAction.EditDialog.ShowEditDialog -> {
        if (!state.showEditDialog) {
          val draft = state.editDrafts[action.memo.name] ?: EditDraft(action.memo, action.memo.content)
          state {
            state.copy(
              showEditDialog = true,
              editDialogOpeningId = state.editDialogOpeningId + 1,
              editDialogContent = draft.content,
              editDialogMemo = draft.memo,
              editDrafts = state.editDrafts - action.memo.name,
            )
          }
        }
      }

      is MemosAction.EditDialog.UpdateEditContent -> {
        if (state.showEditDialog && !state.editDialogSaving) {
          state { state.copy(editDialogContent = action.content) }
        }
      }

      is MemosAction.EditDialog.CloseEditDialog -> {
        val memo = state.editDialogMemo
        if (memo != null && !state.editDialogSaving) {
          val content = state.editDialogContent
          val drafts = if (content == memo.content) state.editDrafts else state.editDrafts + (memo.name to EditDraft(memo, content))
          state { state.withEditDialogClosed().copy(editDrafts = drafts) }
        }
      }

      is MemosAction.EditDialog.DismissEditDialog -> {
        state { state.withEditDialogClosed() }
      }

      is MemosAction.EditDialog.ConfirmEditDialog -> {
        val memo = state.editDialogMemo
        val content = state.editDialogContent.trim()
        if (memo != null && !state.editDialogSaving) {
          if (memo.content == state.editDialogContent || memo.content == content) {
            state { state.withEditDialogClosed() }
          } else if (content.isNotBlank()) {
            val attemptId = state.lastWriteAttemptId + 1
            state {
              state.copy(lastWriteAttemptId = attemptId, editDialogAttemptId = attemptId, editDialogFailed = false, writeFailure = null)
            }
            command(MemosEffect.UpdateMemo(memo, content, attemptId))
          }
        }
      }
    }
  }

internal fun MemosState.withEditDialogClosed(): MemosState =
  copy(showEditDialog = false, editDialogContent = "", editDialogMemo = null, editDialogAttemptId = null, editDialogFailed = false)
