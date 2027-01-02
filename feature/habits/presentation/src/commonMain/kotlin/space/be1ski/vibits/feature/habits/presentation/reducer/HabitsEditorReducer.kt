package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.domain.buildHabitsEditorSelections
import space.be1ski.vibits.feature.habits.domain.model.HabitId
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.HabitsDialogError
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.journal.domain.NewId

internal fun editorReducer(newId: NewId): Reducer<HabitsAction.Editor, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.Editor.OpenEditor -> {
        state {
          state.closeDialogs().copy(
            dialogOwner = action.owner,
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
          state { state.copy(editorSelections = state.editorSelections + (action.id to action.checked)) }
        }
      }

      is HabitsAction.Editor.ConfirmEditor -> {
        val day = state.editorDay ?: return@reducer
        if (!state.isEditorActive) return@reducer
        val changedMarks = state.changedMarks()
        when {
          changedMarks.isNotEmpty() -> {
            val marks = changedMarks.map { (habit, done) -> Mark(habit, done) }
            send(SetMarks(newId(), day.date, marks), dialog = state.copy(sentHabits = changedMarks.keys))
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
private fun HabitsState.changedMarks(): Map<HabitId, IsSelected> {
  val openedSelections = editorDay?.let { buildHabitsEditorSelections(it, editorConfig) }.orEmpty()
  return editorSelections.filter { (habit, isSelected) -> isSelected != openedSelections[habit] || habit in sentHabits }
}
