package space.be1ski.vibits.feature.memos.presentation.effect

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.domain.usecase.LoadCachedMemosUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.LoadMemosUseCase
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.memos.presentation.state.toServerFailure

private const val TAG = "MemosLoadEffect"

class MemosLoadEffectHandler(
  private val loadMemos: LoadMemosUseCase,
  private val loadCachedMemos: LoadCachedMemosUseCase,
) : EffectHandler<MemosEffect.Load, MemosAction> {
  override fun invoke(effect: MemosEffect.Load): Flow<MemosAction> =
    when (effect) {
      MemosEffect.LoadCachedMemos -> handleLoadCachedMemos()
      is MemosEffect.LoadRemoteMemos -> handleLoadRemoteMemos(effect.generation)
      MemosEffect.RefreshMemos -> handleRefreshMemos()
    }

  private fun handleLoadCachedMemos(): Flow<MemosAction> =
    actions {
      Log.d(TAG, "Loading cached memos")
      runSuspendCatching { loadCachedMemos() }
        .onSuccess { memos -> emit(MemosAction.Loading.CachedMemosLoaded(memos)) }
        .onFailure { error ->
          Log.e(TAG, "Failed to read cached memos", error)
          emit(MemosAction.Loading.CachedMemosFailed)
        }
    }

  private fun handleRefreshMemos(): Flow<MemosAction> =
    actions {
      Log.d(TAG, "Refreshing memos from cache")
      runSuspendCatching { loadCachedMemos() }
        .onSuccess { memos ->
          Log.d(TAG, "Refreshed ${memos.size} memos")
          emit(MemosAction.Loading.MemosLoaded(memos))
        }.onFailure { error -> Log.e(TAG, "Failed to read cached memos", error) }
    }

  private fun handleLoadRemoteMemos(generation: Int): Flow<MemosAction> =
    actions {
      Log.d(TAG, "Loading memos")
      runSuspendCatching { loadMemos() }
        .onSuccess { memos -> emit(MemosAction.Loading.RemoteMemosLoaded(memos, generation)) }
        .onFailure { error ->
          Log.e(TAG, "Failed to load memos", error)
          emit(MemosAction.Loading.RemoteMemosFailed(error.toServerFailure(ServerFailure.Retry.LOAD), generation))
        }
    }
}
