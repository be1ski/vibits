package space.be1ski.vibits.feature.feed.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffect
import space.be1ski.vibits.feature.feed.presentation.state.EditDraft
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.state.withEditDialog
import space.be1ski.vibits.feature.feed.presentation.state.withEditDialogClosed

internal val editDialogReducer: Reducer<FeedAction.EditDialog, FeedState, FeedEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is FeedAction.EditDialog.ShowEditDialog -> {
        if (action.owner == state.owner) {
          state { state.withEditDialog(EditDraft(action.thought, action.thought.text, heldCommand = null)) }
        }
      }

      is FeedAction.EditDialog.UpdateEditContent -> {
        val edit = state.editDialog
        if (edit != null && !state.editDialogSaving) {
          state { state.copy(editDialog = edit.copy(text = action.content)) }
        }
      }

      is FeedAction.EditDialog.CloseEditDialog -> {
        val edit = state.editDialog
        if (edit != null && !state.editDialogSaving) {
          val drafts = if (edit.text == edit.thought.text) state.editDrafts else state.editDrafts + (edit.key to edit)
          state { state.withEditDialogClosed().copy(editDrafts = drafts) }
        }
      }

      is FeedAction.EditDialog.DismissEditDialog -> {
        state { state.withEditDialogClosed() }
      }

      is FeedAction.EditDialog.ConfirmEditDialog -> {
        val edit = state.editDialog
        if (edit != null && !state.editDialogSaving) {
          val text = edit.text.trim()
          if (edit.thought.text == edit.text || edit.thought.text == text) {
            state { state.withEditDialogClosed() }
          } else if (text.isNotBlank()) {
            val attemptId = state.lastWriteAttemptId + 1
            state {
              state.copy(lastWriteAttemptId = attemptId, editDialogAttemptId = attemptId, editDialogFailed = false, writeFailure = null)
            }
            command(
              if (edit.heldCommand == null) {
                FeedEffect.UpdateThought(edit.thought, text, state.owner, attemptId)
              } else {
                FeedEffect.UpdateHeldThought(edit.heldCommand, text, state.owner, attemptId)
              },
            )
          }
        }
      }
    }
  }
