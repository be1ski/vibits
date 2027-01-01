package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.journal.domain.NewId

/**
 * Sub-reducer for single habit toggle from matrix.
 * Sends the value the dialog showed, not an inversion of the stored one, so a repeated confirm changes nothing.
 */
internal fun singleToggleReducer(newId: NewId): Reducer<HabitsAction.SingleToggle, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.SingleToggle.RequestSingleHabitToggle -> {
        state {
          state.closeDialogs().copy(
            dialogOwner = action.owner,
            singleToggleDay = action.day,
            singleToggleHabitTag = action.habitTag,
            singleToggleHabitLabel = action.habitLabel,
            singleToggleConfig = action.config,
          )
        }
      }

      is HabitsAction.SingleToggle.ConfirmSingleHabitToggle -> {
        val day = state.singleToggleDay ?: return@reducer
        val habitTag = state.singleToggleHabitTag ?: return@reducer
        if (state.isSaving) return@reducer
        send(SetMarks(newId(), day.date, listOf(Mark(habitTag, done = !state.isSingleToggleDone))), dialog = state)
      }

      is HabitsAction.SingleToggle.CancelSingleHabitToggle -> {
        state { state.closeDialogs() }
      }
    }
  }
