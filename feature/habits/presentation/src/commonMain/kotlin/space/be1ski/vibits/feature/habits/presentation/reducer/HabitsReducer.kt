package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.journal.domain.NewId
import kotlin.time.Clock

/**
 * Main reducer that delegates to sub-reducers.
 */
fun habitsReducer(
  newId: NewId,
  clock: Clock,
): Reducer<HabitsAction, HabitsState, HabitsEffect, Nothing> {
  val editor = editorReducer(newId)
  val config = configReducer(newId, clock)
  val configWarning = configWarningReducer(newId, clock)
  val configDelete = configDeleteReducer(newId)
  val singleToggle = singleToggleReducer(newId)
  return { action, state ->
    when (action) {
      is HabitsAction.Editor -> editor(action, state)
      is HabitsAction.Config -> config(action, state)
      is HabitsAction.ConfigWarning -> configWarning(action, state)
      is HabitsAction.ConfigDelete -> configDelete(action, state)
      is HabitsAction.SingleToggle -> singleToggle(action, state)
      is HabitsAction.Selection -> selectionReducer(action, state)
      is HabitsAction.Response -> responseReducer(action, state)
      is HabitsAction.Cache -> cacheReducer(action, state)
    }
  }
}
