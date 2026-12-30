package space.be1ski.vibits.feature.sync.data.internal

import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.sync.data.platform.LocalTransaction

/**
 * @property memoCache in memory, so putting the list back cannot fail
 */
internal class BrowserLocalTransaction(
  private val storage: UndoableStorage,
  private val memoCache: MemoCache,
) : LocalTransaction {
  /** The list is put back inside, before the subscribers of the queue are told: they can read both. */
  override suspend fun <R> invoke(block: suspend () -> R): R =
    storage.allOrNothing {
      val memosBefore = memoCache.readMemos()
      var isDone = false
      try {
        block().also { isDone = true }
      } finally {
        when {
          isDone -> Unit
          memosBefore == null -> memoCache.clear()
          else -> memoCache.replaceMemos(memosBefore)
        }
      }
    }
}
