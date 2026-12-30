package space.be1ski.vibits.feature.memos.presentation.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_close
import space.be1ski.vibits.core.strings.generated.action_discard_all
import space.be1ski.vibits.core.strings.generated.action_send_again
import space.be1ski.vibits.core.strings.generated.format_habit_marks_for
import space.be1ski.vibits.core.strings.generated.hint_refused_day_too_long
import space.be1ski.vibits.core.strings.generated.hint_refused_leftover_delete
import space.be1ski.vibits.core.strings.generated.hint_refused_leftover_text
import space.be1ski.vibits.core.strings.generated.hint_refused_leftover_too_long
import space.be1ski.vibits.core.strings.generated.hint_refused_text_too_long
import space.be1ski.vibits.core.strings.generated.label_deleted_memo
import space.be1ski.vibits.core.strings.generated.msg_refused_changes_list
import space.be1ski.vibits.core.strings.generated.title_refused_changes
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.ui.date.rememberDateFormatter
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.dayMarks

@Composable
fun RefusedChangesDialog(
  refused: List<SyncOperation>,
  onSendAgain: () -> Unit,
  onDiscard: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.testTag(FeedTestTags.REFUSED_CHANGES_DIALOG),
    title = {
      Text(
        text = stringResource(Res.string.title_refused_changes),
        style = MaterialTheme.typography.headlineSmall,
      )
    },
    text = {
      Column {
        Text(
          text = stringResource(Res.string.msg_refused_changes_list),
          style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(modifier = Modifier.height(Indent.s))
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(Indent.s),
        ) {
          refused.forEach { operation ->
            HorizontalDivider()
            RefusedChange(operation)
          }
        }
      }
    },
    confirmButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(Indent.s)) {
        OutlinedButton(onClick = onDiscard) {
          Text(stringResource(Res.string.action_discard_all))
        }
        if (refused.any { !it.isLeftover }) {
          Button(onClick = onSendAgain) {
            Text(stringResource(Res.string.action_send_again))
          }
        }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(Res.string.action_close))
      }
    },
  )
}

@Composable
private fun RefusedChange(operation: SyncOperation) {
  Column(verticalArrangement = Arrangement.spacedBy(Indent.xs)) {
    when (operation.type) {
      SyncOperationType.CREATE, SyncOperationType.UPDATE -> operation.content?.let { MemoText(it) }
      SyncOperationType.DELETE -> {
        Text(stringResource(Res.string.label_deleted_memo), style = MaterialTheme.typography.titleSmall)
        operation.baseContent?.let { MemoText(it) }
      }
      SyncOperationType.MARKS -> {
        val date = operation.dayMarks()?.let { rememberDateFormatter().monthDayYear(it.date) }.orEmpty()
        Text(stringResource(Res.string.format_habit_marks_for, date), style = MaterialTheme.typography.titleSmall)
      }
    }
    operation.hint()?.let {
      Text(
        text = stringResource(it),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun MemoText(text: String) {
  SelectionContainer { Text(text, style = MaterialTheme.typography.bodyMedium) }
}

private fun SyncOperation.hint(): StringResource? {
  val isTooLong = status == SyncOperationStatus.TOO_LONG
  return when (type) {
    SyncOperationType.CREATE -> Res.string.hint_refused_text_too_long.takeIf { isTooLong }
    SyncOperationType.UPDATE ->
      when {
        isLeftover && isTooLong -> Res.string.hint_refused_leftover_too_long
        isLeftover -> Res.string.hint_refused_leftover_text
        isTooLong -> Res.string.hint_refused_text_too_long
        else -> null
      }
    SyncOperationType.DELETE -> Res.string.hint_refused_leftover_delete.takeIf { isLeftover }
    SyncOperationType.MARKS -> Res.string.hint_refused_day_too_long.takeIf { isTooLong }
  }
}
