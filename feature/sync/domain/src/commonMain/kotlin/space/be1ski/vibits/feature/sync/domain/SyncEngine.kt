package space.be1ski.vibits.feature.sync.domain

import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncResult

interface SyncEngine {
  val isSyncing: Boolean

  suspend fun performSync(): SyncResult

  /**
   * Stores the answer to the conflicts the user has seen, then syncs. The answer stays stored when the sync fails.
   */
  suspend fun resolveConflicts(
    conflicts: List<SyncConflict>,
    choice: ConflictChoice,
  ): SyncResult
}
