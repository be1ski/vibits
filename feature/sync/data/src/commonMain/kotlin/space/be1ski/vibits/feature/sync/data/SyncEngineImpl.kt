package space.be1ski.vibits.feature.sync.data

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.auth.domain.model.isFilled
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.memos.domain.config.MemosDefaults
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRemoteSource
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.SyncLogTags
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.usecase.DetectSyncConflictsUseCase

private const val TAG = SyncLogTags.SYNC_ENGINE
private const val LOG_CONTENT_PREVIEW_LENGTH = 50

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
internal class SyncEngineImpl(
  private val memosRemoteSource: MemosRemoteSource,
  private val credentialsRepository: CredentialsRepository,
  private val syncQueue: SyncQueueRepository,
  private val localStore: SyncLocalStore,
  private val offlineFirstRepository: OfflineFirstMemoOperations,
) : SyncEngine {
  private val syncMutex = Mutex()
  private val _isSyncing = atomic(false)
  override val isSyncing: Boolean get() = _isSyncing.value

  private val operationApplier by lazy {
    SyncOperationApplier(memosRemoteSource, syncQueue, localStore)
  }

  override suspend fun performSync(): SyncResult = sync(discardedOperationIds = emptySet(), keepLocal = false)

  override suspend fun forceServerSync(operationIds: Set<String>): SyncResult =
    sync(discardedOperationIds = operationIds, keepLocal = false)

  override suspend fun forceLocalSync(): SyncResult = sync(discardedOperationIds = emptySet(), keepLocal = true)

  private suspend fun sync(
    discardedOperationIds: Set<String>,
    keepLocal: Boolean,
  ): SyncResult =
    syncMutex.withLock {
      _isSyncing.value = true
      var isViewChanged = false
      try {
        runSuspendCatching {
          if (!credentialsRepository.load().isFilled) {
            Log.w(TAG, "No credentials configured")
            return@runSuspendCatching SyncResult.NoCredentials
          }
          Log.i(TAG, "Starting sync: ${discardedOperationIds.size} operations to discard, keep local: $keepLocal")
          syncQueue.resetInProgressToPending()
          if (discardedOperationIds.isNotEmpty()) {
            localStore.discardOperations(discardedOperationIds)
            isViewChanged = true
          }
          val serverMemos = fetchServerMemos()
          val local = localStore.storeServerMemos(serverMemos, recreateMissing = keepLocal)
          isViewChanged = true
          sendPendingOperations(local, serverMemos, keepLocal)
        }.getOrElse { e ->
          Log.e(TAG, "Sync failed", e)
          SyncResult.Error(e.message ?: "Sync failed", e, if (isViewChanged) readMemosAfterFailure() else null)
        }
      } finally {
        _isSyncing.value = false
      }
    }

  private suspend fun sendPendingOperations(
    local: LocalMemos,
    serverMemos: List<Memo>,
    keepLocal: Boolean,
  ): SyncResult {
    logPendingOperations(local.pendingOperations)
    val conflicts = if (keepLocal) emptyList() else DetectSyncConflictsUseCase(local.pendingOperations, local.memos, serverMemos)
    return when {
      local.pendingOperations.isEmpty() -> SyncResult.Success(local.memos)
      conflicts.isNotEmpty() -> {
        logConflicts(conflicts)
        SyncResult.Conflict(conflicts, local.memos)
      }
      else -> {
        operationApplier.applyOperations(local.pendingOperations)
        val updatedServerMemos = fetchServerMemos()
        syncQueue.clearOperations(syncedOnly = true)
        val updatedLocal = localStore.storeServerMemos(updatedServerMemos, recreateMissing = false)
        Log.i(TAG, "Sync completed successfully")
        SyncResult.Success(updatedLocal.memos)
      }
    }
  }

  private suspend fun readMemosAfterFailure(): List<Memo>? =
    runSuspendCatching { offlineFirstRepository.getCachedMemos() }
      .onFailure { e -> Log.e(TAG, "Memos cannot be read after a failed sync", e) }
      .getOrNull()

  private fun logPendingOperations(operations: List<SyncOperation>) {
    Log.d(TAG, "Found ${operations.size} pending operations")
    operations.forEach { Log.d(TAG, "  - ${it.type.name} '${it.memoName}': '${it.content.preview()}'") }
  }

  private fun logConflicts(conflicts: List<SyncConflict>) {
    Log.w(TAG, "Detected ${conflicts.size} conflicts:")
    conflicts.forEach { conflict ->
      Log.w(
        TAG,
        "  - [${conflict.conflictType.name}] ${conflict.operation.type.name} '${conflict.operation.memoName}': " +
          "local='${conflict.localMemo?.content.preview()}', server='${conflict.serverMemo?.content.preview()}'",
      )
    }
  }

  private fun String?.preview(): String = this?.take(LOG_CONTENT_PREVIEW_LENGTH)?.replace("\n", " ").toString()

  private suspend fun fetchServerMemos(): List<Memo> {
    val allMemos = mutableListOf<Memo>()
    val seenPageTokens = mutableSetOf<String>()
    var nextPageToken: String? = null

    do {
      val page =
        memosRemoteSource.listMemos(
          pageSize = MemosDefaults.DEFAULT_PAGE_SIZE,
          pageToken = nextPageToken,
        )
      allMemos += page.memos
      nextPageToken = page.nextPageToken
      check(nextPageToken == null || seenPageTokens.add(nextPageToken)) { "The server repeated a page token" }
    } while (nextPageToken != null)

    return allMemos
  }
}
