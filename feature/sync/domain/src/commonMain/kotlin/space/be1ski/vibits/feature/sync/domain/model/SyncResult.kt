package space.be1ski.vibits.feature.sync.domain.model

import space.be1ski.vibits.feature.memos.domain.model.Memo

/**
 * Result of a sync attempt.
 */
sealed interface SyncResult {
  /** Sync completed successfully. */
  data class Success(
    val syncedMemos: List<Memo>,
  ) : SyncResult

  /**
   * Sync detected conflicts that need user resolution.
   * @param memos the server list with the unsent changes laid over it
   */
  data class Conflict(
    val conflicts: List<SyncConflict>,
    val memos: List<Memo>,
  ) : SyncResult

  /**
   * Sync failed due to an error.
   * @param memos the local memos after the failure, or null when the sync has not changed them, they cannot be read or
   * the online data was cleared during the sync
   */
  data class Error(
    val message: String,
    val exception: Throwable?,
    val memos: List<Memo>?,
  ) : SyncResult

  /** No credentials configured. */
  data object NoCredentials : SyncResult
}
