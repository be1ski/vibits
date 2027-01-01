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
          state.closeDialogs().copy(
            showConfigDialog = true,
            editingHabits = editableHabits,
            openedHabits = editableHabits.toHabitsToSave(),
            editingConfigMemo = action.existingMemo,
            todayConfigMemo = action.todayConfigMemo,
          )
        }
      }

      is HabitsAction.Config.CloseConfigDialog -> {
        state { state.closeDialogs() }
      }

      is HabitsAction.Config.AddHabit -> {
        val newHabit = EditableHabit(id = "habit_${Random.nextLong()}", tag = null, label = "", color = DefaultHabitColor)
        state { state.withEditedHabits { it + newHabit } }
      }

      is HabitsAction.Config.UpdateHabitLabel -> {
        state { state.withEditedHabits { habits -> habits.withUpdated(action.id) { it.copy(label = action.label) } } }
      }

      is HabitsAction.Config.UpdateHabitColor -> {
        state { state.withEditedHabits { habits -> habits.withUpdated(action.id) { it.copy(color = action.color) } } }
      }

      is HabitsAction.Config.DeleteHabit -> {
        state { state.withEditedHabits { habits -> habits.filter { it.id != action.id } } }
      }

      is HabitsAction.Config.SaveConfigDialog -> {
        if (!state.isConfigDialogActive) return@reducer
        when {
          // Also for an unchanged list: "Create new config" makes a list of the past valid again.
          state.editingConfigMemo != null -> {
            state { state.copy(showEditConfigWarning = true) }
          }
          // Nothing to save, and a write would replace a newer list that was stored after the opening.
          state.editingHabits.toHabitsToSave() == state.openedHabits -> {
            state { state.closeDialogs() }
          }
          else -> {
            val saveId = state.lastSaveId + 1
            state { state.withRunningSave(saveId).copy(openedHabits = null) }
            command(HabitsEffect.SaveConfig(state.configContent(), state.todayConfigMemo, saveId))
          }
        }
      }
    }
  }

internal fun HabitsState.configContent(): String =
  buildHabitsConfigContentFromList(editingHabits.toHabitsToSave().map { it.copy(tag = habitTagOf(it.tag)) })

private inline fun HabitsState.withEditedHabits(edit: (List<EditableHabit>) -> List<EditableHabit>): HabitsState =
  if (isConfigDialogActive) copy(editingHabits = edit(editingHabits)) else this

/**
 * Existing habits keep their tags, and a new habit (no tag yet) gets the tag of its name when no habit has it yet.
 * Otherwise it gets the first of `_2`, `_3` and so on that no habit has and no name in the list gives.
 */
private fun List<EditableHabit>.toHabitsToSave(): List<HabitConfig> {
  val habits = filter { it.label.isNotBlank() }
  val wantedTags = habits.map { it.toHabitConfig().tag }.toSet()
  val takenTags = habits.mapNotNull { it.tag }.toMutableSet()
  return habits.map { habit ->
    val config = habit.toHabitConfig()
    if (habit.tag != null || takenTags.add(config.tag)) return@map config
    val numberedTags = generateSequence(2) { it + 1 }.map { "${config.tag}_$it" }
    config.copy(tag = numberedTags.first { it !in wantedTags && takenTags.add(it) })
  }
}

private inline fun List<EditableHabit>.withUpdated(
  id: String,
  update: (EditableHabit) -> EditableHabit,
): List<EditableHabit> = map { if (it.id == id) update(it) else it }
