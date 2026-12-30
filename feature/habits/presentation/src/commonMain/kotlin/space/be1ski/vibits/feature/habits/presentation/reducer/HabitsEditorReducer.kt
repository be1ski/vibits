package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.domain.buildHabitStatuses
import space.be1ski.vibits.feature.habits.domain.buildHabitsEditorSelections
import space.be1ski.vibits.feature.habits.domain.hasOnlyDailyHeader
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.DailyMemo
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.setHabitMarks
import space.be1ski.vibits.feature.habits.domain.usecase.parseDailyDateFromContent
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.DeleteConfirmation
import space.be1ski.vibits.feature.habits.presentation.state.EditorError
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.memos.domain.model.Memo

internal val editorReducer: Reducer<HabitsAction.Editor, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.Editor.OpenEditor -> {
        val day = action.day ?: action.memo?.toDayWithConfig(action.config) ?: return@reducer
        val selections = buildHabitsEditorSelections(day, action.config)
        state {
          state.copy(
            editorDay = day,
            editorConfig = action.config,
            editorSelections = selections,
            editorExisting = day.dailyMemo,
            editorError = null,
            deleteConfirmation = null,
          )
        }
      }

      is HabitsAction.Editor.CloseEditor -> {
        state { state.clearEditor() }
      }

      is HabitsAction.Editor.ToggleHabit -> {
        state { state.copy(editorSelections = state.editorSelections + (action.tag to action.checked)) }
      }

      is HabitsAction.Editor.ConfirmEditor -> {
        val day = state.editorDay ?: return@reducer
        val existing = state.editorExisting
        val changedMarks = state.changedMarks(day)
        when {
          existing == null && state.editorSelections.values.none { it } -> {
            state { state.copy(editorError = EditorError.NoHabitSelected) }
          }
          changedMarks.isEmpty() -> {
            state { state.clearEditor() }
          }
          existing != null && hasOnlyDailyHeader(setHabitMarks(existing.content, changedMarks)) -> {
            state { state.copy(deleteConfirmation = DeleteConfirmation.NOTHING_LEFT) }
          }
          else -> {
            state { state.copy(isLoading = true, editorError = null) }
            command(HabitsEffect.SaveDailyMarks(date = day.date, marks = changedMarks, memoName = existing?.name))
          }
        }
      }

      is HabitsAction.Editor.RequestDelete -> {
        state { state.copy(deleteConfirmation = DeleteConfirmation.DELETE_REQUESTED) }
      }

      is HabitsAction.Editor.ConfirmDelete -> {
        val day = state.editorDay ?: return@reducer
        val existing = state.editorExisting ?: return@reducer
        val effect =
          when (state.deleteConfirmation) {
            // Marks may have reached the memo since it was opened: the use case deletes it only if nothing else is there.
            DeleteConfirmation.NOTHING_LEFT -> HabitsEffect.SaveDailyMarks(day.date, state.changedMarks(day), existing.name)
            DeleteConfirmation.DELETE_REQUESTED -> HabitsEffect.DeleteMemo(existing.name)
            null -> return@reducer
          }
        state { state.copy(isLoading = true) }
        command(effect)
      }

      is HabitsAction.Editor.CancelDelete -> {
        state { state.copy(deleteConfirmation = null) }
      }
    }
  }

private fun Memo.toDayWithConfig(config: List<HabitConfig>): ContributionDay? {
  val date = parseDailyDateFromContent(content) ?: return null
  val habitStatuses = buildHabitStatuses(content, config)
  val completedCount = habitStatuses.count { it.done }
  return ContributionDay(
    date = date,
    count = completedCount,
    totalHabits = config.size,
    completionRatio = if (config.isNotEmpty()) completedCount.toFloat() / config.size else 0f,
    habitStatuses = habitStatuses,
    dailyMemo = DailyMemo(name = name, content = content),
    inRange = true,
    isClickable = true,
  )
}

private fun HabitsState.changedMarks(day: ContributionDay): Map<HabitTag, IsSelected> {
  val openedSelections = buildHabitsEditorSelections(day, editorConfig)
  return editorSelections.filter { (tag, selected) -> selected != openedSelections[tag] }
}

internal fun HabitsState.clearEditor() =
  copy(
    editorDay = null,
    editorConfig = emptyList(),
    editorSelections = emptyMap(),
    editorExisting = null,
    editorError = null,
    deleteConfirmation = null,
  )
