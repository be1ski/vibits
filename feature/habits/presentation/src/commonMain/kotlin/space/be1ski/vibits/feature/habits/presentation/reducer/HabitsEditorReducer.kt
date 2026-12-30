package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.domain.buildHabitsEditorSelections
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.DeleteConfirmation
import space.be1ski.vibits.feature.habits.presentation.state.EditorError
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState

internal val editorReducer: Reducer<HabitsAction.Editor, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.Editor.OpenEditor -> {
        state {
          state.clearEditor().copy(
            editorDay = action.day,
            editorConfig = action.config,
            editorSelections = buildHabitsEditorSelections(action.day, action.config),
            memoToDelete = action.memoToDelete,
          )
        }
      }

      is HabitsAction.Editor.CloseEditor -> {
        state { state.clearEditor() }
      }

      is HabitsAction.Editor.ToggleHabit -> {
        state {
          state.copy(
            editorSelections = state.editorSelections + (action.tag to action.checked),
            clickedHabits = state.clickedHabits + action.tag,
          )
        }
      }

      is HabitsAction.Editor.ConfirmEditor -> {
        val day = state.editorDay ?: return@reducer
        val clickedMarks = state.clickedMarks()
        when {
          clickedMarks.isNotEmpty() -> {
            state { state.copy(isLoading = true, editorError = null) }
            command(HabitsEffect.SaveDailyMarks(day.date, clickedMarks, isDeleteConfirmed = false))
          }
          state.isEditing -> {
            state { state.clearEditor() }
          }
          else -> {
            state { state.copy(editorError = EditorError.NoHabitSelected) }
          }
        }
      }

      is HabitsAction.Editor.RequestDelete -> {
        state { state.copy(deleteConfirmation = DeleteConfirmation.DELETE_REQUESTED) }
      }

      is HabitsAction.Editor.ConfirmDelete -> {
        val day = state.editorDay ?: return@reducer
        val effect =
          when (state.deleteConfirmation) {
            // Marks may have reached the memo since the question: the use case deletes it only if nothing else is there.
            DeleteConfirmation.NOTHING_LEFT -> HabitsEffect.SaveDailyMarks(day.date, state.clickedMarks(), isDeleteConfirmed = true)
            DeleteConfirmation.DELETE_REQUESTED -> {
              val memoToDelete = state.memoToDelete ?: return@reducer
              HabitsEffect.DeleteMemo(memoToDelete.name)
            }
            null -> return@reducer
          }
        state { state.copy(isLoading = true, deleteConfirmation = null) }
        command(effect)
      }

      is HabitsAction.Editor.CancelDelete -> {
        state { state.copy(deleteConfirmation = null) }
      }
    }
  }

internal fun HabitsState.clickedMarks(): Map<HabitTag, IsSelected> = editorSelections.filterKeys { it in clickedHabits }

internal fun HabitsState.clearEditor() =
  copy(
    editorDay = null,
    editorConfig = emptyList(),
    editorSelections = emptyMap(),
    clickedHabits = emptySet(),
    memoToDelete = null,
    editorError = null,
    deleteConfirmation = null,
  )
