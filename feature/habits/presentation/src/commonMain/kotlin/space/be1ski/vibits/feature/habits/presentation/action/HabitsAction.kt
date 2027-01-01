package space.be1ski.vibits.feature.habits.presentation.action

import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.core.elm.Action
import space.be1ski.vibits.feature.habits.domain.model.ActivityWeek
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.PrewarmResult
import space.be1ski.vibits.feature.habits.presentation.state.HabitsDialogError
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.journal.domain.Journal

sealed interface HabitsAction : Action {
  /**
   * Editor lifecycle and interactions.
   */
  sealed interface Editor : HabitsAction {
    data class OpenEditor(
      val day: ContributionDay,
      val config: List<HabitConfig>,
      val owner: String?,
    ) : Editor

    data object CloseEditor : Editor

    data class ToggleHabit(
      val tag: String,
      val checked: Boolean,
    ) : Editor

    data object ConfirmEditor : Editor
  }

  /**
   * Config dialog management.
   */
  sealed interface Config : HabitsAction {
    /** Opens [list], or without one the newest list of [journal]. */
    data class OpenConfigDialog(
      val journal: Journal,
      val owner: String?,
      val list: HabitList?,
    ) : Config

    data object CloseConfigDialog : Config

    data object AddHabit : Config

    data class UpdateHabitLabel(
      val rowId: String,
      val label: String,
    ) : Config

    data class UpdateHabitColor(
      val rowId: String,
      val color: HabitColor,
    ) : Config

    data class DeleteHabit(
      val rowId: String,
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
      val owner: String?,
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
   * One answer for each save, with the id of its effect.
   */
  sealed interface Response : HabitsAction {
    val saveId: Int

    data class Saved(
      override val saveId: Int,
    ) : Response

    data class NotSaved(
      override val saveId: Int,
      val error: HabitsDialogError,
    ) : Response
  }

  /**
   * Cache management.
   */
  sealed interface Cache : HabitsAction {
    data class RequestPrewarmAllRanges(
      val journal: Journal,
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
