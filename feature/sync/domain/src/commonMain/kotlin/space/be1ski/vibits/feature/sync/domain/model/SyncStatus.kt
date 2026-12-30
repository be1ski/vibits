package space.be1ski.vibits.feature.sync.domain.model

import kotlin.time.Instant

/**
 * Current sync status for the app.
 * @property refused the operations the server has refused, in queue order; they wait for the user
 */
data class SyncStatus(
  val pendingCount: Int = 0,
  val refused: List<SyncOperation> = emptyList(),
  val lastSyncTime: Instant? = null,
  val isSyncing: Boolean = false,
  val hasConflict: Boolean = false,
) {
  val hasPendingOperations: Boolean get() = pendingCount > 0
  val hasRefusedChanges: Boolean get() = refused.isNotEmpty()
  val needsSync: Boolean get() = hasPendingOperations || hasRefusedChanges
}
