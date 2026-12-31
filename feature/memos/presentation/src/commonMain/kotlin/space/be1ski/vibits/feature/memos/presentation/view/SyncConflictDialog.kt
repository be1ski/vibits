package space.be1ski.vibits.feature.memos.presentation.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_cancel
import space.be1ski.vibits.core.strings.generated.action_keep_local
import space.be1ski.vibits.core.strings.generated.action_keep_server
import space.be1ski.vibits.core.strings.generated.format_conflicts_detected
import space.be1ski.vibits.core.strings.generated.msg_sync_conflict
import space.be1ski.vibits.core.strings.generated.title_sync_conflict
import space.be1ski.vibits.core.ui.Indent

@Composable
fun SyncConflictDialog(
  conflictCount: Int,
  canAnswer: Boolean,
  onKeepLocal: () -> Unit,
  onKeepServer: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.testTag(FeedTestTags.SYNC_CONFLICT_DIALOG),
    title = {
      Text(
        text = stringResource(Res.string.title_sync_conflict),
        style = MaterialTheme.typography.headlineSmall,
      )
    },
    text = {
      Column {
        Text(
          text = stringResource(Res.string.msg_sync_conflict),
          style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(modifier = Modifier.height(Indent.s))
        Text(
          text = pluralStringResource(Res.plurals.format_conflicts_detected, conflictCount, conflictCount),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(Indent.s)) {
        OutlinedButton(onClick = onKeepServer, enabled = canAnswer) {
          Text(stringResource(Res.string.action_keep_server))
        }
        Button(onClick = onKeepLocal, enabled = canAnswer) {
          Text(stringResource(Res.string.action_keep_local))
        }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(Res.string.action_cancel))
      }
    },
  )
}
