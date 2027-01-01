package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.journal.domain.NewId
import kotlin.time.Clock

/**
 * Sub-reducer for edit config warning flow.
 */
internal fun configWarningReducer(
  newId: NewId,
  clock: Clock,
): Reducer<HabitsAction.ConfigWarning, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.ConfigWarning.DismissEditConfigWarning -> {
        state { state.withoutWarning() }
      }

      is HabitsAction.ConfigWarning.ConfirmEditExistingConfig -> {
        val list = state.openedList ?: return@reducer
        if (!state.showEditConfigWarning) return@reducer
        val habits = state.habitsToSave()
        if (habits == state.openedHabits) {
          state { state.closeDialogs() }
        } else {
          send(PutHabitList(newId(), list.id, since = null, habits, base = list.habits), dialog = state.withoutWarning())
        }
      }

      is HabitsAction.ConfigWarning.CreateNewConfigInstead -> {
        if (!state.showEditConfigWarning) return@reducer
        val change = state.saveNow(newId, clock)
        val replacedListDate = state.newestListDate().takeIf { change.since == null }
        // The clock or the zone changed under the question: it has to name the list that is replaced first.
        if (replacedListDate != null && replacedListDate != state.replacedListDate) {
          state { state.copy(replacedListDate = replacedListDate) }
        } else {
          send(change, dialog = state.withoutWarning())
        }
      }
    }
  }

private fun HabitsState.withoutWarning() = copy(showEditConfigWarning = false, replacedListDate = null)
