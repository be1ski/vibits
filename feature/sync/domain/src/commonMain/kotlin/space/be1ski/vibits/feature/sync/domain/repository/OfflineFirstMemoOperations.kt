package space.be1ski.vibits.feature.sync.domain.repository

import space.be1ski.vibits.feature.memos.domain.model.Memo

/**
 * Interface for offline-first memo operations.
 * A change is only queued for sync; reads lay the unsent changes over the cached server memos.
 */
interface OfflineFirstMemoOperations {
  /**
   * Queues a new memo for sync.
   * Returns a memo with a temporary name that will be replaced after sync.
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
   * Queues the deletion of a memo for sync. A memo with a temporary name is only removed locally.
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
   * Clears all online mode data (cache and pending operations).
   */
  suspend fun clearOnlineData()
}
