package space.be1ski.vibits.feature.memos.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.state.MemosState

internal val createDialogReducer: Reducer<MemosAction.CreateDialog, MemosState, MemosEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is MemosAction.CreateDialog.ShowCreateDialog -> {
        if (!state.showCreateDialog) {
          state { state.copy(showCreateDialog = true, createDialogOpeningId = state.createDialogOpeningId + 1) }
        }
      }

      is MemosAction.CreateDialog.UpdateCreateContent -> {
        if (state.showCreateDialog && !state.createDialogSaving) {
          state { state.copy(createDialogContent = action.content) }
        }
      }

      is MemosAction.CreateDialog.CloseCreateDialog -> {
        if (!state.createDialogSaving) {
          state { state.copy(showCreateDialog = false, createDialogFailed = false) }
        }
      }

      is MemosAction.CreateDialog.DismissCreateDialog -> {
        state { state.copy(showCreateDialog = false, createDialogContent = "", createDialogAttemptId = null, createDialogFailed = false) }
      }

      is MemosAction.CreateDialog.ConfirmCreateDialog -> {
        val content = state.createDialogContent.trim()
        if (state.showCreateDialog && content.isNotBlank() && !state.createDialogSaving) {
          val attemptId = state.lastWriteAttemptId + 1
          state {
            state.copy(lastWriteAttemptId = attemptId, createDialogAttemptId = attemptId, createDialogFailed = false, writeFailure = null)
          }
          command(MemosEffect.CreateMemo(content, attemptId))
        }
      }
    }
  }
