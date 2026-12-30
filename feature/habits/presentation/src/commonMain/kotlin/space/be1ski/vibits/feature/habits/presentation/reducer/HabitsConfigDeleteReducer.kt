package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState

/**
 * Sub-reducer for delete config confirmation.
 */
internal val configDeleteReducer: Reducer<HabitsAction.ConfigDelete, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.ConfigDelete.RequestDeleteConfig -> {
        if (state.isConfigDialogActive) {
          state { state.copy(showDeleteConfigConfirm = true) }
        }
      }

      is HabitsAction.ConfigDelete.ConfirmDeleteConfig -> {
        val existingMemo = state.editingConfigMemo ?: return@reducer
        if (!state.showDeleteConfigConfirm) return@reducer
        val saveId = state.lastSaveId + 1
        state { state.withRunningSave(saveId).copy(showDeleteConfigConfirm = false) }
        command(HabitsEffect.DeleteMemo(existingMemo, saveId))
      }

      is HabitsAction.ConfigDelete.CancelDeleteConfig -> {
        state { state.copy(showDeleteConfigConfirm = false) }
      }
    }
  }
