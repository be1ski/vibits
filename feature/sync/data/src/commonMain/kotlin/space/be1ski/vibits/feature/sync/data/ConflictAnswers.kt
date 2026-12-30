package space.be1ski.vibits.feature.sync.data

import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.sync.domain.SyncLogTags
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository

private const val TAG = SyncLogTags.OFFLINE_FIRST_MEMOS

/**
 * Stores the answers of the user to conflicts, inside the write of [SyncLocalStore].
 * An answer counts for the changes of its question. Later changes of the memo and marks stay in the queue.
 */
internal class ConflictAnswers(
  private val memoCache: MemoCache,
  private val syncQueue: SyncQueueRepository,
  private val localWrites: LocalWrites,
) {
  suspend fun store(
    conflicts: List<SyncConflict>,
    choice: ConflictChoice,
  ) = conflicts.forEach { conflict ->
    val asked = conflict.operation
    val name = asked.memoName ?: return@forEach
    // A sync that already ran brings an answered question back: its operation is sent or creates another memo by now.
    val operation =
      syncQueue.getAllOperations().find { it.isUnsent && it.id == asked.id && it.type == asked.type && it.memoName == name }
        ?: return@forEach
    when (choice) {
      ConflictChoice.KEEP_LOCAL -> keepLocal(operation, conflict, name)
      ConflictChoice.KEEP_SERVER -> keepServer(conflict, name)
    }
    Log.d(TAG, "Stored ${choice.name} for $name")
  }

  private suspend fun keepLocal(
    operation: SyncOperation,
    conflict: SyncConflict,
    name: String,
  ) {
    // It goes in place of the refused changes it was made on.
    val earlier = syncQueue.getAllOperations().takeWhile { it.id != operation.id }
    earlier.filter { it.id in conflict.operationIds }.forEach { syncQueue.removeOperation(it.id) }
    val serverMemo = conflict.serverMemo
    if (serverMemo != null) {
      syncQueue.addOperation(operation.copy(baseContent = serverMemo.content))
    } else {
      val createdAt = conflict.localMemo?.createTime ?: operation.createdAt
      syncQueue.addOperation(operation.copy(type = SyncOperationType.CREATE, baseContent = null, createdAt = createdAt))
      // The server can still hold the old name, archived.
      renameMemo(name, newMemoName(), memoCache, syncQueue, localWrites)
    }
  }

  private suspend fun keepServer(
    conflict: SyncConflict,
    name: String,
  ) {
    conflict.operationIds.forEach { syncQueue.removeOperation(it) }
    if (conflict.serverMemo == null) memoCache.deleteUnlessChangeWaits(name, syncQueue.getAllOperations())
  }
}
