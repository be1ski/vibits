package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState

/**
 * Sub-reducer for single habit toggle from matrix.
 * Sends the value the dialog showed, not an inversion of the stored one, so a repeated confirm changes nothing.
 */
internal val singleToggleReducer: Reducer<HabitsAction.SingleToggle, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.SingleToggle.RequestSingleHabitToggle -> {
        state {
          state.copy(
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
        val isDone = day.habitStatuses.any { it.tag == habitTag && it.done }
        state { state.copy(isLoading = true) }
        // The dialog of the matrix has asked already.
        command(HabitsEffect.SaveDailyMarks(day.date, mapOf(habitTag to !isDone), isDeleteConfirmed = true))
      }

      is HabitsAction.SingleToggle.CancelSingleHabitToggle -> {
        state {
          state.copy(
            singleToggleDay = null,
            singleToggleHabitTag = null,
            singleToggleHabitLabel = null,
            singleToggleConfig = emptyList(),
          )
        }
      }
    }
  }
