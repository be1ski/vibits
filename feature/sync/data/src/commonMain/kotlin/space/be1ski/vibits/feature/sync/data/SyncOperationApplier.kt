package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.delay
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.habits.domain.model.DailyMemoChange
import space.be1ski.vibits.feature.memos.domain.model.ExceededLimit
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.domain.repository.MemosRemoteSource
import space.be1ski.vibits.feature.sync.domain.SyncLogTags
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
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
private const val NOT_FOUND = 404
private const val REQUEST_TIMEOUT = 408
private const val CONFLICT = 409
private const val TOO_MANY_REQUESTS = 429

/** @return the status of an operation that got this answer, null when the server can take the operation later */
private fun Throwable.refusalStatus(): SyncOperationStatus? =
  when {
    this !is MemosHttpException -> null
    exceededLimit == ExceededLimit.MEMO_LENGTH -> SyncOperationStatus.TOO_LONG
    exceededLimit != null -> SyncOperationStatus.FAILED
    statusCode in setOf(UNAUTHORIZED, REQUEST_TIMEOUT, TOO_MANY_REQUESTS) -> null
    statusCode in FIRST_CLIENT_ERROR..LAST_CLIENT_ERROR -> SyncOperationStatus.FAILED
    else -> null
  }

/**
 * Configuration for retry behavior.
 */
data class RetryConfig(
  val maxRetries: Int = DEFAULT_MAX_RETRIES,
  val initialDelay: Duration = DEFAULT_INITIAL_DELAY,
  val maxDelay: Duration = DEFAULT_MAX_DELAY,
)

/**
 * @property conflicts null when the pass ended before the first operation was judged
 * @property failure why the pass ended early
 */
internal data class PassResult(
  val conflicts: List<SyncConflict>?,
  val failure: Throwable?,
)

/** What one pass over the queue knows. */
private class SyncPass(
  var serverMemos: List<Memo>,
) {
  val held = HeldOperations()
  var conflicts: List<SyncConflict>? = null

  fun note(
    id: String,
    claim: Claim,
  ) {
    conflicts = conflicts.orEmpty() + listOfNotNull((claim as? Claim.Conflict)?.conflict)
    if (claim is Claim.Conflict || claim == Claim.Held) held.add(id)
  }

  fun storeServerMemo(memo: Memo) {
    val isKnown = serverMemos.any { it.name == memo.name }
    serverMemos = if (isKnown) serverMemos.map { if (it.name == memo.name) memo else it } else listOf(memo) + serverMemos
  }

  fun removeServerMemo(name: String) {
    serverMemos = serverMemos.filterNot { it.name == name }
  }
}

private sealed interface Answer {
  data class Stored(
    val memo: Memo,
  ) : Answer

  data class Deleted(
    val name: String,
  ) : Answer

  /** The memo was not stored, because the server has one of this name. */
  data object NameTaken : Answer

  data object MemoNotFound : Answer
}

/**
 * Takes the operations of the queue one by one and sends what their judgement asks for, with automatic retry and
 * exponential backoff.
 * @param reloadServerMemos fetches the server list once more and stores it
 */
