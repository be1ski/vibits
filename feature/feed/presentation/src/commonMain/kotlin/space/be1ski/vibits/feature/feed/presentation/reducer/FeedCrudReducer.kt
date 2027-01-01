package space.be1ski.vibits.feature.feed.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffect
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.state.withEditDialogClosed

internal val crudReducer: Reducer<FeedAction.Crud, FeedState, FeedEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is FeedAction.Crud.DeleteThought -> {
        if (action.owner == state.owner) {
          state { state.copy(writeFailure = null) }
          command(FeedEffect.DeleteThought(action.thought, state.owner))
        }
      }

      is FeedAction.Crud.ThoughtSaved -> {
        state {
          when (action.attemptId) {
            state.createDialogAttemptId -> {
              state.copy(showCreateDialog = false, createDialogContent = "", createDialogAttemptId = null)
            }
            state.editDialogAttemptId -> state.withEditDialogClosed()
            else -> state
          }
        }
      }

      is FeedAction.Crud.ThoughtDeleted -> {
        if (action.owner == state.owner) {
          state {
            val deleted = state.copy(editDrafts = state.editDrafts - action.thoughtId)
            if (state.editDialog?.key == action.thoughtId) deleted.withEditDialogClosed() else deleted
          }
        }
      }

      is FeedAction.Crud.OperationFailed -> {
        state {
          val onScreen = if (action.owner == state.owner) state.copy(writeFailure = action.failure) else state
          when (action.attemptId) {
            // A dialog that is not saving has no attempt either and must not take the failure of a deletion.
            null -> onScreen
            state.createDialogAttemptId -> state.copy(createDialogAttemptId = null, createDialogFailed = true)
            state.editDialogAttemptId -> state.copy(editDialogAttemptId = null, editDialogFailed = true)
            else -> onScreen
          }
        }
      }
    }
  }
