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
import space.be1ski.vibits.core.strings.generated.msg_checkins_calc_failed
import space.be1ski.vibits.core.strings.generated.msg_data_load_failure
import space.be1ski.vibits.core.strings.generated.msg_key_unknown
import space.be1ski.vibits.core.strings.generated.msg_memo_delete_failed
import space.be1ski.vibits.core.strings.generated.msg_memo_save_failed
import space.be1ski.vibits.core.strings.generated.msg_other_data
import space.be1ski.vibits.core.strings.generated.msg_refreshing
import space.be1ski.vibits.core.strings.generated.msg_refused_changes
import space.be1ski.vibits.core.strings.generated.msg_refused_text_too_long
import space.be1ski.vibits.core.strings.generated.msg_server_failure
import space.be1ski.vibits.core.strings.generated.msg_showing_last_loaded_data
import space.be1ski.vibits.core.strings.generated.msg_storage_down
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.state.WriteFailure
import space.be1ski.vibits.feature.homescreen.presentation.StatusLine
import space.be1ski.vibits.feature.journal.domain.Held
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.held

@Composable
internal fun StatusLines(
  feedState: FeedState,
  statusLine: StatusLine,
  dispatchFeed: (FeedAction) -> Unit,
) {
  feedState.writeFailure?.let { Text(writeFailureText(it), color = MaterialTheme.colorScheme.error) }
  failureText(feedState)?.let { FailureLine(it, feedState.showsLastLoadedData) { dispatchFeed(FeedAction.Loading.Retry) } }
  if (feedState.held.isNotEmpty()) {
    HeldChangesLine(feedState.held) { dispatchFeed(FeedAction.Held.Open) }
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
private fun FailureLine(
  text: String,
  showsLastLoadedData: Boolean,
  onRetry: () -> Unit,
) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Column(modifier = Modifier.weight(1f)) {
      Text(text, color = MaterialTheme.colorScheme.error)
      if (showsLastLoadedData) {
        Text(
          stringResource(Res.string.msg_showing_last_loaded_data),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    TextButton(onClick = onRetry) { Text(stringResource(Res.string.action_retry)) }
  }
}

@Composable
private fun HeldChangesLine(
  held: List<Unsent>,
  onShow: () -> Unit,
) {
  val hasTooLong = held.any { (it.held() as? Held.Refused)?.code == "too_long" }
  Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag(AppShellTestTags.STATUS_HELD)) {
    Text(
      stringResource(if (hasTooLong) Res.string.msg_refused_text_too_long else Res.string.msg_refused_changes),
      color = MaterialTheme.colorScheme.error,
      modifier = Modifier.weight(1f),
    )
    TextButton(onClick = onShow) { Text(stringResource(Res.string.action_show)) }
  }
}

/** Why the last pass did not bring the data, null when it did or one is running. */
@Composable
internal fun failureText(feedState: FeedState): String? =
  when (val state = feedState.view.state) {
    SyncState.Idle, SyncState.Running -> null
    SyncState.NoConnection -> stringResource(Res.string.msg_server_failure)
    SyncState.Key -> stringResource(Res.string.msg_key_unknown)
    is SyncState.Storage -> stringResource(Res.string.msg_storage_down, state.reason)
    SyncState.OtherData -> stringResource(Res.string.msg_other_data, feedState.unsent.size)
    SyncState.Unreadable -> stringResource(Res.string.msg_data_load_failure)
  }
