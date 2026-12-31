package space.be1ski.vibits.feature.memos.presentation.effect

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.memos.presentation.state.toServerFailure
import space.be1ski.vibits.feature.settings.domain.usecase.LoadSyncDebounceDurationUseCase
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.SyncLogTags
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val TAG = SyncLogTags.MEMOS_SYNC_EFFECT
private val STATUS_RETRY_DELAY = 10.seconds
private val RESUME_SYNC_INTERVAL = 60.seconds

class MemosSyncEffectHandler(
  private val syncEngine: SyncEngine,
  private val syncQueueRepository: SyncQueueRepository,
  private val loadSyncDebounceDuration: LoadSyncDebounceDurationUseCase,
  clock: Clock,
) : EffectHandler<MemosEffect.Sync, MemosAction> {
  private val debounceMutex = Mutex()
  private var latestPerformSyncRequestId = 0L

  /** Held from the report of the start to the report of the result, so the reports of two syncs never mix. */
  private val turn = Mutex()
  private val lastSync = LastSync(clock)

  override fun invoke(effect: MemosEffect.Sync): Flow<MemosAction> =
    when (effect) {
      is MemosEffect.LoadRemoteMemos -> handleLoadRemoteMemos()
      is MemosEffect.PerformSync -> handlePerformSync(debounce = true)
      is MemosEffect.PerformSyncNow -> handlePerformSync(debounce = false)
      is MemosEffect.SyncAfterResume -> handleSyncAfterResume()
      is MemosEffect.ResolveConflicts -> handleResolveConflicts(effect)
      is MemosEffect.AnswerRefused -> handleAnswerRefused(effect)
      is MemosEffect.ObserveSyncStatus -> handleObserveSyncStatus()
    }

  private fun handleLoadRemoteMemos(): Flow<MemosAction> =
    actions {
      registerPerformSyncRequest()
      Log.d(TAG, "Loading memos")
      when (val result = lastSync.track { syncEngine.performSync() }) {
        is SyncResult.Success -> {
          Log.i(TAG, "Load completed: ${result.memos.size} memos, ${result.conflicts.size} conflicts")
          emit(MemosAction.Loading.RemoteMemosLoaded(result.memos, result.conflicts))
        }
        is SyncResult.Error -> {
          Log.e(TAG, "Load error", result.exception)
          emit(
            MemosAction.Loading.RemoteMemosFailed(
              result.exception.toServerFailure(ServerFailure.Retry.LOAD),
              result.memos,
              result.conflicts,
            ),
          )
        }
        is SyncResult.NoCredentials -> {
          Log.w(TAG, "No credentials for a load")
          emit(
            MemosAction.Loading.RemoteMemosFailed(ServerFailure(null, ServerFailure.Retry.LOAD), memos = null, conflicts = null),
          )
        }
      }
    }

  // Every request registers its id, so a debounced request still waiting when a newer one arrives is skipped.
  private fun handlePerformSync(debounce: Boolean): Flow<MemosAction> =
    actions {
      val requestId = registerPerformSyncRequest()
      if (debounce) delay(loadSyncDebounceDuration())
      if (!isLatestPerformSyncRequest(requestId)) {
        Log.d(TAG, "Skipping stale sync request")
        return@actions
      }

      Log.d(TAG, "Performing sync")
      syncInTurn { syncEngine.performSync() }
    }

  // Registers no id: the waiting sync of a change has to run and to report its failure, whatever happens here.
  private fun handleSyncAfterResume(): Flow<MemosAction> =
    actions {
      if (!turn.tryLock()) return@actions
      try {
        if (!lastSync.isLongAgo()) return@actions
        Log.d(TAG, "Syncing after a return to the app")
        emit(MemosAction.Sync.SyncStarted)
        val result = lastSync.track { syncEngine.performSync() }.toAction()
        emit(if (result is MemosAction.Sync.SyncFailed) result.copy(failure = null) else result)
      } finally {
        turn.unlock()
      }
    }

  private fun handleResolveConflicts(effect: MemosEffect.ResolveConflicts): Flow<MemosAction> =
    actions {
      Log.d(TAG, "Resolving ${effect.conflicts.size} conflicts: ${effect.choice.name}")
      syncInTurn(beforeResult = MemosAction.Sync.ConflictsAnswered(effect.conflicts)) {
        syncEngine.resolveConflicts(effect.conflicts, effect.choice)
      }
    }

  private fun handleAnswerRefused(effect: MemosEffect.AnswerRefused): Flow<MemosAction> =
    actions {
      Log.d(TAG, "Answering ${effect.shown.size} refused changes: ${effect.choice.name}")
      syncInTurn { syncEngine.answerRefused(effect.shown, effect.choice) }
    }

  private suspend fun FlowCollector<MemosAction>.syncInTurn(
    beforeResult: MemosAction.Sync? = null,
    call: suspend () -> SyncResult,
  ) = turn.withLock {
    // Before the engine is called: an outdated command ends at its report.
    emit(MemosAction.Sync.SyncStarted)
    val result = lastSync.track(call)
    beforeResult?.let { emit(it) }
    emit(result.toAction())
  }

  // The store opens the database already while the flow is created, so that failure has to be retried too.
  private fun handleObserveSyncStatus(): Flow<MemosAction> =
    flow { emitAll(syncQueueRepository.observeSyncStatus()) }
      .retryWhen { error, _ ->
        if (error is CancellationException) return@retryWhen false
        Log.e(TAG, "Failed to observe the sync status", error)
        delay(STATUS_RETRY_DELAY)
        true
      }.map { status -> MemosAction.Sync.SyncStatusUpdated(status) }

  private suspend fun registerPerformSyncRequest(): Long =
    debounceMutex.withLock {
      latestPerformSyncRequestId += 1
      latestPerformSyncRequestId
    }

  private suspend fun isLatestPerformSyncRequest(requestId: Long): Boolean =
    debounceMutex.withLock {
      requestId == latestPerformSyncRequestId
    }
}

private class LastSync(
  private val clock: Clock,
) {
  private var endedAt: Instant? = null

  /** A failure counts as well: a server that cannot be reached is not asked again at every return to the app. */
  suspend fun track(call: suspend () -> SyncResult): SyncResult = call().also { endedAt = clock.now() }

  fun isLongAgo(): Boolean {
    val age = clock.now() - (endedAt ?: return true)
    // Negative after the clock was set back: without a sync now it could take hours until the next one.
    return age !in Duration.ZERO..<RESUME_SYNC_INTERVAL
  }
}

private fun SyncResult.toAction(): MemosAction.Sync =
  when (this) {
    is SyncResult.Success -> {
      Log.i(TAG, "Sync completed: ${memos.size} memos, ${conflicts.size} conflicts")
      MemosAction.Sync.SyncCompleted(memos, conflicts)
    }
    is SyncResult.Error -> {
      Log.e(TAG, "Sync error", exception)
      MemosAction.Sync.SyncFailed(exception.toServerFailure(ServerFailure.Retry.SYNC), memos, conflicts)
    }
    is SyncResult.NoCredentials -> {
      Log.w(TAG, "No credentials for sync")
      MemosAction.Sync.SyncFailed(ServerFailure(null, ServerFailure.Retry.LOAD), memos = null, conflicts = null)
    }
  }
