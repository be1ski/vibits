package space.be1ski.vibits.feature.memos.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.ReducerContext
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure

internal val loadingReducer: Reducer<MemosAction.Loading, MemosState, MemosEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is MemosAction.Loading.LoadMemos -> startLoad(state)

      is MemosAction.Loading.Retry -> {
        val failure = state.serverFailure
        if (failure == null || state.hasRequestInFlight) return@reducer
        when (failure.retry) {
          ServerFailure.Retry.LOAD -> startLoad(state)
          ServerFailure.Retry.SYNC -> {
            state { state.copy(isSyncing = true) }
            command(MemosEffect.PerformSyncNow)
          }
        }
      }

      is MemosAction.Loading.RefreshMemos -> {
        command(MemosEffect.RefreshMemos)
      }

      is MemosAction.Loading.ResetForModeChange -> {
        val isOffline = action.newMode == AppMode.OFFLINE || action.newMode == AppMode.DEMO
        state {
          MemosState(
            memosRevision = state.memosRevision + 1,
            loadGeneration = state.loadGeneration + 1,
            baseUrl = state.baseUrl,
            token = state.token,
            isOfflineMode = isOffline,
            activePostFilter = state.activePostFilter,
            createDialogOpeningId = state.createDialogOpeningId,
            createDialogContent = state.createDialogContent,
            editDialogOpeningId = state.editDialogOpeningId,
            syncStatus = state.syncStatus,
          )
        }
        command(MemosEffect.LoadCachedMemos)
      }

      is MemosAction.Loading.ChangePostFilter -> {
        state { state.copy(activePostFilter = action.filter) }
      }

      is MemosAction.Loading.CachedMemosLoaded -> {
        // Online an empty cache must not end the first loading: the server may have memos.
        val isFirstList = !state.initialDataLoaded && (state.isOfflineMode || action.memos.isNotEmpty())
        val shown = if (isFirstList) state.withMemos(action.memos) else state
        if (state.isOfflineMode) {
          state(shown)
        } else {
          startLoadUnlessInFlight(shown)
        }
      }

      is MemosAction.Loading.CachedMemosFailed -> {
        if (!state.isOfflineMode) {
          startLoadUnlessInFlight(state)
        } else if (!state.initialDataLoaded) {
          state { state.copy(serverFailure = ServerFailure(null, ServerFailure.Retry.LOAD)) }
        }
      }

      is MemosAction.Loading.MemosLoaded -> {
        state { state.withMemos(action.memos) }
      }

      is MemosAction.Loading.RemoteMemosLoaded -> {
        val loaded = state.withMemos(action.memos).withConflicts(action.conflicts, isLoad = true)
        state {
          loaded.copy(
            remoteLoadsInFlight = state.remoteLoadsInFlight - 1,
            lastRemoteRevision = loaded.memosRevision,
            serverFailure = null,
          )
        }
      }

      is MemosAction.Loading.RemoteMemosFailed -> {
        state {
          state.withMemos(action.memos).withConflicts(action.conflicts, isLoad = true).copy(
            serverFailure = action.failure,
            remoteLoadsInFlight = state.remoteLoadsInFlight - 1,
          )
        }
      }
    }
  }

private fun ReducerContext<MemosState, MemosEffect, Nothing>.startLoadUnlessInFlight(state: MemosState) {
  if (state.remoteLoadsInFlight > 0) state(state) else startLoad(state)
}

private fun ReducerContext<MemosState, MemosEffect, Nothing>.startLoad(state: MemosState) {
  if (state.needsCredentials) {
    state { state.copy(credentialsMode = true, writeFailure = null) }
    return
  }
  state {
    state.copy(
      writeFailure = null,
      credentialsMode = false,
      remoteLoadsInFlight = state.remoteLoadsInFlight + 1,
    )
  }
  command(if (state.isOfflineMode) MemosEffect.LoadLocalMemos else MemosEffect.LoadRemoteMemos)
}

// The results of what was started before are dropped, so nothing may wait for them.
internal fun MemosState.withNewLoadGeneration(): MemosState =
  copy(
    loadGeneration = loadGeneration + 1,
    isSyncing = false,
    remoteLoadsInFlight = 0,
    createDialogAttemptId = null,
    editDialogAttemptId = null,
  )

/**
 * Null, from a request that brought no list, leaves the memos on the screen as they are.
 * Every new revision starts the statistics of all periods, so a list that is shown already keeps it.
 */
internal fun MemosState.withMemos(memos: List<Memo>?): MemosState {
  if (memos == null) return this
  val sorted = sortedMemos(memos)
  val shown = if (sorted == this.memos) this else withChangedMemos(sorted)
  return shown.copy(initialDataLoaded = true)
}

internal fun MemosState.withChangedMemos(sorted: List<Memo>): MemosState =
  copy(memos = sorted, journal = journalOf(sorted), memosRevision = memosRevision + 1)
