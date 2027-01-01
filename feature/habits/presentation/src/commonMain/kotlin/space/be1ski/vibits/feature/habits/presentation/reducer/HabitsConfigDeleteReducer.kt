package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.journal.domain.NewId

/**
 * Sub-reducer for delete config confirmation.
 */
internal fun configDeleteReducer(newId: NewId): Reducer<HabitsAction.ConfigDelete, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.ConfigDelete.RequestDeleteConfig -> {
        if (state.isConfigDialogActive) {
          state { state.copy(showDeleteConfigConfirm = true) }
        }
      }

      is HabitsAction.ConfigDelete.ConfirmDeleteConfig -> {
        val list = state.openedList ?: return@reducer
        if (!state.showDeleteConfigConfirm) return@reducer
        send(DeleteHabitList(newId(), list.id, base = list.habits), dialog = state.copy(showDeleteConfigConfirm = false))
      }

      is HabitsAction.ConfigDelete.CancelDeleteConfig -> {
        state { state.copy(showDeleteConfigConfirm = false) }
      }
    }
  }
