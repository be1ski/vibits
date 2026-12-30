package space.be1ski.vibits.feature.sync.data

import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.sync.domain.SyncLogTags
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository

private const val TAG = SyncLogTags.OFFLINE_FIRST_MEMOS

/** Stores the answer of the user to refused changes, inside the write of [SyncLocalStore]. */
internal class RefusalAnswers(
  private val memoCache: MemoCache,
  private val syncQueue: SyncQueueRepository,
) {
  suspend fun store(
    shown: List<SyncOperation>,
    choice: RefusalChoice,
  ) {
    // The queue can have changed since they were shown: the answer is about what the user has seen.
    val answered = syncQueue.getAllOperations().filter { it in shown }
    when (choice) {
      RefusalChoice.SEND_AGAIN -> sendAgain(answered)
      RefusalChoice.DISCARD -> discard(answered)
    }
    Log.d(TAG, "Stored ${choice.name} for ${answered.size} of ${shown.size} refused operations")
  }

  private suspend fun sendAgain(answered: List<SyncOperation>) =
    answered.filterNot { it.isLeftover }.forEach { syncQueue.updateStatus(it.id, SyncOperationStatus.PENDING) }

  private suspend fun discard(answered: List<SyncOperation>) {
    answered.forEach { syncQueue.removeOperation(it.id) }
    val left = syncQueue.getAllOperations()
    // The server had their memos and has deleted them: such a row is there for the date only.
    val rowsWithoutText =
      memoCache
        .readMemos()
        .orEmpty()
        .filter { it.content.isEmpty() }
        .map { it.name }
    answered
      .filter { it.type == SyncOperationType.CREATE || it.memoName in rowsWithoutText }
      .mapNotNull { it.memoName }
      .forEach { memoCache.deleteUnlessChangeWaits(it, left) }
  }
}
