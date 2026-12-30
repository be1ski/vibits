package space.be1ski.vibits.feature.memos.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.state.MemosState

internal val crudReducer: Reducer<MemosAction.Crud, MemosState, MemosEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is MemosAction.Crud.CreateMemo -> {
        state { state.copy(isLoading = true) }
        command(MemosEffect.CreateMemo(action.content, null))
      }

      is MemosAction.Crud.UpdateMemo -> {
        state { state.copy(isLoading = true) }
        command(MemosEffect.UpdateMemo(action.name, action.content, null))
      }

      is MemosAction.Crud.DeleteMemo -> {
        state { state.copy(isLoading = true) }
        command(MemosEffect.DeleteMemo(action.name))
      }

      is MemosAction.Crud.MemoCreated -> {
        // A sync that ended after the local write may already have brought the memo.
        val updatedMemos = sortedMemos(state.memos.filterNot { it.name == action.memo.name } + action.memo)
        state {
          val created = state.copy(memos = updatedMemos, memosRevision = state.memosRevision + 1, isLoading = false)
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
        // A draft restored after the process died can belong to a memo that is gone. Online its write is in the queue, so
        // the feed shows it. The other modes can report a write that did not happen, and only their store knows better
        val isMissing = state.memos.none { it.name == action.memo.name }
        val updatedMemos =
          sortedMemos(
            if (isMissing && !state.isOfflineMode) {
              state.memos + action.memo
            } else {
              state.memos.map { memo -> if (memo.name == action.memo.name) action.memo else memo }
            },
          )
        state {
          val updated = state.copy(memos = updatedMemos, memosRevision = state.memosRevision + 1, isLoading = false)
          if (state.editDialogAttemptId.isSameAttempt(action.attemptId)) {
            updated.copy(showEditDialog = false, editDialogContent = "", editDialogMemo = null, editDialogAttemptId = null)
          } else {
            updated
          }
        }
        if (!state.isOfflineMode) {
          // Trigger sync to push local changes to server in online mode
          command(MemosEffect.PerformSync)
        } else if (isMissing) {
          command(MemosEffect.RefreshMemos)
        }
      }

      is MemosAction.Crud.MemoDeleted -> {
        val updatedMemos = sortedMemos(state.memos.filterNot { it.name == action.name })
        state {
          val deleted =
            state.copy(
              memos = updatedMemos,
              memosRevision = state.memosRevision + 1,
              isLoading = false,
              editDrafts = state.editDrafts - action.name,
            )
          if (state.editDialogMemo?.name == action.name) deleted.withEditDialogClosed() else deleted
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
              state.copy(isLoading = false, createDialogAttemptId = null, createDialogFailed = true)
            state.editDialogAttemptId.isSameAttempt(action.attemptId) ->
              state.copy(isLoading = false, editDialogAttemptId = null, editDialogFailed = true)
            else -> state.copy(isLoading = false, errorMessage = action.error)
          }
        }
      }
    }
  }

private fun Int?.isSameAttempt(attemptId: Int?): Boolean = this != null && this == attemptId
