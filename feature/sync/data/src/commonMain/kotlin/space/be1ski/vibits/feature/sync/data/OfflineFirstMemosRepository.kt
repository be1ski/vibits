package space.be1ski.vibits.feature.sync.data

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.sync.domain.SyncLogTags
import space.be1ski.vibits.feature.sync.domain.model.OperationId
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.TempMemoName
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.usecase.ApplyUnsentOperationsUseCase
import kotlin.time.Clock
import kotlin.time.Instant

private const val TAG = SyncLogTags.OFFLINE_FIRST_MEMOS

/**
 * The cache holds what the server is known to have, the queue what this device has not sent yet.
 * The view, which the app shows and builds on, is computed on every read: the unsent operations laid over the cache.
 */
@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class OfflineFirstMemosRepository(
  private val memoCache: MemoCache,
  private val syncQueue: SyncQueueRepository,
  private val write: LocalWrites,
) : OfflineFirstMemoOperations {
  override suspend fun createMemoLocally(content: String): Memo =
    write {
      val now = Clock.System.now()
      val memo = Memo(name = TempMemoName.generate(), content = content, createTime = now, updateTime = now)
      syncQueue.addOperation(newOperation(SyncOperationType.CREATE, memo.name, content, now))
      Log.d(TAG, "Queued CREATE: ${memo.name}")
      memo
    }

  override suspend fun updateMemoLocally(
    name: String,
    content: String,
  ): Memo =
    write {
      val queued = syncQueue.getAllOperations()
      val pendingOfMemo = queued.filter { it.memoName == name && it.status == SyncOperationStatus.PENDING }
      val pendingCreate = pendingOfMemo.find { it.type == SyncOperationType.CREATE && TempMemoName.isTemporary(name) }

      val edit =
        if (pendingCreate != null && syncQueue.updateContent(pendingCreate.id, content)) {
          // An UPDATE queued after the CREATE now holds older text, and the last operation of a memo wins.
          pendingOfMemo.filter { it.type == SyncOperationType.UPDATE }.forEach { syncQueue.removeOperation(it.id) }
          Log.d(TAG, "Updated content in pending CREATE: $name")
          pendingCreate.copy(content = content)
        } else {
          val update = newOperation(SyncOperationType.UPDATE, name, content, Clock.System.now())
          syncQueue.addOperation(update)
          Log.d(TAG, "Queued UPDATE: $name")
          update
        }
      // Not read back: the Web build keeps neither the cache nor the queue.
      ApplyUnsentOperationsUseCase(memoCache.readMemos(), queued + edit).first { it.name == name }
    }

  override suspend fun deleteMemoLocally(name: String) =
    write {
      if (TempMemoName.isTemporary(name)) {
        // No operation would hide a row left by an older version of the app or by a rejected CREATE.
        memoCache.deleteMemo(name)
        // An UPDATE left behind would bring the deleted memo back when the user keeps the local version.
        syncQueue.getPendingOperations().filter { it.memoName == name }.forEach { syncQueue.removeOperation(it.id) }
        Log.d(TAG, "Removed temp memo with its pending operations: $name")
      } else {
        syncQueue.addOperation(newOperation(SyncOperationType.DELETE, name, content = null, Clock.System.now()))
        Log.d(TAG, "Queued DELETE: $name")
      }
    }

  override suspend fun getCachedMemos(): List<Memo> =
    write.whileIdle {
      ApplyUnsentOperationsUseCase(memoCache.readMemos(), syncQueue.getAllOperations())
    }

  override suspend fun hasUnsentChanges(): Boolean =
    write.whileIdle {
      syncQueue.getAllOperations().any { it.status != SyncOperationStatus.SYNCED }
    }

  override suspend fun clearOnlineData(afterwards: () -> Unit) =
    write.clear(
      block = {
        memoCache.clear()
        syncQueue.clearOperations(syncedOnly = false)
        Log.i(TAG, "Cleared online data (cache and pending operations)")
      },
      afterwards = afterwards,
    )
}

internal fun newOperation(
  type: SyncOperationType,
  name: String,
  content: String?,
  createdAt: Instant,
) = SyncOperation(id = OperationId.generate(), type = type, memoName = name, content = content, createdAt = createdAt)
