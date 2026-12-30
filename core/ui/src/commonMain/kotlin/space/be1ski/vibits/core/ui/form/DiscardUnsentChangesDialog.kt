package space.be1ski.vibits.core.ui.form

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_cancel
import space.be1ski.vibits.core.strings.generated.action_discard_and_switch
import space.be1ski.vibits.core.strings.generated.msg_discard_unsent_changes
import space.be1ski.vibits.core.strings.generated.title_discard_unsent_changes

/** Asks before the unsent changes of the previous account are lost for good. */
@Composable
fun DiscardUnsentChangesDialog(
  enabled: Boolean,
  onConfirm: () -> Unit,
  onCancel: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = { if (enabled) onCancel() },
    modifier = Modifier.testTag(DISCARD_UNSENT_CHANGES_TEST_TAG),
    title = { Text(stringResource(Res.string.title_discard_unsent_changes)) },
    text = {
      Text(
        text = stringResource(Res.string.msg_discard_unsent_changes),
        modifier = Modifier.verticalScroll(rememberScrollState()),
      )
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        enabled = enabled,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
          ),
      ) {
        Text(stringResource(Res.string.action_discard_and_switch))
      }
    },
    dismissButton = {
      TextButton(onClick = onCancel, enabled = enabled) {
        Text(stringResource(Res.string.action_cancel))
      }
    },
  )
}

const val DISCARD_UNSENT_CHANGES_TEST_TAG = "discard_unsent_changes_dialog"
