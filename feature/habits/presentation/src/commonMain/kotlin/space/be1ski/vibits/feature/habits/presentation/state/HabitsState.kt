package space.be1ski.vibits.feature.habits.presentation.state

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.feature.habits.domain.model.ActivityWeek
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected

/**
 * Editable habit entry for the config dialog.
 */
data class EditableHabit(
  /** Names the row: a new habit has no [id] yet. */
  val rowId: String,
  /** Null for a new habit, which gets the id of its name when it is saved. */
  val id: String?,
  val label: String,
  val color: HabitColor,
)

/**
 * Immutable state for the Habits feature.
 */
data class HabitsState(
  /** Whose journal the open dialog shows. Its changes go to no other one. */
  val dialogOwner: String? = null,
  // Editor state
  val editorDay: ContributionDay? = null,
  val editorConfig: List<HabitConfig> = emptyList(),
  val editorSelections: Map<HabitTag, IsSelected> = emptyMap(),
  /** Habits that the open editor has sent: that save can have been stored, so they may no longer stand as at the opening. */
  val sentHabits: Set<HabitTag> = emptySet(),
  // Single habit toggle state
  val singleToggleDay: ContributionDay? = null,
  val singleToggleHabitTag: String? = null,
  val singleToggleHabitLabel: String? = null,
  val singleToggleConfig: List<HabitConfig> = emptyList(),
  // Config dialog state
  val showConfigDialog: Boolean = false,
  val editingHabits: List<EditableHabit> = emptyList(),
  /** What Save would have sent at the opening. Null once the dialog has sent a save: that one can have been stored. */
  val openedHabits: List<Habit>? = null,
  /** The list that was opened itself, as it stood then. Null when the dialog shows the newest one to change what is valid now. */
  val openedList: HabitList? = null,
  /** The newest list at the opening, null when there was none. */
  val newestList: HabitList? = null,
  /** The ids that a new habit cannot get. */
  val takenHabitIds: Set<String> = emptySet(),
  val showDeleteConfigConfirm: Boolean = false,
  // Edit existing config warning
  val showEditConfigWarning: Boolean = false,
  /** The date of the newest list when a new config would take its place, as the question says then. */
  val replacedListDate: LocalDate? = null,
  // Save of the open dialog: the editor, the config dialog and the dialog of the matrix are modal, so one is open at a time
  val lastSaveId: Int = 0,
  /** Null when nothing is being saved, and after the dialog that saves was closed: the answer then touches no dialog. */
  val runningSaveId: Int? = null,
  val dialogError: HabitsDialogError? = null,
  // Selection state
  val selectedWeek: ActivityWeek? = null,
  val selectedDate: LocalDate? = null,
  val activeSelectionId: String? = null,
  // Cache state
  val activityDataCache: Map<ActivityCacheKey, CachedActivity> = emptyMap(),
  val isInitialLoading: Boolean = false,
  val lastStartedPrewarm: PrewarmInputs? = null,
  val lastFinishedPrewarm: PrewarmOutcome? = null,
  val lastSucceededPrewarmRevision: Int = 0,
) {
  val isEditorOpen: Boolean get() = editorDay != null
  val isEditing: Boolean get() = editorDay?.day != null
  val showSingleToggleConfirm: Boolean get() = singleToggleDay != null
  val isSingleToggleDone: Boolean get() = singleToggleDay?.habitStatuses.orEmpty().any { it.tag == singleToggleHabitTag && it.done }
  val isSaving: Boolean get() = runningSaveId != null

  val isEditorActive: Boolean get() = isEditorOpen && !isSaving

  /** The config dialog takes its own actions: neither of its questions lies over it, and nothing is being saved. */
  val isConfigDialogActive: Boolean get() = showConfigDialog && !showDeleteConfigConfirm && !showEditConfigWarning && !isSaving
}
