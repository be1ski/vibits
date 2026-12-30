package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.DeleteConfirmation
import space.be1ski.vibits.feature.habits.presentation.state.EditorError
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState

internal val responseReducer: Reducer<HabitsAction.Response, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.Response.MemoCreated, is HabitsAction.Response.MemoUpdated -> {
        state { state.resetAfterSave() }
        command(HabitsEffect.RefreshMemos)
      }

      is HabitsAction.Response.MemoUnchanged -> {
        val isNewDay = state.isEditorOpen && !state.isEditing
        if (isNewDay && state.editorSelections.values.none { it }) {
          state { state.copy(isLoading = false, editorError = EditorError.NoHabitSelected) }
        } else {
          state { state.resetAfterSave() }
          command(HabitsEffect.RefreshMemos)
        }
      }

      is HabitsAction.Response.DayPartlySaved -> {
        state { state.copy(needsCacheRefresh = true) }
        command(HabitsEffect.RefreshMemos)
      }

      is HabitsAction.Response.DeleteNotConfirmed -> {
        // The answer may be late: by now another day can be open, other marks clicked, or Delete pressed.
        val isSameSave = state.editorDay?.date == action.date && state.clickedMarks() == action.marks
        val canAsk = isSameSave && state.deleteConfirmation == null
        state {
          state.copy(
            isLoading = false,
            deleteConfirmation = if (canAsk) DeleteConfirmation.NOTHING_LEFT else state.deleteConfirmation,
          )
        }
      }

      is HabitsAction.Response.MemoDeleted -> {
        state { state.resetAfterOperation().copy(needsCacheRefresh = true) }
        command(HabitsEffect.RefreshMemos)
      }

      is HabitsAction.Response.MemoOperationFailed -> {
        state { state.resetToggle().copy(isLoading = false, editorError = EditorError.OperationFailed(action.error)) }
      }
    }
  }

private fun HabitsState.resetAfterSave() =
  resetAfterOperation().copy(showConfigDialog = false, editingHabits = emptyList(), needsCacheRefresh = true)

private fun HabitsState.resetAfterOperation() = clearEditor().resetToggle().copy(isLoading = false)

private fun HabitsState.resetToggle() =
  copy(
    singleToggleDay = null,
    singleToggleHabitTag = null,
    singleToggleHabitLabel = null,
    singleToggleConfig = emptyList(),
  )
