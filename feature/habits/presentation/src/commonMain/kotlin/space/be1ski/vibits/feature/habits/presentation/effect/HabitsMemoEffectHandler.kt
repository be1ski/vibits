package space.be1ski.vibits.feature.habits.presentation.effect

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.habits.domain.model.SaveConfigMemoResult
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveHabitsConfigMemoUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.HabitsDialogError
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository

private const val TAG = "HabitsMemoEffect"

/**
 * Runs the writes of the habit dialogs one after another, in the order they were sent. The save of a cancelled dialog goes on
 * while the next dialog sends its own write: side by side, the older one could end last and bring back what the newer one replaced.
 */
class HabitsMemoEffectHandler(
  private val memosRepository: MemosRepository,
  private val saveDailyHabitMemo: SaveDailyHabitMemoUseCase,
  private val saveHabitsConfigMemo: SaveHabitsConfigMemoUseCase,
) : EffectHandler<HabitsEffect.Memo, HabitsAction> {
  private val mutex = Mutex()

  override fun invoke(effect: HabitsEffect.Memo): Flow<HabitsAction> = actions { mutex.withLock { emitAll(write(effect)) } }

  private fun write(effect: HabitsEffect.Memo): Flow<HabitsAction> =
    when (effect) {
      is HabitsEffect.SaveDailyMarks -> handleSaveDailyMarks(effect)
      is HabitsEffect.CreateMemo -> handleCreateMemo(effect)
      is HabitsEffect.UpdateMemo -> handleUpdateMemo(effect)
      is HabitsEffect.DeleteMemo -> handleDeleteMemo(effect)
      is HabitsEffect.SaveConfig -> handleSaveConfig(effect)
    }

  private fun handleSaveDailyMarks(effect: HabitsEffect.SaveDailyMarks): Flow<HabitsAction> =
    actions {
      Log.d(TAG, "Saving marks for ${effect.date}: ${effect.marks.size}")
      val results = saveDailyHabitMemo(effect.date, effect.marks, effect.isDeleteConfirmed)
      results.forEach(::logResult)
      val answer =
        when {
          results.isEmpty() -> HabitsAction.Response.MemoUnchanged(effect.saveId)
          results.any { it is SaveDailyMemoResult.DeleteNotConfirmed } -> HabitsAction.Response.DeleteNotConfirmed(effect.saveId)
          results.any { it is SaveDailyMemoResult.Error } -> {
            if (results.any { it !is SaveDailyMemoResult.Error }) emit(HabitsAction.Response.DayPartlySaved)
            HabitsAction.Response.MemoOperationFailed(effect.saveId, HabitsDialogError.NOT_SAVED)
          }
          else -> HabitsAction.Response.MemoSaved(effect.saveId)
        }
      emit(answer)
    }

  private fun logResult(result: SaveDailyMemoResult) {
    when (result) {
      is SaveDailyMemoResult.Created -> Log.d(TAG, "Daily memo created: ${result.memo.name}")
      is SaveDailyMemoResult.Updated -> Log.d(TAG, "Daily memo updated: ${result.memo.name}")
      is SaveDailyMemoResult.Deleted -> Log.d(TAG, "Daily memo deleted: ${result.memoName}")
      is SaveDailyMemoResult.DeleteNotConfirmed -> Log.d(TAG, "Nothing would be left in the daily memo, asking before the delete")
      is SaveDailyMemoResult.Error -> Log.e(TAG, "Failed to save marks", result.exception)
    }
  }

  private fun handleCreateMemo(effect: HabitsEffect.CreateMemo): Flow<HabitsAction> =
    actions {
      Log.d(TAG, "Creating config memo")
      runSuspendCatching { memosRepository.createMemo(effect.content) }
        .onSuccess { memo ->
          Log.d(TAG, "Config memo created: ${memo.name}")
          emit(HabitsAction.Response.MemoSaved(effect.saveId))
        }.onFailure { error ->
          Log.e(TAG, "Failed to create config memo", error)
          emit(HabitsAction.Response.MemoOperationFailed(effect.saveId, HabitsDialogError.NOT_SAVED))
        }
    }

  private fun handleUpdateMemo(effect: HabitsEffect.UpdateMemo): Flow<HabitsAction> =
    actions {
      Log.d(TAG, "Updating habit memo: ${effect.openedMemo.name}")
      runSuspendCatching {
        val presentMemo = memosRepository.cachedMemos().find { it.name == effect.openedMemo.name }
        memosRepository.updateMemo(presentMemo ?: effect.openedMemo, effect.content)
      }.onSuccess { emit(HabitsAction.Response.MemoSaved(effect.saveId)) }
        .onFailure { error ->
          Log.e(TAG, "Failed to update habit memo", error)
          emit(HabitsAction.Response.MemoOperationFailed(effect.saveId, HabitsDialogError.NOT_SAVED))
        }
    }

  private fun handleDeleteMemo(effect: HabitsEffect.DeleteMemo): Flow<HabitsAction> =
    actions {
      Log.d(TAG, "Deleting habit memo: ${effect.memo.name}")
      runSuspendCatching { memosRepository.deleteMemo(effect.memo) }
        .onSuccess { emit(HabitsAction.Response.MemoSaved(effect.saveId)) }
        .onFailure { error ->
          Log.e(TAG, "Failed to delete habit memo", error)
          emit(HabitsAction.Response.MemoOperationFailed(effect.saveId, HabitsDialogError.NOT_DELETED))
        }
    }

  private fun handleSaveConfig(effect: HabitsEffect.SaveConfig): Flow<HabitsAction> =
    actions {
      Log.d(TAG, "Saving config memo (dedup)")
      when (val result = saveHabitsConfigMemo(effect.content, effect.openedMemo)) {
        is SaveConfigMemoResult.Created -> {
          Log.d(TAG, "Config memo created: ${result.memo.name}")
          emit(HabitsAction.Response.MemoSaved(effect.saveId))
        }
        is SaveConfigMemoResult.Updated -> {
          Log.d(TAG, "Config memo updated: ${result.memo.name}")
          emit(HabitsAction.Response.MemoSaved(effect.saveId))
        }
        is SaveConfigMemoResult.Error -> {
          Log.e(TAG, "Failed to save config memo", result.exception)
          emit(HabitsAction.Response.MemoOperationFailed(effect.saveId, HabitsDialogError.NOT_SAVED))
        }
      }
    }
}
