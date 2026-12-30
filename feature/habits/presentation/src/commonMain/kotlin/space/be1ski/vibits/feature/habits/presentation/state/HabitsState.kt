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
  val editorError: EditorError? = null,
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
  val editingConfigMemo: Memo? = null,
  val todayConfigMemo: Memo? = null,
  val showDeleteConfigConfirm: Boolean = false,
  // Edit existing config warning
  val showEditConfigWarning: Boolean = false,
  val pendingConfigEdit: List<HabitConfig> = emptyList(),
  val pendingConfigMemo: Memo? = null,
  // Selection state
  val selectedWeek: ActivityWeek? = null,
  val selectedDate: LocalDate? = null,
  val activeSelectionId: String? = null,
  // Loading state
  val isLoading: Boolean = false,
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
}
