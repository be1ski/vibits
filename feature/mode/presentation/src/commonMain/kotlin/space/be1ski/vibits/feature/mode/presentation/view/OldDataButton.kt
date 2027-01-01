package space.be1ski.vibits.feature.mode.presentation.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_save_old_data
import space.be1ski.vibits.core.strings.generated.msg_export_failed
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState

/** The answer takes the place of the button, which moves down: below it nobody would see the answer in a low window. */
@Composable
internal fun OldDataButton(
  state: ModeSelectionState,
  onClick: () -> Unit,
) {
  Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Indent.xs)) {
    val answer = if (state.isOldDataFailed) stringResource(Res.string.msg_export_failed) else state.oldDataFile
    answer?.let {
      Text(
        text = it,
        style = MaterialTheme.typography.bodySmall,
        color = if (state.isOldDataFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
    }
    OutlinedButton(
      onClick = onClick,
      enabled = !state.isSavingOldData,
      modifier = Modifier.testTag(ModeSelectionTestTags.OLD_DATA_BUTTON),
    ) {
      Text(stringResource(Res.string.action_save_old_data), textAlign = TextAlign.Center)
    }
  }
}
