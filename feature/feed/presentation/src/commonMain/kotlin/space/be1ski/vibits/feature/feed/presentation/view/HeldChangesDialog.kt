package space.be1ski.vibits.feature.feed.presentation.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_close
import space.be1ski.vibits.core.strings.generated.action_discard
import space.be1ski.vibits.core.strings.generated.action_discard_all
import space.be1ski.vibits.core.strings.generated.action_edit
import space.be1ski.vibits.core.strings.generated.action_keep_local
import space.be1ski.vibits.core.strings.generated.action_keep_server
import space.be1ski.vibits.core.strings.generated.action_send_again
import space.be1ski.vibits.core.strings.generated.msg_refused_changes_list
import space.be1ski.vibits.core.strings.generated.msg_sync_conflict
import space.be1ski.vibits.core.strings.generated.title_refused_changes
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.state.HeldAnswer
import space.be1ski.vibits.feature.feed.presentation.state.canDiscard
import space.be1ski.vibits.feature.feed.presentation.state.canDiscardAll
import space.be1ski.vibits.feature.feed.presentation.state.heldAnswers
import space.be1ski.vibits.feature.journal.domain.Held
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.held

/** What the server did not accept, each change with the reason and its answers. Shown while [FeedState.showHeldDialog] says so. */
@Composable
fun HeldChangesDialog(
  state: FeedState,
  dispatch: (FeedAction) -> Unit,
) {
  if (!state.showHeldDialog) return
  AlertDialog(
    onDismissRequest = { dispatch(FeedAction.Held.Close) },
    modifier = Modifier.testTag(FeedTestTags.HELD_CHANGES_DIALOG),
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
          state.held.forEach { entry ->
            key(entry.command.id) {
              HorizontalDivider()
              HeldChange(entry, state, dispatch)
            }
          }
        }
      }
    },
    confirmButton = {
      OutlinedButton(onClick = { dispatch(FeedAction.Held.DiscardAll) }, enabled = state.canDiscardAll()) {
        Text(stringResource(Res.string.action_discard_all))
      }
    },
    dismissButton = {
      TextButton(onClick = { dispatch(FeedAction.Held.Close) }) {
        Text(stringResource(Res.string.action_close))
      }
    },
  )
}

@Composable
internal fun HeldChange(
  entry: Unsent,
  state: FeedState,
  dispatch: (FeedAction) -> Unit,
) {
  val held = remember(entry) { entry.held() } ?: return
  val textThere = (held as? Held.ThoughtChanged)?.now
  Column(
    modifier = Modifier.testTag(FeedTestTags.HELD_CHANGE).semantics { isTraversalGroup = true },
    verticalArrangement = Arrangement.spacedBy(Indent.xs),
  ) {
    if (textThere != null) {
      // No text says which version is which: each has the button that keeps it right below
      ReasonText(stringResource(Res.string.msg_sync_conflict))
      HeldCommand(entry.command, state.journal.lists)
      AnswerButton(stringResource(Res.string.action_keep_local), entry, HeldAnswer.KEEP_MINE, state, dispatch)
      HeldText(textThere)
      AnswerButton(stringResource(Res.string.action_keep_server), entry, HeldAnswer.DISCARD, state, dispatch)
    } else {
      HeldCommand(entry.command, state.journal.lists)
      HeldReason(held, entry.command)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(Indent.xs)) {
        entry.heldAnswers().forEach { AnswerButton(nameOf(it), entry, it, state, dispatch) }
      }
    }
  }
}

@Composable
private fun nameOf(answer: HeldAnswer): String =
  when (answer) {
    HeldAnswer.KEEP_MINE -> stringResource(Res.string.action_keep_local)
    HeldAnswer.EDIT -> stringResource(Res.string.action_edit)
    HeldAnswer.SEND_AGAIN -> stringResource(Res.string.action_send_again)
    HeldAnswer.DISCARD -> stringResource(Res.string.action_discard)
  }

@Composable
private fun AnswerButton(
  name: String,
  entry: Unsent,
  answer: HeldAnswer,
  state: FeedState,
  dispatch: (FeedAction) -> Unit,
) {
  val id = entry.command.id
  OutlinedButton(
    onClick = {
      dispatch(
        when (answer) {
          HeldAnswer.KEEP_MINE -> FeedAction.Held.KeepMine(id)
          HeldAnswer.EDIT -> FeedAction.Held.Edit(id)
          HeldAnswer.SEND_AGAIN -> FeedAction.Held.SendAgain(id)
          HeldAnswer.DISCARD -> FeedAction.Held.Discard(id)
        },
      )
    },
    enabled = answer != HeldAnswer.DISCARD || state.canDiscard(entry),
  ) {
    Text(name)
  }
}
