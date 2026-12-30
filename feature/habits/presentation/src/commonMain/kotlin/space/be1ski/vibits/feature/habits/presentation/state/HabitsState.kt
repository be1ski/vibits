package space.be1ski.vibits.feature.habits.presentation.state

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.ActivityWeek
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.normalizeHabitTag
import space.be1ski.vibits.feature.habits.domain.singleLineLabel
import space.be1ski.vibits.feature.memos.domain.model.Memo

/**
 * Editable habit entry for the config dialog.
 */
data class EditableHabit(
  val id: String,
  val tag: String,
  val label: String,
  val color: HabitColor,
) {
  fun toHabitConfig(): HabitConfig {
    val finalLabel = singleLineLabel(label)
    val finalTag = tag.ifBlank { normalizeHabitTag(finalLabel) }
    return HabitConfig(tag = finalTag, label = finalLabel, color = color)
  }

  companion object {
    fun fromHabitConfig(
      config: HabitConfig,
      id: String,
    ): EditableHabit =
      EditableHabit(
        id = id,
        tag = config.tag,
        label = config.label,
        color = config.color,
      )
  }
}

/**
 * Immutable state for the Habits feature.
 */
data class HabitsState(
  // Editor state
  val editorDay: ContributionDay? = null,
  val editorConfig: List<HabitConfig> = emptyList(),
  val editorSelections: Map<HabitTag, IsSelected> = emptyMap(),
  /** Habits that the open editor has sent: that save can have been stored, so they may no longer stand as at the opening. */
  val sentHabits: Set<HabitTag> = emptySet(),
  val memoToDelete: Memo? = null,
  // Delete confirmation
  val deleteConfirmation: DeleteConfirmation? = null,
  // Single habit toggle state
  val singleToggleDay: ContributionDay? = null,
  val singleToggleHabitTag: String? = null,
  val singleToggleHabitLabel: String? = null,
  val singleToggleConfig: List<HabitConfig> = emptyList(),
  // Config dialog state
  val showConfigDialog: Boolean = false,
  val editingHabits: List<EditableHabit> = emptyList(),
  /** What Save would have written at the opening. Null once the dialog has sent a save: that one can have been stored. */
  val openedHabits: List<HabitConfig>? = null,
  val editingConfigMemo: Memo? = null,
  val todayConfigMemo: Memo? = null,
  val showDeleteConfigConfirm: Boolean = false,
  // Edit existing config warning
  val showEditConfigWarning: Boolean = false,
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
  val isEditing: Boolean get() = memoToDelete != null
  val showSingleToggleConfirm: Boolean get() = singleToggleDay != null
  val isSingleToggleDone: Boolean get() = singleToggleDay?.habitStatuses.orEmpty().any { it.tag == singleToggleHabitTag && it.done }
  val isSaving: Boolean get() = runningSaveId != null

  /** The editor takes its own actions: no question lies over it, and nothing is being saved. */
  val isEditorActive: Boolean get() = isEditorOpen && deleteConfirmation == null && !isSaving

  /** The config dialog takes its own actions: neither of its questions lies over it, and nothing is being saved. */
  val isConfigDialogActive: Boolean get() = showConfigDialog && !showDeleteConfigConfirm && !showEditConfigWarning && !isSaving
}
