package space.be1ski.vibits.feature.memos.presentation.effect

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.domain.usecase.CreateMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.DeleteMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.UpdateMemoUseCase
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.WriteFailure

private const val TAG = "MemosWriteEffect"

class MemosWriteEffectHandler(
  private val createMemo: CreateMemoUseCase,
  private val updateMemo: UpdateMemoUseCase,
  private val deleteMemo: DeleteMemoUseCase,
) : EffectHandler<MemosEffect.Write, MemosAction> {
  override fun invoke(effect: MemosEffect.Write): Flow<MemosAction> =
    when (effect) {
      is MemosEffect.CreateMemo -> handleCreateMemo(effect)
      is MemosEffect.UpdateMemo -> handleUpdateMemo(effect)
      is MemosEffect.DeleteMemo -> handleDeleteMemo(effect)
    }

  private fun handleCreateMemo(effect: MemosEffect.CreateMemo): Flow<MemosAction> =
    actions {
      Log.d(TAG, "Creating memo")
      runSuspendCatching { createMemo(effect.content) }
        .onSuccess { memo -> emit(MemosAction.Crud.MemoCreated(memo, effect.attemptId)) }
        .onFailure { error ->
          Log.e(TAG, "Failed to create memo", error)
          emit(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, effect.attemptId))
        }
    }

  private fun handleUpdateMemo(effect: MemosEffect.UpdateMemo): Flow<MemosAction> =
    actions {
      Log.d(TAG, "Updating memo: ${effect.memo.name}")
      runSuspendCatching { updateMemo(effect.memo, effect.content) }
        .onSuccess { memo -> emit(MemosAction.Crud.MemoUpdated(memo, shownName = effect.memo.name, effect.attemptId)) }
        .onFailure { error ->
          Log.e(TAG, "Failed to update memo", error)
          emit(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, effect.attemptId))
        }
    }

  private fun handleDeleteMemo(effect: MemosEffect.DeleteMemo): Flow<MemosAction> =
    actions {
      Log.d(TAG, "Deleting memo: ${effect.memo.name}")
      runSuspendCatching { deleteMemo(effect.memo) }
        .onSuccess { name -> emit(MemosAction.Crud.MemoDeleted(name, shownName = effect.memo.name)) }
        .onFailure { error ->
          Log.e(TAG, "Failed to delete memo", error)
          emit(MemosAction.Crud.OperationFailed(WriteFailure.DELETE, null))
        }
    }
}
