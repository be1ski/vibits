package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.delay
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.domain.repository.MemosRemoteSource
import space.be1ski.vibits.feature.sync.domain.SyncLogTags
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.TempMemoName
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TAG = SyncLogTags.SYNC_OPERATION_APPLIER

private const val DEFAULT_MAX_RETRIES = 3
private val DEFAULT_INITIAL_DELAY = 500.milliseconds
private val DEFAULT_MAX_DELAY = 10.seconds

private const val FIRST_CLIENT_ERROR = 400
private const val LAST_CLIENT_ERROR = 499
private const val UNAUTHORIZED = 401
private const val REQUEST_TIMEOUT = 408
private const val TOO_MANY_REQUESTS = 429

private fun Throwable.isRejection(): Boolean =
  this is MemosHttpException &&
    statusCode in FIRST_CLIENT_ERROR..LAST_CLIENT_ERROR &&
    statusCode !in setOf(UNAUTHORIZED, REQUEST_TIMEOUT, TOO_MANY_REQUESTS)

/**
 * Configuration for retry behavior.
 */
data class RetryConfig(
  val maxRetries: Int = DEFAULT_MAX_RETRIES,
  val initialDelay: Duration = DEFAULT_INITIAL_DELAY,
  val maxDelay: Duration = DEFAULT_MAX_DELAY,
)

/**
 * Applies sync operations to the server with automatic retry and exponential backoff.
 */
internal class SyncOperationApplier(
  private val memosRemoteSource: MemosRemoteSource,
  private val credentials: Credentials,
  private val syncQueue: SyncQueueRepository,
  private val localStore: SyncLocalStore,
  private val retryConfig: RetryConfig = RetryConfig(),
) {
  suspend fun applyOperations(operations: List<SyncOperation>) {
    operations.forEach { operation -> applyWithRetries(operation.id) }
  }

  private suspend fun applyWithRetries(id: String) {
    var currentDelay = retryConfig.initialDelay
    var attempt = 0
    while (true) {
      // Before every attempt: the memo can have been changed or deleted during the wait.
      val operation = localStore.claimOperation(id)
      if (operation == null) {
        Log.d(TAG, "Skipped operation removed or overridden in the queue: $id")
        return
      }
      val failure = applyOnce(operation) ?: return
      if (attempt == retryConfig.maxRetries) {
        keepAfterFailure(operation, failure)
        throw failure
      }
      attempt += 1
      Log.w(TAG, "Operation $id failed, retrying in $currentDelay (attempt $attempt/${retryConfig.maxRetries})")
      delay(currentDelay)
      currentDelay = (currentDelay * 2).coerceAtMost(retryConfig.maxDelay)
    }
  }

  /** @return why the request failed, or null when the operation is done */
  private suspend fun applyOnce(operation: SyncOperation): Throwable? {
    val request = requestFor(operation)
    if (request == null) {
      syncQueue.updateStatus(operation.id, SyncOperationStatus.SYNCED)
      Log.d(TAG, "Skipped operation (marked as synced): ${operation.id}")
      return null
    }
    val result = runSuspendCatching { request() }
    result.onSuccess { serverMemo ->
      // Not a reason for a retry when it fails: the server has accepted the operation, another request would repeat it.
      localStore.completeOperation(operation, serverMemo)
      Log.d(TAG, "Synced operation: ${operation.id}")
    }
    return result.exceptionOrNull()
  }

  // Only a rejection ends as FAILED, which is never sent again: kept PENDING, it would block every operation queued after it.
  private suspend fun keepAfterFailure(
    operation: SyncOperation,
    failure: Throwable,
  ) {
    Log.e(TAG, "Failed to sync operation after ${retryConfig.maxRetries} retries: ${operation.id}", failure)
    runSuspendCatching {
      if (failure.isRejection()) {
        localStore.rejectOperation(operation)
      } else {
        syncQueue.updateStatus(operation.id, SyncOperationStatus.PENDING)
      }
    }.onFailure { e ->
      // The caller throws the failure of the request: it has the status code of the server.
      Log.e(TAG, "Operation ${operation.id} stays IN_PROGRESS until the next sync", e)
      failure.addSuppressed(e)
    }
  }

  /** @return null for an operation that has nothing to send */
  private fun requestFor(operation: SyncOperation): (suspend () -> Memo?)? {
    val name = operation.memoName
    val content = operation.content
    return when (operation.type) {
      SyncOperationType.CREATE -> content?.let { suspend { memosRemoteSource.createMemo(credentials, it) } }
      SyncOperationType.UPDATE ->
        if (name == null || content == null || TempMemoName.isTemporary(name)) {
          null
        } else {
          suspend { memosRemoteSource.updateMemo(credentials, name, content) }
        }
      SyncOperationType.DELETE ->
        name?.let {
          suspend {
            memosRemoteSource.deleteMemo(credentials, it)
            null
          }
        }
    }
  }
}
