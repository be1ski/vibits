package space.be1ski.vibits.feature.sync.domain.model

import space.be1ski.vibits.feature.memos.domain.model.Memo

/**
 * Result of a sync attempt.
 */
sealed interface SyncResult {
  /**
   * Every change was sent, or waits for the user: for the answer to a conflict or to a refusal.
   * @param memos the server memos with the unsent changes laid over them
   */
  data class Success(
    val memos: List<Memo>,
    val conflicts: List<SyncConflict>,
  ) : SyncResult

  /**
   * Sync failed due to an error.
   * @param memos the local memos after the failure, or null when the sync has not changed them, they cannot be read or
   * the online data was cleared during the sync
   * @param conflicts those found before the failure, or null when it came before the first change was looked at
   */
  data class Error(
    val message: String,
    val exception: Throwable?,
    val memos: List<Memo>?,
    val conflicts: List<SyncConflict>?,
  ) : SyncResult

  /** No credentials configured. */
  data object NoCredentials : SyncResult
}
