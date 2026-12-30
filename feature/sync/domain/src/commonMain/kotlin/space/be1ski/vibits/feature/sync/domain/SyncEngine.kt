package space.be1ski.vibits.feature.sync.domain

import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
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

  /**
   * Stores the answer to refused changes, then syncs. The answer stays stored when the sync fails.
   * @param shown the refused operations as the user has seen them; one that is gone or has changed since is left alone
   */
  suspend fun answerRefused(
    shown: List<SyncOperation>,
    choice: RefusalChoice,
  ): SyncResult
}
