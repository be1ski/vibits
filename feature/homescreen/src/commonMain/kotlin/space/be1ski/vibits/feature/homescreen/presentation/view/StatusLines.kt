package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_retry
import space.be1ski.vibits.core.strings.generated.action_show
import space.be1ski.vibits.core.strings.generated.format_server_failure_http
import space.be1ski.vibits.core.strings.generated.msg_checkins_calc_failed
import space.be1ski.vibits.core.strings.generated.msg_fill_all_fields
import space.be1ski.vibits.core.strings.generated.msg_memo_delete_failed
import space.be1ski.vibits.core.strings.generated.msg_memo_save_failed
import space.be1ski.vibits.core.strings.generated.msg_refreshing
import space.be1ski.vibits.core.strings.generated.msg_refused_changes
import space.be1ski.vibits.core.strings.generated.msg_refused_text_too_long
import space.be1ski.vibits.core.strings.generated.msg_server_failure
import space.be1ski.vibits.core.strings.generated.msg_showing_last_loaded_data
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.feature.homescreen.presentation.StatusLine
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.memos.presentation.state.WriteFailure
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus

@Composable
internal fun StatusLines(
  memosState: MemosState,
  statusLine: StatusLine,
  dispatchMemos: (MemosAction) -> Unit,
) {
  val errorText =
    memosState.writeFailure?.let { writeFailureText(it) }
      ?: if (memosState.credentialsMode && memosState.needsCredentials) stringResource(Res.string.msg_fill_all_fields) else null
  errorText?.let { Text(it, color = MaterialTheme.colorScheme.error) }
  memosState.serverFailure?.let {
    ServerFailureLine(it, memosState.showsLastLoadedData, !memosState.hasRequestInFlight) { dispatchMemos(MemosAction.Loading.Retry) }
  }
  // The queue outlives the online mode.
  if (!memosState.isOfflineMode && memosState.syncStatus.hasRefusedChanges) {
    RefusedChangesLine(memosState.syncStatus.refused) { dispatchMemos(MemosAction.Sync.ShowRefusedChanges) }
  }
  if (statusLine.calcFailed) {
    Text(
      stringResource(Res.string.msg_checkins_calc_failed),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.testTag(AppShellTestTags.STATUS_CALC_FAILED),
    )
  }
  if (statusLine.refreshing) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(Indent.xs),
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.testTag(AppShellTestTags.STATUS_REFRESHING),
    ) {
      CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
      Text(
        stringResource(Res.string.msg_refreshing),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun writeFailureText(writeFailure: WriteFailure): String =
  when (writeFailure) {
    WriteFailure.SAVE -> stringResource(Res.string.msg_memo_save_failed)
    WriteFailure.DELETE -> stringResource(Res.string.msg_memo_delete_failed)
  }

@Composable
private fun ServerFailureLine(
  serverFailure: ServerFailure,
  showsLastLoadedData: Boolean,
  retryEnabled: Boolean,
  onRetry: () -> Unit,
) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Column(modifier = Modifier.weight(1f)) {
      Text(serverFailureText(serverFailure), color = MaterialTheme.colorScheme.error)
      if (showsLastLoadedData) {
        Text(
          stringResource(Res.string.msg_showing_last_loaded_data),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    TextButton(onClick = onRetry, enabled = retryEnabled) { Text(stringResource(Res.string.action_retry)) }
  }
}

@Composable
private fun RefusedChangesLine(
  refused: List<SyncOperation>,
  onShow: () -> Unit,
) {
  val hasTooLong = refused.any { it.status == SyncOperationStatus.TOO_LONG }
  Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag(AppShellTestTags.STATUS_REFUSED)) {
    Text(
      stringResource(if (hasTooLong) Res.string.msg_refused_text_too_long else Res.string.msg_refused_changes),
      color = MaterialTheme.colorScheme.error,
      modifier = Modifier.weight(1f),
    )
    TextButton(onClick = onShow) { Text(stringResource(Res.string.action_show)) }
  }
}

@Composable
internal fun serverFailureText(serverFailure: ServerFailure): String =
  serverFailure.httpStatus?.let { stringResource(Res.string.format_server_failure_http, it) }
    ?: stringResource(Res.string.msg_server_failure)
