package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.domain.buildHabitsEditorSelections
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.HabitsDialogError
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState

internal val editorReducer: Reducer<HabitsAction.Editor, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.Editor.OpenEditor -> {
        state {
          state.closeDialogs().copy(
            editorDay = action.day,
            editorConfig = action.config,
            editorSelections = buildHabitsEditorSelections(action.day, action.config),
          )
        }
      }

      is HabitsAction.Editor.CloseEditor -> {
        state { state.closeDialogs() }
      }

      is HabitsAction.Editor.ToggleHabit -> {
        if (state.isEditorActive) {
          state { state.copy(editorSelections = state.editorSelections + (action.tag to action.checked)) }
        }
      }

      is HabitsAction.Editor.ConfirmEditor -> {
        val day = state.editorDay ?: return@reducer
        if (!state.isEditorActive) return@reducer
        val changedMarks = state.changedMarks()
        when {
          changedMarks.isNotEmpty() -> {
            val saveId = state.lastSaveId + 1
            state { state.withRunningSave(saveId).copy(sentHabits = changedMarks.keys) }
            command(HabitsEffect.SaveDailyMarks(day.date, changedMarks.mapKeys { (id, _) -> habitTagOf(id) }, saveId))
          }
          state.isEditing -> {
            state { state.closeDialogs() }
          }
          else -> {
            state { state.copy(dialogError = HabitsDialogError.NOTHING_SELECTED) }
          }
        }
      }
    }
  }

/**
 * What the user changed in the open editor. A habit clicked on and off again is no change: it can have got a mark from
 * another device since the opening. One that this editor has already sent goes again as it stands now.
 */
private fun HabitsState.changedMarks(): Map<HabitTag, IsSelected> {
  val openedSelections = editorDay?.let { buildHabitsEditorSelections(it, editorConfig) }.orEmpty()
  return editorSelections.filter { (tag, isSelected) -> isSelected != openedSelections[tag] || tag in sentHabits }
}
