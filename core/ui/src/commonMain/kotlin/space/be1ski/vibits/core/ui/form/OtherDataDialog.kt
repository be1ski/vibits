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
import space.be1ski.vibits.core.strings.generated.action_drop_copy
import space.be1ski.vibits.core.strings.generated.msg_other_data

/** Asks before this device loses what it holds of another account, [unsent] changes for good. */
@Composable
fun OtherDataDialog(
  unsent: Int,
  enabled: Boolean,
  onConfirm: () -> Unit,
  onCancel: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = { if (enabled) onCancel() },
    modifier = Modifier.testTag(OTHER_DATA_TEST_TAG),
    text = {
      Text(
        text = stringResource(Res.string.msg_other_data, unsent),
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
        Text(stringResource(Res.string.action_drop_copy))
      }
    },
    dismissButton = {
      TextButton(onClick = onCancel, enabled = enabled) {
        Text(stringResource(Res.string.action_cancel))
      }
    },
  )
}

const val OTHER_DATA_TEST_TAG = "other_data_dialog"