internal class SyncOperationApplier(
  private val memosRemoteSource: MemosRemoteSource,
  private val credentials: Credentials,
  private val localStore: SyncLocalStore,
  private val reloadServerMemos: suspend () -> List<Memo>,
  private val retryConfig: RetryConfig = RetryConfig(),
) {
  suspend fun applyOperations(
    operations: List<SyncOperation>,
    serverMemos: List<Memo>,
  ): PassResult {
    val pass = SyncPass(serverMemos)
    val failure = runSuspendCatching { operations.forEach { applyOperation(it.id, pass) } }.exceptionOrNull()
    return PassResult(pass.conflicts, failure)
  }

  private suspend fun applyOperation(
    id: String,
    pass: SyncPass,
  ) {
    var failedAttempts = 0
    var takenName: String? = null
    while (true) {
      // Before every attempt the queue can have changed, and after an answer marks can need another request.
      val claim = localStore.claimOperation(id, wasTried = failedAttempts > 0, pass.serverMemos, pass.held)
      pass.note(id, claim)
      if (claim !is Claim.Send) return
      val isNameTaken = claim.change is DailyMemoChange.Create && claim.newName == takenName
      if (isNameTaken && claim.operation.type == SyncOperationType.CREATE) {
        return localStore.completeUnlistedCreate(claim, claim.change.content)
      }
      if (isNameTaken && claim.operation.type == SyncOperationType.UPDATE) {
        // The name of an edited memo belongs to an archived one: a second POST would get the same answer.
        handleFailure(claim, MemosHttpException(CONFLICT), failedAttempts, pass)
        continue
      }
      val request = if (isNameTaken) localStore.renameMarks(claim, pass.serverMemos) else claim
      val answer = runSuspendCatching { send(request) }
      answer.exceptionOrNull()?.let {
        failedAttempts += 1
        handleFailure(request, it, failedAttempts, pass)
      }
      // Not a reason for a retry when it fails: the server has accepted the change, another request would repeat it.
      answer.getOrNull()?.let {
        accept(it, request, pass)
        if (it == Answer.NameTaken) takenName = request.newName
        failedAttempts = 0
      }
    }
  }

  /** Throws when the sync ends here, otherwise the operation is claimed again: as one to retry or as a refused one. */
  private suspend fun handleFailure(
    request: Claim.Send,
    failure: Throwable,
    failedAttempts: Int,
    pass: SyncPass,
  ) {
    val id = request.operation.id
    val refusalStatus = failure.refusalStatus()
    when {
      refusalStatus != null -> {
        Log.e(TAG, "The server refused operation: $id", failure)
        localStore.releaseOperation(id, refusalStatus)
        // An earlier request got no answer and can have arrived: the list from before it would mislead the next judgements.
        if (failedAttempts > 1) pass.serverMemos = reloadServerMemos()
      }
      failedAttempts > retryConfig.maxRetries -> giveUp(request, failure)
      else -> waitForRetry(id, failedAttempts)
    }
  }

  private suspend fun waitForRetry(
    id: String,
    attempt: Int,
  ) {
    val wait = (retryConfig.initialDelay * (1 shl (attempt - 1))).coerceAtMost(retryConfig.maxDelay)
    Log.w(TAG, "Operation $id failed, retrying in $wait (attempt $attempt/${retryConfig.maxRetries})")
    delay(wait)
  }

  private suspend fun send(request: Claim.Send): Answer =
    when (val change = request.change) {
      is DailyMemoChange.Create -> {
        val memo = request.newMemo(change.content)
        val stored = memosRemoteSource.createMemo(credentials, memo.name, memo.content, request.operation.createdAt)
        stored?.let { Answer.Stored(it) } ?: Answer.NameTaken
      }
      is DailyMemoChange.Update ->
        memosRemoteSource.updateMemo(credentials, change.name, change.content)?.let { Answer.Stored(it) } ?: Answer.MemoNotFound
      is DailyMemoChange.Delete -> {
        memosRemoteSource.deleteMemo(credentials, change.name)
        Answer.Deleted(change.name)
      }
    }

  private suspend fun accept(
    answer: Answer,
    request: Claim.Send,
    pass: SyncPass,
  ) {
    when (answer) {
      is Answer.Stored -> {
        localStore.completeRequest(request, answer.memo)
        pass.storeServerMemo(answer.memo)
      }
      is Answer.Deleted -> {
        localStore.completeRequest(request, serverMemo = null)
        pass.removeServerMemo(answer.name)
      }
      // An earlier request arrived, in this sync or before it, and the memo or the marks can have changed since.
      Answer.NameTaken ->
        pass.serverMemos = runSuspendCatching { reloadServerMemos() }.getOrElse { giveUp(request, it) }
      Answer.MemoNotFound -> giveUp(request, MemosHttpException(NOT_FOUND))
    }
    Log.d(TAG, "Answered operation: ${request.operation.id}")
  }

  private suspend fun giveUp(
    request: Claim.Send,
    failure: Throwable,
  ): Nothing {
    val id = request.operation.id
    Log.e(TAG, "Failed to sync operation: $id", failure)
    runSuspendCatching { localStore.releaseOperation(id, SyncOperationStatus.PENDING) }.onFailure { e ->
      // The failure of the request goes on: it has the status code of the server.
      Log.e(TAG, "Operation $id stays IN_PROGRESS until the next sync", e)
      failure.addSuppressed(e)
    }
    throw failure
  }
}
