package space.be1ski.vibits.feature.habits.presentation.effect

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.habits.domain.model.SaveConfigMemoResult
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveHabitsConfigMemoUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository

private const val TAG = "HabitsMemoEffect"

class HabitsMemoEffectHandler(
  private val memosRepository: MemosRepository,
  private val saveDailyHabitMemo: SaveDailyHabitMemoUseCase,
  private val saveHabitsConfigMemo: SaveHabitsConfigMemoUseCase,
) : EffectHandler<HabitsEffect.Memo, HabitsAction> {
  override fun invoke(effect: HabitsEffect.Memo): Flow<HabitsAction> =
    when (effect) {
      is HabitsEffect.SaveDailyMarks -> handleSaveDailyMarks(effect)
      is HabitsEffect.CreateMemo -> handleCreateMemo(effect)
      is HabitsEffect.UpdateMemo -> handleUpdateMemo(effect)
      is HabitsEffect.DeleteMemo -> handleDeleteMemo(effect)
      is HabitsEffect.SaveConfig -> handleSaveConfig(effect)
    }

  private fun handleSaveDailyMarks(effect: HabitsEffect.SaveDailyMarks): Flow<HabitsAction> =
    actions {
      Log.d(TAG, "Saving marks for ${effect.date}: ${effect.marks}")
      val results = saveDailyHabitMemo(effect.date, effect.marks, effect.isDeleteConfirmed)
      if (results.isEmpty()) {
        Log.d(TAG, "The day already has these marks")
        emit(HabitsAction.Response.MemoUnchanged)
      }
      val hasFailed = results.any { it is SaveDailyMemoResult.Error }
      results.forEach { result ->
        when (result) {
          is SaveDailyMemoResult.Created -> {
            Log.d(TAG, "Daily memo created: ${result.memo.name}")
            emit(HabitsAction.Response.MemoCreated(result.memo))
          }
          is SaveDailyMemoResult.Updated -> {
            Log.d(TAG, "Daily memo updated: ${result.memo.name}")
            emit(if (hasFailed) HabitsAction.Response.DayPartlySaved else HabitsAction.Response.MemoUpdated(result.memo))
          }
          is SaveDailyMemoResult.Deleted -> {
            Log.d(TAG, "Daily memo deleted: ${result.memoName}")
            emit(HabitsAction.Response.MemoDeleted(result.memoName))
          }
          is SaveDailyMemoResult.DeleteNotConfirmed -> {
            Log.d(TAG, "Nothing would be left in the daily memo, asking before the delete")
            emit(HabitsAction.Response.DeleteNotConfirmed(effect.date, effect.marks))
          }
          is SaveDailyMemoResult.Error -> {
            Log.e(TAG, "Failed to save marks: ${result.message}", result.exception)
            emit(HabitsAction.Response.MemoOperationFailed(result.message))
          }
        }
      }
    }

  private fun handleCreateMemo(effect: HabitsEffect.CreateMemo): Flow<HabitsAction> =
    actions {
      Log.d(TAG, "Creating config memo")
      runSuspendCatching { memosRepository.createMemo(effect.content) }
        .onSuccess { memo ->
          Log.d(TAG, "Config memo created: ${memo.name}")
          emit(HabitsAction.Response.MemoCreated(memo))
        }.onFailure { error ->
          Log.e(TAG, "Failed to create config memo", error)
          emit(HabitsAction.Response.MemoOperationFailed(error.message ?: "Failed to create memo"))
        }
    }

  private fun handleUpdateMemo(effect: HabitsEffect.UpdateMemo): Flow<HabitsAction> =
    actions {
      Log.d(TAG, "Updating habit memo: ${effect.openedMemo.name}")
      runSuspendCatching {
        val presentMemo = memosRepository.cachedMemos().find { it.name == effect.openedMemo.name }
        memosRepository.updateMemo(presentMemo ?: effect.openedMemo, effect.content)
      }.onSuccess { memo -> emit(HabitsAction.Response.MemoUpdated(memo)) }
        .onFailure { error ->
          Log.e(TAG, "Failed to update habit memo", error)
          emit(HabitsAction.Response.MemoOperationFailed(error.message ?: "Failed to update memo"))
        }
    }

  private fun handleDeleteMemo(effect: HabitsEffect.DeleteMemo): Flow<HabitsAction> =
    actions {
      Log.d(TAG, "Deleting habit memo: ${effect.memo.name}")
      runSuspendCatching { memosRepository.deleteMemo(effect.memo) }
        .onSuccess { name -> emit(HabitsAction.Response.MemoDeleted(name)) }
        .onFailure { error ->
          Log.e(TAG, "Failed to delete habit memo", error)
          emit(HabitsAction.Response.MemoOperationFailed(error.message ?: "Failed to delete memo"))
        }
    }

  private fun handleSaveConfig(effect: HabitsEffect.SaveConfig): Flow<HabitsAction> =
    actions {
      Log.d(TAG, "Saving config memo (dedup)")
      when (val result = saveHabitsConfigMemo(effect.content, effect.openedMemo)) {
        is SaveConfigMemoResult.Created -> {
          Log.d(TAG, "Config memo created: ${result.memo.name}")
          emit(HabitsAction.Response.MemoCreated(result.memo))
        }
        is SaveConfigMemoResult.Updated -> {
          Log.d(TAG, "Config memo updated: ${result.memo.name}")
          emit(HabitsAction.Response.MemoUpdated(result.memo))
        }
        is SaveConfigMemoResult.Error -> {
          Log.e(TAG, "Failed to save config memo: ${result.message}", result.exception)
          emit(HabitsAction.Response.MemoOperationFailed(result.message))
        }
      }
    }
}
