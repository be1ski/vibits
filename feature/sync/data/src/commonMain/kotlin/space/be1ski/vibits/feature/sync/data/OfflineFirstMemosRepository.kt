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
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.usecase.ApplyUnsentOperationsUseCase
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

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
      val memo = Memo(name = newMemoName(), content = content, createTime = now, updateTime = now)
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
      val update = newOperation(SyncOperationType.UPDATE, name, content, Clock.System.now())
      syncQueue.addOperation(update)
      Log.d(TAG, "Queued UPDATE: $name")
      // Not read back: the Web build keeps neither the cache nor the queue.
      ApplyUnsentOperationsUseCase(memoCache.readMemos(), queued + update).first { it.name == name }
    }

  override suspend fun deleteMemoLocally(name: String) =
    write {
      syncQueue.addOperation(newOperation(SyncOperationType.DELETE, name, content = null, Clock.System.now()))
      Log.d(TAG, "Queued DELETE: $name")
    }

  override suspend fun getCachedMemos(): List<Memo> =
    write.whileIdle {
      ApplyUnsentOperationsUseCase(memoCache.readMemos(), syncQueue.getAllOperations())
    }

  override suspend fun hasUnsentChanges(): Boolean = write.whileIdle { hasUnsentOperations() }

  override suspend fun clearOnlineData(afterwards: () -> Unit) {
    clearIf(isAllowed = { true }, afterwards)
  }

  override suspend fun clearOnlineDataIfSent(afterwards: () -> Unit): Boolean = clearIf(isAllowed = { !hasUnsentOperations() }, afterwards)

  private suspend fun clearIf(
    isAllowed: suspend () -> Boolean,
    afterwards: () -> Unit,
  ): Boolean =
    write.clear(
      block = {
        isAllowed().also { if (it) clearCacheAndQueue() }
      },
      afterwards = {
        // Not inside the transaction: until the commit the clearing can still be rolled back.
        Log.i(TAG, "Cleared online data (cache and pending operations)")
        afterwards()
      },
    )

  private suspend fun hasUnsentOperations(): Boolean = syncQueue.getAllOperations().any { it.status != SyncOperationStatus.SYNCED }

  private suspend fun clearCacheAndQueue() {
    memoCache.clear()
    syncQueue.clearOperations(syncedOnly = false)
  }
}

/** The server takes the part after "memos/" as the ID of the memo, so the name never changes. */
@OptIn(ExperimentalUuidApi::class)
internal fun newMemoName(): String = "memos/${Uuid.random()}"

internal fun newOperation(
  type: SyncOperationType,
  name: String,
  content: String?,
  createdAt: Instant,
) = SyncOperation(id = OperationId.generate(), type = type, memoName = name, content = content, createdAt = createdAt)
