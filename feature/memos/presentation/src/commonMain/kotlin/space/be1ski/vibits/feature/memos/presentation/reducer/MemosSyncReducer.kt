package space.be1ski.vibits.feature.memos.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict

/**
 * Reducer for sync-related actions.
 * Sync is only enabled in online mode - all sync actions are no-ops in offline/demo modes, except the state of the
 * queue: the queue outlives the online mode.
 */
internal val syncReducer: Reducer<MemosAction.Sync, MemosState, MemosEffect, Nothing> =
  reducer { action, state ->
    if (state.isOfflineMode && action !is MemosAction.Sync.SyncStatusUpdated) {
      return@reducer
    }

    when (action) {
      is MemosAction.Sync.StartSync -> {
        command(MemosEffect.PerformSync)
      }

      is MemosAction.Sync.SyncStarted -> {
        state { state.copy(isSyncing = true) }
      }

      is MemosAction.Sync.SyncCompleted -> {
        state {
          state.withMemos(action.memos).withConflicts(action.conflicts, isLoad = false).copy(
            isSyncing = false,
            serverFailure = null,
          )
        }
      }

      is MemosAction.Sync.SyncFailed -> {
        state {
          state
            .withMemos(action.memos)
            .withConflicts(action.conflicts, isLoad = false)
            .copy(isSyncing = false, serverFailure = action.failure)
        }
      }

      is MemosAction.Sync.SyncStatusUpdated -> {
        state { state.copy(syncStatus = action.status) }
      }

      is MemosAction.Sync.ResolveConflicts -> {
        val answeredNames = action.conflicts.memoNames()
        state {
          state.copy(
            isSyncing = true,
            syncConflicts = state.syncConflicts.filterNot { it.operation.memoName in answeredNames },
            showConflictDialog = false,
          )
        }
        command(MemosEffect.ResolveConflicts(action.conflicts, action.choice))
      }

      is MemosAction.Sync.DismissConflictDialog -> {
        state { state.copy(showConflictDialog = false) }
      }

      is MemosAction.Sync.ShowRefusedChanges -> {
        state { state.withOpenRefusals() }
      }

      is MemosAction.Sync.AnswerRefused -> {
        state.openRefusals?.let { shown ->
          state { state.copy(isSyncing = true, openRefusals = null) }
          command(MemosEffect.AnswerRefused(shown, action.choice))
        }
      }

      is MemosAction.Sync.DismissRefusedDialog -> {
        state { state.copy(openRefusals = null) }
      }

      is MemosAction.Sync.SyncStatusClicked -> {
        state {
          when {
            state.hasSyncConflicts -> state.copy(showConflictDialog = true)
            state.syncStatus.hasRefusedChanges -> state.withOpenRefusals()
            else -> state.copy(showSyncLogDialog = true)
          }
        }
      }

      is MemosAction.Sync.DismissSyncLogDialog -> {
        state { state.copy(showSyncLogDialog = false) }
      }
    }
  }

/**
 * A question the user has closed opens again only with a load; another memo opens the dialog at once.
 * Null, from a sync that ended before it judged a change, leaves the questions as they are.
 */
internal fun MemosState.withConflicts(
  conflicts: List<SyncConflict>?,
  isLoad: Boolean,
): MemosState {
  if (conflicts == null) return this
  val hasNewMemo = (conflicts.memoNames() - syncConflicts.memoNames()).isNotEmpty()
  return copy(
    syncConflicts = conflicts,
    showConflictDialog = conflicts.isNotEmpty() && (isLoad || showConflictDialog || hasNewMemo),
  )
}

private fun MemosState.withOpenRefusals(): MemosState = copy(openRefusals = syncStatus.refused.ifEmpty { null })

private fun List<SyncConflict>.memoNames(): Set<String?> = map { it.operation.memoName }.toSet()
