package space.be1ski.vibits.feature.sync.domain.repository

import space.be1ski.vibits.feature.memos.domain.model.Memo

/**
 * Interface for offline-first memo operations.
 * A change is only queued for sync; reads lay the unsent changes over the cached server memos.
 */
interface OfflineFirstMemoOperations {
  /**
   * Queues a new memo for sync.
   * Returns the memo with its final name.
   */
  suspend fun createMemoLocally(content: String): Memo

  /**
   * Queues a new text of a memo for sync.
   * Returns the memo as [getCachedMemos] has it with this change.
   */
  suspend fun updateMemoLocally(
    name: String,
    content: String,
  ): Memo

  /**
   * Queues the deletion of a memo for sync.
   */
  suspend fun deleteMemoLocally(name: String)

  /**
   * Returns the cached server memos with the unsent changes laid over them.
   */
  suspend fun getCachedMemos(): List<Memo>

  /**
   * Rejected changes count too: they still hold the user's text.
   * Waits for a local write in progress, whose change is not in the queue yet.
   */
  suspend fun hasUnsentChanges(): Boolean

  /**
   * Clears all online mode data (cache and pending operations). A running sync ends with an error and stores nothing.
   * @param afterwards stores the credentials the empty data belongs to. No sync starts between the clearing and its end.
   * It does not run when the clearing fails; when it fails itself, the data is cleared and the caller gets its exception.
   */
  suspend fun clearOnlineData(afterwards: () -> Unit)

  /**
   * Clears the online data unless there are unsent changes, as [hasUnsentChanges] counts them.
   * No local write comes between the look at them and the clearing.
   * @param afterwards as in [clearOnlineData]; it does not run when the data stays
   * @return whether the data was cleared
   */
  suspend fun clearOnlineDataIfSent(afterwards: () -> Unit): Boolean
}
