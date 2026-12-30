package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_cancel
import space.be1ski.vibits.core.strings.generated.action_create
import space.be1ski.vibits.core.strings.generated.action_save
import space.be1ski.vibits.core.strings.generated.hint_write_memo
import space.be1ski.vibits.core.strings.generated.msg_memo_save_failed
import space.be1ski.vibits.core.strings.generated.title_edit_memo
import space.be1ski.vibits.core.strings.generated.title_new_memo
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.ui.form.rememberFormField
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.MemosState

@Composable
internal fun MemoCreateDialog(
  state: MemosState,
  dispatch: (MemosAction) -> Unit,
) {
  if (!state.showCreateDialog) {
    return
  }
  MemoTextDialog(
    title = stringResource(Res.string.title_new_memo),
    placeholder = stringResource(Res.string.hint_write_memo),
    confirmLabel = stringResource(Res.string.action_create),
    openingId = state.createDialogOpeningId,
    initialText = state.createDialogContent,
    lastWriteAttemptId = state.lastWriteAttemptId,
    saving = state.createDialogSaving,
    failed = state.createDialogFailed,
    onTextChange = { dispatch(MemosAction.CreateDialog.UpdateCreateContent(it)) },
    onConfirm = { dispatch(MemosAction.CreateDialog.ConfirmCreateDialog) },
    onClose = { dispatch(MemosAction.CreateDialog.CloseCreateDialog) },
    onCancel = { dispatch(MemosAction.CreateDialog.DismissCreateDialog) },
  )
}

@Composable
internal fun MemoEditDialog(
  state: MemosState,
  dispatch: (MemosAction) -> Unit,
) {
  if (!state.showEditDialog) {
    return
  }
  MemoTextDialog(
    title = stringResource(Res.string.title_edit_memo),
    placeholder = null,
    confirmLabel = stringResource(Res.string.action_save),
    openingId = state.editDialogOpeningId,
    initialText = state.editDialogContent,
    lastWriteAttemptId = state.lastWriteAttemptId,
    saving = state.editDialogSaving,
    failed = state.editDialogFailed,
    onTextChange = { dispatch(MemosAction.EditDialog.UpdateEditContent(it)) },
    onConfirm = { dispatch(MemosAction.EditDialog.ConfirmEditDialog) },
    onClose = { dispatch(MemosAction.EditDialog.CloseEditDialog) },
    onCancel = { dispatch(MemosAction.EditDialog.DismissEditDialog) },
  )
}

/**
 * The dialog owns the text of one opening, because a typed letter reaches the state only after a round trip.
 * The state ignores text while it saves, so the field stops taking it in the call that confirms, before [saving]
 * comes back. The state sets [saving] together with a new [lastWriteAttemptId], which ends that lock.
 */
@Composable
private fun MemoTextDialog(
  title: String,
  placeholder: String?,
  confirmLabel: String,
  openingId: Int,
  initialText: String,
  lastWriteAttemptId: Int,
  saving: Boolean,
  failed: Boolean,
  onTextChange: (String) -> Unit,
  onConfirm: () -> Unit,
  onClose: () -> Unit,
  onCancel: () -> Unit,
) {
  var confirmed by remember(openingId, lastWriteAttemptId) { mutableStateOf(false) }
  val acceptsText = { !saving && !confirmed }
  val field = rememberFormField(key = openingId, initialText = initialText, acceptsText = acceptsText, onTextChange = onTextChange)
  AlertDialog(
    onDismissRequest = {
      field.flush()
      onClose()
    },
    title = { Text(title) },
    text = {
      Column {
        TextField(
          state = field.state,
          readOnly = !acceptsText(),
          placeholder = placeholder?.let { { Text(it) } },
          modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
          inputTransformation = field,
        )
        if (failed) {
          Spacer(Modifier.height(Indent.xs))
          Text(
            stringResource(Res.string.msg_memo_save_failed),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          field.flush()
          // The button may still be enabled from the last frame
          if (field.state.text.isNotBlank()) {
            confirmed = true
            // Undo bypasses the lock until the next frame, so nothing may be left to undo
            field.state.undoState.clearHistory()
            onConfirm()
          }
        },
        enabled = field.state.text.isNotBlank() && acceptsText(),
      ) {
        Text(confirmLabel)
      }
    },
    dismissButton = {
      TextButton(onClick = onCancel) {
        Text(stringResource(Res.string.action_cancel))
      }
    },
  )
}
