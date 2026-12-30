package space.be1ski.vibits.feature.habits.presentation.view.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.msg_memo_delete_failed
import space.be1ski.vibits.core.strings.generated.msg_save_failed
import space.be1ski.vibits.core.strings.generated.msg_select_habit
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.feature.habits.presentation.state.HabitsDialogError

@Composable
fun HabitsDialogErrorText(error: HabitsDialogError?) {
  val message =
    when (error) {
      HabitsDialogError.NOTHING_SELECTED -> Res.string.msg_select_habit
      HabitsDialogError.NOT_SAVED -> Res.string.msg_save_failed
      HabitsDialogError.NOT_DELETED -> Res.string.msg_memo_delete_failed
      null -> return
    }
  Text(
    stringResource(message),
    modifier = Modifier.padding(top = Indent.xs),
    color = MaterialTheme.colorScheme.error,
    style = MaterialTheme.typography.bodySmall,
  )
}
