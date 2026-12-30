package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.DeleteConfirmation
import space.be1ski.vibits.feature.habits.presentation.state.HabitsDialogError
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState

/** Only the answer of the running save touches a dialog. */
internal val responseReducer: Reducer<HabitsAction.Response, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.Response.MemoSaved -> {
        state { state.closedAfter(action.saveId) }
        command(HabitsEffect.RefreshMemos)
      }

      is HabitsAction.Response.MemoUnchanged -> {
        val isNewDay = state.isEditorOpen && !state.isEditing
        if (action.saveId == state.runningSaveId && isNewDay && state.editorSelections.values.none { it }) {
          state { state.copy(runningSaveId = null, dialogError = HabitsDialogError.NOTHING_SELECTED) }
        } else {
          state { state.closedAfter(action.saveId) }
          command(HabitsEffect.RefreshMemos)
        }
      }

      is HabitsAction.Response.DayPartlySaved -> {
        command(HabitsEffect.RefreshMemos)
      }

      is HabitsAction.Response.DeleteNotConfirmed -> {
        if (action.saveId == state.runningSaveId) {
          state { state.copy(runningSaveId = null, deleteConfirmation = DeleteConfirmation.NOTHING_LEFT) }
        }
      }

      is HabitsAction.Response.MemoOperationFailed -> {
        if (action.saveId == state.runningSaveId) {
          state { state.copy(runningSaveId = null, dialogError = action.error) }
        }
      }
    }
  }

private fun HabitsState.closedAfter(saveId: Int) = if (saveId == runningSaveId) closeDialogs() else this
