package space.be1ski.vibits.feature.feed.presentation.view

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_clear
import space.be1ski.vibits.core.strings.generated.action_close
import space.be1ski.vibits.core.strings.generated.msg_logs_empty_hint
import space.be1ski.vibits.core.strings.generated.msg_no_logs
import space.be1ski.vibits.core.strings.generated.title_sync_logs
import space.be1ski.vibits.core.ui.LogViewer
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.journal.domain.JournalLogTags

private val journalTags = setOf(JournalLogTags.JOURNAL, JournalLogTags.API)

/** What the log of the app had about the journal and its requests when the dialog was opened. */
@Composable
fun SyncLogDialog(onDismiss: () -> Unit) {
  var entries by remember { mutableStateOf(Log.logs.filter { it.tag in journalTags }) }

  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.testTag(FeedTestTags.SYNC_LOG_DIALOG),
    title = { Text(stringResource(Res.string.title_sync_logs, entries.size)) },
    text = {
      LogViewer(
        logs = entries,
        emptyMessage = stringResource(Res.string.msg_no_logs),
        emptyHint = stringResource(Res.string.msg_logs_empty_hint),
      )
    },
    confirmButton = {
      TextButton(
        onClick = {
          Log.clear()
          entries = emptyList()
        },
      ) {
        Text(stringResource(Res.string.action_clear))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(Res.string.action_close))
      }
    },
  )
}
