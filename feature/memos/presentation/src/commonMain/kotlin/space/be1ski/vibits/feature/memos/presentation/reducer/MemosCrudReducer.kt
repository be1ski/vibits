package space.be1ski.vibits.feature.memos.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.state.MemosState

internal val crudReducer: Reducer<MemosAction.Crud, MemosState, MemosEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is MemosAction.Crud.DeleteMemo -> {
        state { state.copy(writeFailure = null) }
        command(MemosEffect.DeleteMemo(action.memo))
      }

      is MemosAction.Crud.MemoCreated -> {
        // A sync that ended after the local write may already have brought the memo.
        val updatedMemos = sortedMemos(state.memos.filterNot { it.name == action.memo.name } + action.memo)
        state {
          val created = state.copy(memos = updatedMemos, memosRevision = state.memosRevision + 1)
          if (state.createDialogAttemptId.isSameAttempt(action.attemptId)) {
            created.copy(showCreateDialog = false, createDialogContent = "", createDialogAttemptId = null)
          } else {
            created
          }
        }
        // Trigger sync to push local changes to server in online mode
        if (!state.isOfflineMode) {
          command(MemosEffect.PerformSync)
        }
      }

      is MemosAction.Crud.MemoUpdated -> {
        // A load may have removed its card, or already brought the memo with its new name.
        val otherMemos = state.memos.filterNot { it.name == action.shownName || it.name == action.memo.name }
        val updatedMemos = sortedMemos(otherMemos + action.memo)
        state {
          val updated = state.copy(memos = updatedMemos, memosRevision = state.memosRevision + 1)
          if (state.editDialogAttemptId.isSameAttempt(action.attemptId)) {
            updated.copy(showEditDialog = false, editDialogContent = "", editDialogMemo = null, editDialogAttemptId = null)
          } else {
            updated
          }
        }
        // Trigger sync to push local changes to server in online mode
        if (!state.isOfflineMode) {
          command(MemosEffect.PerformSync)
        }
      }

      is MemosAction.Crud.MemoDeleted -> {
        val names = setOf(action.name, action.shownName)
        val updatedMemos = sortedMemos(state.memos.filterNot { it.name in names })
        state {
          val deleted =
            state.copy(
              memos = updatedMemos,
              memosRevision = state.memosRevision + 1,
              editDrafts = state.editDrafts - names,
            )
          if (state.editDialogMemo?.name in names) deleted.withEditDialogClosed() else deleted
        }
        // Trigger sync to push local changes to server in online mode
        if (!state.isOfflineMode) {
          command(MemosEffect.PerformSync)
        }
      }

      is MemosAction.Crud.OperationFailed -> {
        state {
          when {
            state.createDialogAttemptId.isSameAttempt(action.attemptId) ->
              state.copy(createDialogAttemptId = null, createDialogFailed = true)
            state.editDialogAttemptId.isSameAttempt(action.attemptId) ->
              state.copy(editDialogAttemptId = null, editDialogFailed = true)
            else -> state.copy(writeFailure = action.failure)
          }
        }
      }
    }
  }

private fun Int?.isSameAttempt(attemptId: Int?): Boolean = this != null && this == attemptId
