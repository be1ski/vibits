package space.be1ski.vibits.feature.feed.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffect
import space.be1ski.vibits.feature.feed.presentation.state.FeedState

internal val createDialogReducer: Reducer<FeedAction.CreateDialog, FeedState, FeedEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is FeedAction.CreateDialog.ShowCreateDialog -> {
        if (!state.showCreateDialog) {
          state { state.copy(showCreateDialog = true, createDialogOpeningId = state.createDialogOpeningId + 1) }
        }
      }

      is FeedAction.CreateDialog.UpdateCreateContent -> {
        if (state.showCreateDialog && !state.createDialogSaving) {
          state { state.copy(createDialogContent = action.content) }
        }
      }

      is FeedAction.CreateDialog.CloseCreateDialog -> {
        if (!state.createDialogSaving) {
          state { state.copy(showCreateDialog = false, createDialogFailed = false) }
        }
      }

      is FeedAction.CreateDialog.DismissCreateDialog -> {
        state { state.copy(showCreateDialog = false, createDialogContent = "", createDialogAttemptId = null, createDialogFailed = false) }
      }

      is FeedAction.CreateDialog.ConfirmCreateDialog -> {
        val text = state.createDialogContent.trim()
        if (state.showCreateDialog && text.isNotBlank() && !state.createDialogSaving) {
          val attemptId = state.lastWriteAttemptId + 1
          state {
            state.copy(lastWriteAttemptId = attemptId, createDialogAttemptId = attemptId, createDialogFailed = false, writeFailure = null)
          }
          command(FeedEffect.CreateThought(text, state.owner, attemptId))
        }
      }
    }
  }
