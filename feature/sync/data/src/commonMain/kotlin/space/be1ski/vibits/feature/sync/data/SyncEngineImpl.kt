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
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.isFilled
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.memos.domain.config.MemosDefaults
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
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

/**
 * The connection and the local data one sync works with from its start to its end.
 */
private class SyncAttempt(
  val credentials: Credentials,
  val localStore: SyncLocalStore,
)

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
internal class SyncEngineImpl(
  private val memosRemoteSource: MemosRemoteSource,
  private val credentialsRepository: CredentialsRepository,
  private val memoCache: MemoCache,
  private val syncQueue: SyncQueueRepository,
  private val localWrites: LocalWrites,
  private val offlineFirstRepository: OfflineFirstMemoOperations,
) : SyncEngine {
  private val syncMutex = Mutex()
  private val _isSyncing = atomic(false)
  override val isSyncing: Boolean get() = _isSyncing.value

  override suspend fun performSync(): SyncResult = sync(discardedOperationIds = emptySet(), keepLocal = false)

  override suspend fun forceServerSync(operationIds: Set<String>): SyncResult =
    sync(discardedOperationIds = operationIds, keepLocal = false)

  override suspend fun forceLocalSync(): SyncResult = sync(discardedOperationIds = emptySet(), keepLocal = true)

  private suspend fun sync(
    discardedOperationIds: Set<String>,
    keepLocal: Boolean,
  ): SyncResult {
    // Before the wait: the online data can be cleared while another sync runs, and this one was not asked for the new data.
    val generation = localWrites.currentGeneration()
    return syncMutex.withLock {
      _isSyncing.value = true
      var changedStore: SyncLocalStore? = null
      try {
        runSuspendCatching {
          val attempt =
            localWrites.withGeneration(generation) {
              SyncAttempt(credentialsRepository.load(), SyncLocalStore(memoCache, syncQueue, localWrites, generation))
            }
          if (!attempt.credentials.isFilled) {
            Log.w(TAG, "No credentials configured")
            return@runSuspendCatching SyncResult.NoCredentials
          }
          Log.i(TAG, "Starting sync: ${discardedOperationIds.size} operations to discard, keep local: $keepLocal")
          syncQueue.resetInProgressToPending()
          if (discardedOperationIds.isNotEmpty()) {
            attempt.localStore.discardOperations(discardedOperationIds)
            changedStore = attempt.localStore
          }
          val serverMemos = fetchServerMemos(attempt)
          val local = attempt.localStore.storeServerMemos(serverMemos, recreateMissing = keepLocal)
          changedStore = attempt.localStore
          sendPendingOperations(attempt, local, serverMemos, keepLocal)
        }.getOrElse { e ->
          Log.e(TAG, "Sync failed", e)
          SyncResult.Error(e.message ?: "Sync failed", e, changedStore?.let { readMemosAfterFailure(it) })
        }
      } finally {
        _isSyncing.value = false
      }
    }
  }

  private suspend fun sendPendingOperations(
    attempt: SyncAttempt,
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
        SyncOperationApplier(memosRemoteSource, attempt.credentials, syncQueue, attempt.localStore)
          .applyOperations(local.pendingOperations)
        val updatedServerMemos = fetchServerMemos(attempt)
        syncQueue.clearOperations(syncedOnly = true)
        val updatedLocal = attempt.localStore.storeServerMemos(updatedServerMemos, recreateMissing = false)
        Log.i(TAG, "Sync completed successfully")
        SyncResult.Success(updatedLocal.memos)
      }
    }
  }

  // The check comes after the read: what was not cleared by then has been read from the data of this sync.
  private suspend fun readMemosAfterFailure(localStore: SyncLocalStore): List<Memo>? =
    runSuspendCatching { offlineFirstRepository.getCachedMemos().also { localStore.ensureNotCleared() } }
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

  private suspend fun fetchServerMemos(attempt: SyncAttempt): List<Memo> {
    val allMemos = mutableListOf<Memo>()
    val seenPageTokens = mutableSetOf<String>()
    var nextPageToken: String? = null

    do {
      attempt.localStore.ensureNotCleared()
      val page =
        memosRemoteSource.listMemos(
          credentials = attempt.credentials,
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
