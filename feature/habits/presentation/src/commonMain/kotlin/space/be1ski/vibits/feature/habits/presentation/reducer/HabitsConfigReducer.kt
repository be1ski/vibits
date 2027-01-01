package space.be1ski.vibits.feature.habits.presentation.reducer

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.domain.dateIn
import space.be1ski.vibits.feature.habits.domain.formatHexColor
import space.be1ski.vibits.feature.habits.domain.habitIds
import space.be1ski.vibits.feature.habits.domain.isChangedAt
import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.habits.domain.newHabitId
import space.be1ski.vibits.feature.habits.domain.saveHabits
import space.be1ski.vibits.feature.habits.domain.singleLineLabel
import space.be1ski.vibits.feature.habits.domain.toHabitConfigs
import space.be1ski.vibits.feature.habits.domain.toMoment
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.EditableHabit
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.journal.domain.NewId
import kotlin.time.Clock

internal fun configReducer(
  newId: NewId,
  clock: Clock,
): Reducer<HabitsAction.Config, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.Config.OpenConfigDialog -> {
        state { state.closeDialogs().withOpenedConfig(action) }
      }

      is HabitsAction.Config.CloseConfigDialog -> {
        state { state.closeDialogs() }
      }

      is HabitsAction.Config.AddHabit -> {
        val newHabit = EditableHabit(rowId = newId(), id = null, label = "", color = DefaultHabitColor)
        state { state.withEditedHabits { it + newHabit } }
      }

      is HabitsAction.Config.UpdateHabitLabel -> {
        state { state.withEditedHabits { habits -> habits.withUpdated(action.rowId) { it.copy(label = action.label) } } }
      }

      is HabitsAction.Config.UpdateHabitColor -> {
        state { state.withEditedHabits { habits -> habits.withUpdated(action.rowId) { it.copy(color = action.color) } } }
      }

      is HabitsAction.Config.DeleteHabit -> {
        state { state.withEditedHabits { habits -> habits.filter { it.rowId != action.rowId } } }
      }

      is HabitsAction.Config.SaveConfigDialog -> {
        if (!state.isConfigDialogActive) return@reducer
        when {
          // Also for an unchanged list: "Create new config" makes a list of the past valid again.
          state.openedList != null -> {
            state { state.copy(showEditConfigWarning = true, replacedListDate = state.replacedListDate(clock)) }
          }
          state.habitsToSave() == state.openedHabits -> {
            state { state.closeDialogs() }
          }
          else -> {
            send(state.saveNow(newId, clock), dialog = state)
          }
        }
      }
    }
  }

private fun HabitsState.withOpenedConfig(action: HabitsAction.Config.OpenConfigDialog): HabitsState {
  val newest = action.journal.lists.lastOrNull()
  val shown = (action.list ?: newest)?.habits.orEmpty()
  val opened =
    copy(
      dialogOwner = action.owner,
      showConfigDialog = true,
      editingHabits =
        shown.toHabitConfigs().mapIndexed {
          index,
          habit,
          ->
          EditableHabit("habit_$index", habit.tag, habit.label, habit.color)
        },
      openedList = action.list,
      newestList = newest,
      // A list without a time, or one that a read has just taken away, is not in the journal.
      takenHabitIds = action.journal.habitIds() + shown.map { it.id },
    )
  return opened.copy(openedHabits = opened.habitsToSave())
}

private inline fun HabitsState.withEditedHabits(edit: (List<EditableHabit>) -> List<EditableHabit>): HabitsState =
  if (isConfigDialogActive) copy(editingHabits = edit(editingHabits)) else this

private inline fun List<EditableHabit>.withUpdated(
  rowId: String,
  update: (EditableHabit) -> EditableHabit,
): List<EditableHabit> = map { if (it.rowId == rowId) update(it) else it }

/** The date of the newest list when [saveNow] would change it. */
private fun HabitsState.replacedListDate(clock: Clock): LocalDate? =
  newestListDate()?.takeIf { newestList?.isChangedAt(clock.now().toMoment(), TimeZoneContext.System.currentTimeZone()) == true }

internal fun HabitsState.newestListDate(): LocalDate? = newestList?.since?.dateIn(TimeZoneContext.System.currentTimeZone())

/** Makes the habits of the dialog valid from now on. */
internal fun HabitsState.saveNow(
  newId: NewId,
  clock: Clock,
): PutHabitList = saveHabits(newestList, habitsToSave(), clock.now().toMoment(), TimeZoneContext.System.currentTimeZone(), newId)

/** A habit keeps its id, also when it is renamed. */
internal fun HabitsState.habitsToSave(): List<Habit> {
  val taken = takenHabitIds.toMutableSet()
  return editingHabits.map { it.copy(label = singleLineLabel(it.label)) }.filter { it.label.isNotEmpty() }.map { row ->
    Habit(id = row.id ?: newHabitId(row.label, taken).also(taken::add), label = row.label, color = formatHexColor(row.color))
  }
}
