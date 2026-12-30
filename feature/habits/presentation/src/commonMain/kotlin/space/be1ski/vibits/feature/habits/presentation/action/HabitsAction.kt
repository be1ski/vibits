package space.be1ski.vibits.feature.habits.presentation.action

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.Action
import space.be1ski.vibits.feature.habits.domain.model.ActivityWeek
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.model.PrewarmResult
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.memos.domain.model.Memo

sealed interface HabitsAction : Action {
  /**
   * Editor lifecycle and interactions.
   */
  sealed interface Editor : HabitsAction {
    /**
     * [memoToDelete] is the one memo the Delete button removes; the marks shown are those of the whole [day].
     */
    data class OpenEditor(
      val day: ContributionDay,
      val config: List<HabitConfig>,
      val memoToDelete: Memo?,
    ) : Editor

    data object CloseEditor : Editor

    data class ToggleHabit(
      val tag: String,
      val checked: Boolean,
    ) : Editor

    data object ConfirmEditor : Editor

    data object RequestDelete : Editor

    data object ConfirmDelete : Editor

    data object CancelDelete : Editor
  }

  /**
   * Config dialog management.
   */
  sealed interface Config : HabitsAction {
    /** [todayConfigMemo] is the memo that saving changes, null when today has none. An [existingMemo] was opened itself. */
    data class OpenConfigDialog(
      val currentConfig: List<HabitConfig>,
      val todayConfigMemo: Memo?,
      val existingMemo: Memo? = null,
    ) : Config

    data object CloseConfigDialog : Config

    data object AddHabit : Config

    data class UpdateHabitLabel(
      val id: String,
      val label: String,
    ) : Config

    data class UpdateHabitColor(
      val id: String,
      val color: HabitColor,
    ) : Config

    data class DeleteHabit(
      val id: String,
    ) : Config

    data object SaveConfigDialog : Config
  }

  /**
   * Edit config warning flow.
   */
  sealed interface ConfigWarning : HabitsAction {
    data object DismissEditConfigWarning : ConfigWarning

    data object ConfirmEditExistingConfig : ConfigWarning

    data object CreateNewConfigInstead : ConfigWarning
  }

  /**
   * Delete config confirmation.
   */
  sealed interface ConfigDelete : HabitsAction {
    data object RequestDeleteConfig : ConfigDelete

    data object ConfirmDeleteConfig : ConfigDelete

    data object CancelDeleteConfig : ConfigDelete
  }

  /**
   * Single habit toggle from matrix.
   */
  sealed interface SingleToggle : HabitsAction {
    data class RequestSingleHabitToggle(
      val day: ContributionDay,
      val habitTag: String,
      val habitLabel: String,
      val config: List<HabitConfig>,
    ) : SingleToggle

    data object ConfirmSingleHabitToggle : SingleToggle

    data object CancelSingleHabitToggle : SingleToggle
  }

  /**
   * Day/week selection.
   */
  sealed interface Selection : HabitsAction {
    data class SelectDay(
      val day: ContributionDay,
      val selectionId: String,
    ) : Selection

    data class SelectWeek(
      val week: ActivityWeek,
    ) : Selection

    data object ClearSelection : Selection
  }

  /**
   * API response handling.
   */
  sealed interface Response : HabitsAction {
    data class MemoCreated(
      val memo: Memo,
    ) : Response

    data class MemoUpdated(
      val memo: Memo,
    ) : Response

    data object MemoUnchanged : Response

    /**
     * One memo of the day is written, but [MemoOperationFailed] follows for the next one: the editor stays open to show it.
     */
    data object DayPartlySaved : Response

    /**
     * Nothing is written: saving [marks] would delete the memo of [date], so the user has to agree first.
     */
    data class DeleteNotConfirmed(
      val date: LocalDate,
      val marks: Map<HabitTag, IsSelected>,
    ) : Response

    data class MemoDeleted(
      val name: String,
    ) : Response

    data class MemoOperationFailed(
      val error: String,
    ) : Response
  }

  /**
   * Cache management.
   */
  sealed interface Cache : HabitsAction {
    data class RequestPrewarmAllRanges(
      val memos: List<Memo>,
      val inputs: PrewarmInputs,
    ) : Cache

    data class PrewarmSucceeded(
      val inputs: PrewarmInputs,
      val results: List<PrewarmResult>,
    ) : Cache

    data class PrewarmFailed(
      val inputs: PrewarmInputs,
    ) : Cache

    data object InvalidateAllCache : Cache
  }
}
