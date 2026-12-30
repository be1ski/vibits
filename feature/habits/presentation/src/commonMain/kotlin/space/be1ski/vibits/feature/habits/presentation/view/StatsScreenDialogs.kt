package space.be1ski.vibits.feature.habits.presentation.view
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_cancel
import space.be1ski.vibits.core.strings.generated.action_update
import space.be1ski.vibits.core.strings.generated.msg_mark_done_confirm
import space.be1ski.vibits.core.strings.generated.msg_mark_not_done_confirm
import space.be1ski.vibits.core.strings.generated.title_mark_done
import space.be1ski.vibits.core.strings.generated.title_mark_not_done
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.view.components.HabitsDialogErrorText
import space.be1ski.vibits.feature.habits.presentation.view.components.localizedLabel

@Composable
internal fun SingleHabitToggleDialog(
  derived: StatsScreenDerivedState,
  dispatch: (HabitsAction) -> Unit,
) {
  val habitsState = derived.habitsState
  val day = habitsState.singleToggleDay
  val habitTag = habitsState.singleToggleHabitTag
  if (!habitsState.showSingleToggleConfirm || day == null || habitTag == null) return

  val demoMode = derived.state.demoMode
  val habitLabel = habitsState.singleToggleHabitLabel.orEmpty()
  val habitConfig = habitsState.singleToggleConfig.firstOrNull { it.tag == habitTag }
  val displayLabel = habitConfig?.localizedLabel(demoMode) ?: habitLabel

  val isDone = habitsState.isSingleToggleDone
  val titleRes = if (isDone) Res.string.title_mark_not_done else Res.string.title_mark_done
  val messageRes = if (isDone) Res.string.msg_mark_not_done_confirm else Res.string.msg_mark_done_confirm

  AlertDialog(
    onDismissRequest = { dispatch(HabitsAction.SingleToggle.CancelSingleHabitToggle) },
    modifier = Modifier.testTag(StatsTestTags.SINGLE_TOGGLE_DIALOG),
    title = { Text(stringResource(titleRes)) },
    text = {
      Column {
        Text(
          stringResource(messageRes, displayLabel, derived.dateFormatter.monthDayYear(day.date)),
          modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
        )
        HabitsDialogErrorText(habitsState.dialogError)
      }
    },
    confirmButton = {
      Button(onClick = { dispatch(HabitsAction.SingleToggle.ConfirmSingleHabitToggle) }, enabled = !habitsState.isSaving) {
        Text(stringResource(Res.string.action_update))
      }
    },
    dismissButton = {
      TextButton(onClick = { dispatch(HabitsAction.SingleToggle.CancelSingleHabitToggle) }) {
        Text(stringResource(Res.string.action_cancel))
      }
    },
  )
}
