package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.HabitsDialogError
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState

/** Only the answer of the running save touches a dialog. */
internal val responseReducer: Reducer<HabitsAction.Response, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    if (action.saveId == state.runningSaveId) {
      state {
        when (action) {
          is HabitsAction.Response.Saved -> state.closeDialogs()
          is HabitsAction.Response.NotSaved -> state.copy(runningSaveId = null, dialogError = action.error)
        }
      }
    }
    // After a failure too: of a day with several records the first ones can be written already.
    command(HabitsEffect.RefreshMemos)
  }
