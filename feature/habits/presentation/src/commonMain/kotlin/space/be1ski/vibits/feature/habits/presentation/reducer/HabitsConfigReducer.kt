package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.domain.buildHabitsConfigContentFromList
import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.EditableHabit
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import kotlin.random.Random

internal val configReducer: Reducer<HabitsAction.Config, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.Config.OpenConfigDialog -> {
        val editableHabits =
          action.currentConfig.mapIndexed { index, config ->
            EditableHabit.fromHabitConfig(config, "habit_$index")
          }
        state {
          state.copy(
            showConfigDialog = true,
            editingHabits = editableHabits,
            editingConfigMemo = action.existingMemo,
            todayConfigMemo = action.todayConfigMemo,
          )
        }
      }

      is HabitsAction.Config.CloseConfigDialog -> {
        state {
          state.copy(showConfigDialog = false, editingHabits = emptyList(), editingConfigMemo = null, todayConfigMemo = null)
        }
      }

      is HabitsAction.Config.AddHabit -> {
        val newHabit = EditableHabit(id = "habit_${Random.nextLong()}", tag = "", label = "", color = DefaultHabitColor)
        state { state.copy(editingHabits = state.editingHabits + newHabit) }
      }

      is HabitsAction.Config.UpdateHabitLabel -> {
        state { state.copy(editingHabits = state.editingHabits.withUpdated(action.id) { it.copy(label = action.label) }) }
      }

      is HabitsAction.Config.UpdateHabitColor -> {
        state { state.copy(editingHabits = state.editingHabits.withUpdated(action.id) { it.copy(color = action.color) }) }
      }

      is HabitsAction.Config.DeleteHabit -> {
        state { state.copy(editingHabits = state.editingHabits.filter { it.id != action.id }) }
      }

      is HabitsAction.Config.SaveConfigDialog -> {
        val validHabits = state.editingHabits.toHabitsToSave()
        val existingMemo = state.editingConfigMemo
        if (existingMemo != null) {
          state {
            state.copy(showEditConfigWarning = true, pendingConfigEdit = validHabits, showConfigDialog = false)
          }
        } else {
          val content = buildHabitsConfigContentFromList(validHabits)
          state { state.copy(isLoading = true) }
          command(HabitsEffect.SaveConfig(content, state.todayConfigMemo))
        }
      }
    }
  }

/**
 * Existing habits keep their tags, and a new habit (blank tag) gets the tag of its name when no habit has it yet.
 * Otherwise it gets the first of `_2`, `_3` and so on that no habit has and no name in the list gives.
 */
private fun List<EditableHabit>.toHabitsToSave(): List<HabitConfig> {
  val habits = filter { it.label.isNotBlank() }
  val wantedTags = habits.map { it.toHabitConfig().tag }.toSet()
  val takenTags = habits.map { it.tag }.toMutableSet()
  return habits.map { habit ->
    val config = habit.toHabitConfig()
    if (habit.tag.isNotBlank() || takenTags.add(config.tag)) return@map config
    val numberedTags = generateSequence(2) { it + 1 }.map { "${config.tag}_$it" }
    config.copy(tag = numberedTags.first { it !in wantedTags && takenTags.add(it) })
  }
}

private inline fun List<EditableHabit>.withUpdated(
  id: String,
  update: (EditableHabit) -> EditableHabit,
): List<EditableHabit> = map { if (it.id == id) update(it) else it }
