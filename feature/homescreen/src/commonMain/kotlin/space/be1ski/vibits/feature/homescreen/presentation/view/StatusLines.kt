package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.msg_checkins_calc_failed
import space.be1ski.vibits.core.strings.generated.msg_refreshing
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.feature.homescreen.presentation.StatusLine

@Composable
internal fun StatusLines(
  errorText: String?,
  statusLine: StatusLine,
) {
  errorText?.let { Text(it, color = MaterialTheme.colorScheme.error) }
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
