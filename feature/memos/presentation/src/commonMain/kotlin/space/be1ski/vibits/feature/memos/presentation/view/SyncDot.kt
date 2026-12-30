package space.be1ski.vibits.feature.memos.presentation.view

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
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus

private val DotSize = 10.dp

@Suppress("MagicNumber")
private object SyncColors {
  val Synced = Color(0xFF4CAF50) // Material Green 500
  val Syncing = Color(0xFF4CAF50) // Material Green 500 (animated)
  val Error = Color(0xFFF44336) // Material Red 500
  val Pending = Color(0xFFFF9800) // Material Orange 500
}

/**
 * Minimal sync status dot indicator inspired by Anytype.
 * Shows sync status with a simple colored dot:
 * - Green: synced
 * - Green (pulsing): syncing in progress
 * - Orange: pending operations
 * - Red: error
 */
@Composable
fun SyncDot(
  syncStatus: SyncStatus,
  isSyncing: Boolean,
  hasError: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state = dotState(syncStatus, isSyncing, hasError)
  val dotColor by animateColorAsState(
    targetValue = state.color,
    animationSpec = tween(durationMillis = 300),
  )

  val alpha =
    if (isSyncing) {
      val infiniteTransition = rememberInfiniteTransition()
      val animatedAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec =
          infiniteRepeatable(
            animation = tween(durationMillis = 800),
            repeatMode = RepeatMode.Reverse,
          ),
      )
      animatedAlpha
    } else {
      1f
    }

  Box(
    modifier =
      modifier
        .size(DotSize)
        .clip(CircleShape)
        .alpha(alpha)
        .background(dotColor)
        .semantics { contentDescription = state.name }
        .clickable(role = Role.Button, onClick = onClick),
  )
}

private data class DotState(
  val color: Color,
  val name: String,
)

@Composable
private fun dotState(
  syncStatus: SyncStatus,
  isSyncing: Boolean,
  hasError: Boolean,
): DotState =
  when {
    isSyncing -> DotState(SyncColors.Syncing, stringResource(Res.string.msg_syncing))
    hasError -> DotState(SyncColors.Error, stringResource(Res.string.label_sync_failed))
    syncStatus.hasPendingOperations ->
      DotState(
        SyncColors.Pending,
        pluralStringResource(Res.plurals.format_pending_sync, syncStatus.pendingCount, syncStatus.pendingCount),
      )
    else -> DotState(SyncColors.Synced, stringResource(Res.string.label_synced))
  }
