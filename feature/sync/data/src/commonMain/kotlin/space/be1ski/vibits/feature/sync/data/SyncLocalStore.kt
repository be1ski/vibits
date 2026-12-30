package space.be1ski.vibits.feature.sync.data

import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.sync.domain.SyncLogTags
import space.be1ski.vibits.feature.sync.domain.model.ConflictType
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.usecase.ApplyUnsentOperationsUseCase
import space.be1ski.vibits.feature.sync.domain.usecase.DetectSyncConflictsUseCase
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
      val queued = syncQueue.getAllOperations()
      val discarded =
        queued.filterIndexed { index, operation ->
          val isChosen = { other: SyncOperation -> other.isUnsent && other.id in ids && other.memoName == operation.memoName }
          when {
            // The chosen operation had already overridden the earlier ones of its memo.
            operation.isUnsent -> queued.drop(index).any(isChosen)
            // The choice settles the memo, and nothing else would clear a rejected operation.
            operation.isRejected -> queued.any(isChosen)
            else -> false
          }
        }
      discarded.forEach { syncQueue.removeOperation(it.id) }

      // The cached row of a rejected new note holds the text the user has just given up.
      val waitingNames = (queued - discarded.toSet()).filter { it.isUnsent }.memoNames()
      (discarded.filter { it.isRejectedCreate }.memoNames() - waitingNames).forEach { memoCache.deleteMemo(it) }
      Log.d(TAG, "Discarded ${discarded.size} operations")
    }

  /**
   * @param recreateMissing the "Keep local" choice: edited memos the server lacks are created again,
   * and the rejected operations of every conflicting memo go
   */
  suspend fun storeServerMemos(
    serverMemos: List<Memo>,
    recreateMissing: Boolean,
  ): LocalMemos =
    write {
      val cachedMemos = memoCache.readMemos()
      val serverNames = serverMemos.map { it.name }.toSet()
      val queued = syncQueue.getAllOperations()
      // A rejected new note that the server has did arrive: the answer was lost, and a retry was refused.
      val unsettled = queued.filterNot { it.isRejectedCreate && it.memoName in serverNames }
      val operations = if (recreateMissing) unsettled.withConflictsKeptLocal(cachedMemos, serverMemos) else unsettled

      val removed = queued - operations.toSet()
      removed.forEach { syncQueue.removeOperation(it.id) }
      (operations - queued.toSet()).forEach { syncQueue.addOperation(it) }

      // A rejected operation is not laid over the cache, so only its row shows a rejected new note.
      val keptNames = operations.filter { it.isUnsent || it.isRejectedCreate }.memoNames() - serverNames
      val memos = serverMemos + cachedMemos.filter { it.name in keptNames }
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
   * @param serverMemo the memo as the server has it now, null after a DELETE and when the server already had the memo of a CREATE
   */
  suspend fun completeOperation(
    operation: SyncOperation,
    serverMemo: Memo?,
  ) = write {
    val name = operation.memoName
    when {
      serverMemo != null -> memoCache.upsertMemo(serverMemo)
      name == null -> Unit
      operation.type == SyncOperationType.DELETE -> removeDeletedMemo(name)
      operation.type == SyncOperationType.CREATE -> storeMemoTheServerHad(name, operation)
    }
    syncQueue.updateStatus(operation.id, SyncOperationStatus.SYNCED)
  }

  private suspend fun removeDeletedMemo(name: String) {
    memoCache.deleteMemo(name)
    syncQueue.getAllOperations().filter { it.memoName == name && it.isRejected }.forEach { syncQueue.removeOperation(it.id) }
  }

  /**
   * An earlier request created the memo, its answer was lost. A cached row comes from the server list and can be newer than the sent text.
   */
  private suspend fun storeMemoTheServerHad(
    name: String,
    create: SyncOperation,
  ) {
    val content = create.content
    if (content != null && memoCache.readMemos().none { it.name == name }) {
      memoCache.upsertMemo(Memo(name = name, content = content, createTime = create.createdAt, updateTime = create.createdAt))
    }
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

private val SyncOperation.isRejected: Boolean get() = status == SyncOperationStatus.FAILED

private val SyncOperation.isRejectedCreate: Boolean get() = isRejected && type == SyncOperationType.CREATE

/**
 * A CREATE goes out before a later edit, which needs the memo on the server. A last DELETE leaves nothing to create.
 */
private fun SyncOperation.isOverriddenBy(laterOperations: List<SyncOperation>): Boolean {
  val laterOfMemo = laterOperations.filter { memoName != null && it.memoName == memoName }
  return if (type == SyncOperationType.CREATE) {
    laterOfMemo.lastOrNull()?.type == SyncOperationType.DELETE
  } else {
    laterOfMemo.any { it.type == SyncOperationType.DELETE || it.content != null }
  }
}

/**
 * A missing memo is created again under a new name: the server can still hold the old one, archived.
 * The new CREATE takes the create time of the view, so the memo keeps its date.
 */
private fun List<SyncOperation>.withConflictsKeptLocal(
  cachedMemos: List<Memo>,
  serverMemos: List<Memo>,
): List<SyncOperation> {
  val view = ApplyUnsentOperationsUseCase(cachedMemos, this)
  val conflicts = DetectSyncConflictsUseCase(filter { it.isUnsent }, view, serverMemos)
  val (missing, changed) = conflicts.partition { it.conflictType == ConflictType.DELETED_ON_SERVER }
  val missingNames = missing.map { it.operation }.memoNames()
  val changedNames = changed.map { it.operation }.memoNames()
  val creates =
    missing.mapNotNull { it.localMemo }.map { memo ->
      newOperation(SyncOperationType.CREATE, newMemoName(), memo.content, memo.createTime ?: Clock.System.now())
    }
  return filterNot { it.memoName in missingNames || (it.isRejected && it.memoName in changedNames) } + creates
}
