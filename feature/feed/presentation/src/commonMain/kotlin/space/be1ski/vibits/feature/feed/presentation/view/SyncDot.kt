package space.be1ski.vibits.feature.feed.presentation.view

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.format_pending_sync
import space.be1ski.vibits.core.strings.generated.label_sync_failed
import space.be1ski.vibits.core.strings.generated.label_synced
import space.be1ski.vibits.core.strings.generated.msg_syncing
import space.be1ski.vibits.core.strings.generated.title_refused_changes
import space.be1ski.vibits.feature.feed.presentation.state.FeedState

private val DotSize = 10.dp
private const val GREEN = 0xFF4CAF50
private const val RED = 0xFFF44336
private const val ORANGE = 0xFFFF9800

/** Green when everything is sent, pulsing while a pass runs, orange while changes wait, red after a failure or with held changes. */
@Composable
fun SyncDot(
  state: FeedState,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val (targetColor, name) = lookOf(state)
  val color by animateColorAsState(targetValue = targetColor, animationSpec = tween(durationMillis = 300))
  Box(
    modifier =
      modifier
        .size(DotSize)
        .clip(CircleShape)
        .alpha(if (state.isPassRunning) pulse() else 1f)
        .background(color)
        .semantics { contentDescription = name }
        .clickable(role = Role.Button, onClick = onClick),
  )
}

@Composable
private fun pulse(): Float {
  val alpha by rememberInfiniteTransition().animateFloat(
    initialValue = 1f,
    targetValue = 0.3f,
    animationSpec = infiniteRepeatable(animation = tween(durationMillis = 800), repeatMode = RepeatMode.Reverse),
  )
  return alpha
}

@Composable
private fun lookOf(state: FeedState): Pair<Color, String> {
  val held = state.held.size
  val heldText = if (held > 0) "${stringResource(Res.string.title_refused_changes)}: $held" else null
  val waitingText =
    if (state.waiting > 0) pluralStringResource(Res.plurals.format_pending_sync, state.waiting, state.waiting) else null
  return when {
    state.isPassRunning -> Color(GREEN) to stringResource(Res.string.msg_syncing)
    state.hasSyncError ->
      Color(RED) to listOfNotNull(stringResource(Res.string.label_sync_failed), heldText, waitingText).joinToString(", ")
    waitingText != null -> Color(ORANGE) to waitingText
    else -> Color(GREEN) to stringResource(Res.string.label_synced)
  }
}
