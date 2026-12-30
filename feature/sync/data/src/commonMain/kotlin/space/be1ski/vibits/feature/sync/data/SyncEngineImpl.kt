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
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository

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

  override suspend fun performSync(): SyncResult = sync(storeAnswer = null)

  override suspend fun resolveConflicts(
    conflicts: List<SyncConflict>,
    choice: ConflictChoice,
  ): SyncResult = sync { localStore -> localStore.resolveConflicts(conflicts, choice) }

  override suspend fun answerRefused(
    shown: List<SyncOperation>,
    choice: RefusalChoice,
  ): SyncResult = sync { localStore -> localStore.answerRefused(shown, choice) }

  private suspend fun sync(storeAnswer: (suspend (SyncLocalStore) -> Unit)?): SyncResult {
    // Before the wait: the online data can be cleared while another sync runs, and this one was not asked for the new data.
    val generation = localWrites.currentGeneration()
    return syncMutex.withLock {
      _isSyncing.value = true
      var changedStore: SyncLocalStore? = null
      var conflicts: List<SyncConflict>? = null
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
          Log.i(TAG, "Starting sync")
          syncQueue.resetInProgressToPending()
          if (storeAnswer != null) {
            storeAnswer(attempt.localStore)
            changedStore = attempt.localStore
          }
          val serverMemos = fetchServerMemos(attempt)
          val local = attempt.localStore.storeServerMemos(serverMemos)
          changedStore = attempt.localStore
          logUnsentOperations(local.unsentOperations)
          if (local.unsentOperations.isEmpty()) return@runSuspendCatching SyncResult.Success(local.memos, emptyList())

          val pass = applierFor(attempt).applyOperations(local.unsentOperations, serverMemos)
          conflicts = pass.conflicts?.also { logConflicts(it) }
          pass.failure?.let { throw it }
          syncQueue.clearOperations(syncedOnly = true)
          Log.i(TAG, "Sync completed successfully")
          SyncResult.Success(readMemos(attempt.localStore), conflicts.orEmpty())
        }.getOrElse { e ->
          Log.e(TAG, "Sync failed", e)
          SyncResult.Error(e.message ?: "Sync failed", e, changedStore?.let { readMemosAfterFailure(it) }, conflicts)
        }
      } finally {
        _isSyncing.value = false
      }
    }
  }

  private fun applierFor(attempt: SyncAttempt) =
    SyncOperationApplier(
      memosRemoteSource,
      attempt.credentials,
      attempt.localStore,
      reloadServerMemos = { fetchServerMemos(attempt).also { attempt.localStore.storeServerMemos(it) } },
    )

  // The check comes after the read: what was not cleared by then has been read from the data of this sync.
  private suspend fun readMemos(localStore: SyncLocalStore): List<Memo> =
    offlineFirstRepository.getCachedMemos().also { localStore.ensureNotCleared() }

  private suspend fun readMemosAfterFailure(localStore: SyncLocalStore): List<Memo>? =
    runSuspendCatching { readMemos(localStore) }
      .onFailure { e -> Log.e(TAG, "Memos cannot be read after a failed sync", e) }
      .getOrNull()

  private fun logUnsentOperations(operations: List<SyncOperation>) {
    Log.d(TAG, "Found ${operations.size} unsent operations")
    operations.forEach { Log.d(TAG, "  - ${it.type.name} '${it.memoName}': '${it.content.preview()}'") }
  }

  private fun logConflicts(conflicts: List<SyncConflict>) {
    conflicts.forEach { conflict ->
      Log.w(
        TAG,
        "Conflict: ${conflict.operation.type.name} '${conflict.operation.memoName}': " +
          "local='${conflict.localMemo?.content.preview()}', server='${conflict.serverMemo?.content.preview()}'",
      )
    }
  }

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

private fun String?.preview(): String = this?.take(LOG_CONTENT_PREVIEW_LENGTH)?.replace("\n", " ").toString()
