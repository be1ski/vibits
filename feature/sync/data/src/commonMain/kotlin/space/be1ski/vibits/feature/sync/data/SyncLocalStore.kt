package space.be1ski.vibits.feature.sync.data

import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.sync.domain.SyncLogTags
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.TempMemoName
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.usecase.ApplyUnsentOperationsUseCase
import kotlin.time.Clock

private const val TAG = SyncLogTags.OFFLINE_FIRST_MEMOS

/**
 * @property memos the stored server list with the unsent operations laid over it
 */
internal data class LocalMemos(
  val memos: List<Memo>,
  val pendingOperations: List<SyncOperation>,
)

/**
 * What one sync does with the cache and the queue. The app's side of them is [OfflineFirstMemosRepository].
 * Every function throws when the online data has been cleared since the sync read [generation].
 */
internal class SyncLocalStore(
  private val memoCache: MemoCache,
  private val syncQueue: SyncQueueRepository,
  private val localWrites: LocalWrites,
  private val generation: Int,
) {
  /**
   * For a list request and a read of the memos after a failure, which no other function of this class guards.
   */
  suspend fun ensureNotCleared() = localWrites.withGeneration(generation) {}

  /**
   * The "Keep server" choice. Called before the server is asked: the conflict has already stored the server list,
   * so a change made during the request builds on the version the user chose, not on the text they dropped.
   */
  suspend fun discardOperations(ids: Set<String>) =
    write {
      val unsent = syncQueue.getAllOperations().filter { it.isUnsent }
      val discarded =
        unsent.filterIndexed { index, operation ->
          // The chosen operation had already overridden the earlier UPDATEs and DELETEs of its memo.
          // An earlier CREATE stays, without it the whole new memo would be lost.
          val isOverridden =
            operation.type != SyncOperationType.CREATE &&
              unsent.drop(index + 1).any { it.id in ids && it.memoName == operation.memoName }
          operation.id in ids || isOverridden
        }
      discarded.forEach { syncQueue.removeOperation(it.id) }

      val resolvedNames = discarded.memoNames() - (unsent - discarded.toSet()).memoNames()
      resolvedNames.filter { TempMemoName.isTemporary(it) }.forEach { memoCache.deleteMemo(it) }
      Log.d(TAG, "Discarded ${discarded.size} operations")
    }

  /**
   * @param recreateMissing the "Keep local" choice: edited memos the server lacks are created again
   */
  suspend fun storeServerMemos(
    serverMemos: List<Memo>,
    recreateMissing: Boolean,
  ): LocalMemos =
    write {
      val cachedMemos = memoCache.readMemos()
      val serverNames = serverMemos.map { it.name }.toSet()
      val queued = syncQueue.getAllOperations()
      val operations = if (recreateMissing) queued.withMissingMemosRecreated(cachedMemos, serverNames) else queued

      val removed = queued - operations.toSet()
      removed.forEach { syncQueue.removeOperation(it.id) }
      (operations - queued.toSet()).forEach { syncQueue.addOperation(it) }

      val unsentNames = operations.filter { it.isUnsent }.memoNames()
      val resolvedNames = removed.memoNames()
      val memos =
        serverMemos +
          cachedMemos.filter { memo ->
            // A temporary row without an operation may hold text the server never got.
            val mayBeUnsent = TempMemoName.isTemporary(memo.name) && memo.name !in resolvedNames
            memo.name !in serverNames && (memo.name in unsentNames || mayBeUnsent)
          }
      memoCache.replaceMemos(memos)
      Log.d(TAG, "Stored ${serverMemos.size} server memos, kept ${memos.size - serverMemos.size}, dropped ${removed.size} operations")

      LocalMemos(
        memos = ApplyUnsentOperationsUseCase(memos, operations),
        pendingOperations = operations.filter { it.status == SyncOperationStatus.PENDING },
      )
    }

  /**
   * Takes an operation for sending. The queue can have changed since the sync read it.
   * @return the operation as it is now, or null when there is nothing to send: it was removed, or a later one overrides it
   */
  suspend fun claimOperation(id: String): SyncOperation? =
    write {
      val unsent = syncQueue.getAllOperations().filter { it.isUnsent }
      val index = unsent.indexOfFirst { it.id == id }
      val operation = unsent.getOrNull(index)
      when {
        operation == null -> null
        operation.isOverriddenBy(unsent.drop(index + 1)) -> {
          syncQueue.removeOperation(id)
          null
        }
        else -> {
          syncQueue.updateStatus(id, SyncOperationStatus.IN_PROGRESS)
          operation.copy(status = SyncOperationStatus.IN_PROGRESS)
        }
      }
    }

  /**
   * Stores what the server accepted.
   * @param serverMemo the memo as the server has it now, null after a DELETE
   */
  suspend fun completeOperation(
    operation: SyncOperation,
    serverMemo: Memo?,
  ) = write {
    operation.memoName?.takeIf { it != serverMemo?.name }?.let { memoCache.deleteMemo(it) }
    serverMemo?.let { memoCache.upsertMemo(it) }
    syncQueue.updateStatus(operation.id, SyncOperationStatus.SYNCED)
  }

  /**
   * Keeps the memo as the user sees it, because a FAILED operation no longer counts as unsent.
   */
  suspend fun rejectOperation(operation: SyncOperation) =
    write {
      operation.memoName?.let { name ->
        val memo = ApplyUnsentOperationsUseCase(memoCache.readMemos(), syncQueue.getAllOperations()).find { it.name == name }
        if (memo != null) memoCache.upsertMemo(memo) else memoCache.deleteMemo(name)
      }
      syncQueue.updateStatus(operation.id, SyncOperationStatus.FAILED)
    }

  private suspend fun <R> write(block: suspend () -> R): R = localWrites.inGeneration(generation, block)
}

private fun List<SyncOperation>.memoNames(): Set<String> = mapNotNull { it.memoName }.toSet()

private fun SyncOperation.isOverriddenBy(laterOperations: List<SyncOperation>): Boolean =
  type != SyncOperationType.CREATE &&
    memoName != null &&
    laterOperations.any { it.memoName == memoName && (it.type == SyncOperationType.DELETE || it.content != null) }

/**
 * The new CREATE takes the create time of the view, so the card keeps its date for as long as the CREATE waits.
 */
private fun List<SyncOperation>.withMissingMemosRecreated(
  cachedMemos: List<Memo>,
  serverNames: Set<String>,
): List<SyncOperation> {
  val missingNames = filter { it.isUnsent && it.type == SyncOperationType.UPDATE }.memoNames() - serverNames
  val view = ApplyUnsentOperationsUseCase(cachedMemos, this).associateBy { it.name }
  val creates =
    missingNames.mapNotNull { view[it] }.map { memo ->
      newOperation(SyncOperationType.CREATE, TempMemoName.generate(), memo.content, memo.createTime ?: Clock.System.now())
    }
  return filterNot { it.isUnsent && it.memoName in missingNames } + creates
}
