package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState

/**
 * Sub-reducer for edit config warning flow.
 */
internal val configWarningReducer: Reducer<HabitsAction.ConfigWarning, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.ConfigWarning.DismissEditConfigWarning -> {
        state { state.copy(showEditConfigWarning = false) }
      }

      is HabitsAction.ConfigWarning.ConfirmEditExistingConfig -> {
        val existingMemo = state.editingConfigMemo ?: return@reducer
        if (!state.showEditConfigWarning) return@reducer
        val saveId = state.lastSaveId + 1
        state { state.withRunningSave(saveId).copy(showEditConfigWarning = false) }
        command(HabitsEffect.UpdateMemo(existingMemo, state.configContent(), saveId))
      }

      is HabitsAction.ConfigWarning.CreateNewConfigInstead -> {
        if (!state.showEditConfigWarning) return@reducer
        val saveId = state.lastSaveId + 1
        state { state.withRunningSave(saveId).copy(showEditConfigWarning = false) }
        command(HabitsEffect.CreateMemo(state.configContent(), saveId))
      }
    }
  }
