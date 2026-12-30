package space.be1ski.vibits.feature.memos.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.ReducerContext
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.core.platform.mode.AppMode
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
          ServerFailure.Retry.SYNC -> startSync(state, MemosEffect.PerformSyncNow)
          ServerFailure.Retry.FORCE_LOCAL_SYNC -> startSync(state, MemosEffect.ForceLocalSync)
        }
      }

      is MemosAction.Loading.LoadCachedMemos -> {
        command(MemosEffect.LoadCachedMemos)
      }

      is MemosAction.Loading.RefreshMemos -> {
        command(MemosEffect.RefreshMemos)
      }

      is MemosAction.Loading.ResetForModeChange -> {
        val isOffline = action.newMode == AppMode.OFFLINE || action.newMode == AppMode.DEMO
        state {
          state.withNewLoadGeneration().withEditDialogClosed().copy(
            memos = emptyList(),
            memosRevision = state.memosRevision + 1,
            initialDataLoaded = false,
            isLoading = false,
            isSyncing = false,
            isOfflineMode = isOffline,
            serverFailure = null,
            editDrafts = emptyMap(),
          )
        }
      }

      is MemosAction.Loading.ChangePostFilter -> {
        state { state.copy(activePostFilter = action.filter) }
      }

      is MemosAction.Loading.CachedMemosLoaded -> {
        if (state.memos.isNotEmpty()) {
          // Already have memos, don't overwrite with cache
          return@reducer
        }

        if (action.memos.isNotEmpty()) {
          // Cache has data, use it
          state {
            state.copy(
              memos = sortedMemos(action.memos),
              memosRevision = state.memosRevision + 1,
              initialDataLoaded = true,
            )
          }
        } else if (!state.isOfflineMode) {
          // Cache is empty and we're online - load from server immediately
          state { state.copy(isLoading = true, remoteLoadsInFlight = state.remoteLoadsInFlight + 1) }
          command(MemosEffect.LoadRemoteMemos(state.loadGeneration))
        } else {
          // Offline mode with no cache - mark as loaded
          state { state.copy(initialDataLoaded = true) }
        }
      }

      is MemosAction.Loading.CachedMemosFailed -> {
        if (state.isOfflineMode && !state.initialDataLoaded) {
          state { state.copy(isLoading = false, serverFailure = ServerFailure(null, ServerFailure.Retry.LOAD)) }
        }
      }

      is MemosAction.Loading.MemosLoaded -> {
        state { state.withLoadedMemos(action.memos) }
      }

      is MemosAction.Loading.RemoteMemosLoaded -> {
        if (action.generation < state.loadGeneration) return@reducer
        val loaded = state.withLoadedMemos(action.memos)
        state {
          loaded.copy(
            remoteLoadsInFlight = state.remoteLoadsInFlight - 1,
            lastRemoteRevision = loaded.memosRevision,
            serverFailure = null,
          )
        }
      }

      is MemosAction.Loading.RemoteMemosFailed -> {
        if (action.generation < state.loadGeneration) return@reducer
        state {
          state.copy(
            isLoading = false,
            serverFailure = action.failure,
            remoteLoadsInFlight = state.remoteLoadsInFlight - 1,
          )
        }
      }
    }
  }

private fun ReducerContext<MemosState, MemosEffect, Nothing>.startLoad(state: MemosState) {
  if (state.needsCredentials) {
    state { state.copy(credentialsMode = true, errorMessage = null) }
    return
  }
  state {
    state.copy(
      isLoading = true,
      errorMessage = null,
      credentialsMode = false,
      remoteLoadsInFlight = state.remoteLoadsInFlight + 1,
    )
  }
  if (!state.isOfflineMode) {
    command(MemosEffect.SaveCredentials(state.baseUrl, state.token))
  }
  command(MemosEffect.LoadRemoteMemos(state.loadGeneration))
}

private fun ReducerContext<MemosState, MemosEffect, Nothing>.startSync(
  state: MemosState,
  effect: MemosEffect.Sync,
) {
  state { state.copy(isSyncing = true) }
  command(effect)
}

// Results of loads started before a mode or credentials change carry an older generation and are dropped.
internal fun MemosState.withNewLoadGeneration(): MemosState = copy(loadGeneration = loadGeneration + 1, remoteLoadsInFlight = 0)

private fun MemosState.withLoadedMemos(memos: List<Memo>): MemosState =
  copy(
    memos = sortedMemos(memos),
    memosRevision = memosRevision + 1,
    isLoading = false,
    errorMessage = null,
    initialDataLoaded = true,
  )
