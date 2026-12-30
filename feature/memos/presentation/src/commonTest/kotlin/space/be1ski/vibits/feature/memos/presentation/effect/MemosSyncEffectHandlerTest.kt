package space.be1ski.vibits.feature.memos.presentation.effect

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.settings.domain.model.DEFAULT_MEMOS_AUTO_SYNC_DEBOUNCE_DURATION
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.model.UserPreferences
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadSyncDebounceDurationUseCase
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.model.ConflictType
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncEngine
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class MemosSyncEffectHandlerTest {
  private val fakeSyncEngine = FakeSyncEngine()
  private val fakeSyncQueue = FakeSyncQueueRepository()
  private val handler =
    MemosSyncEffectHandler(
      syncEngine = fakeSyncEngine,
      syncQueueRepository = fakeSyncQueue,
      loadSyncDebounceDuration = LoadSyncDebounceDurationUseCase(FakePreferencesRepository()),
    )

  private val testMemo =
    Memo(
      name = "memos/1",
      content = "test",
      createTime = Clock.System.now(),
      updateTime = Clock.System.now(),
    )

  private val testConflict =
    SyncConflict(
      operation = SyncOperation(id = "op-1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "local"),
      localMemo = testMemo,
      serverMemo = testMemo.copy(content = "server"),
      conflictType = ConflictType.BOTH_MODIFIED,
    )

  @Test
  fun `when a load ends then the engine result comes back with its memos`() =
    runTest {
      val serverError = MemosHttpException(503)
      val loadFailure = ServerFailure(503, ServerFailure.Retry.LOAD)
      listOf(
        SyncResult.Success(listOf(testMemo)) to
          MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), conflicts = emptyList()),
        SyncResult.Conflict(listOf(testConflict), listOf(testMemo)) to
          MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), conflicts = listOf(testConflict)),
        SyncResult.Error("HTTP 503", serverError, listOf(testMemo)) to
          MemosAction.Loading.RemoteMemosFailed(loadFailure, listOf(testMemo)),
        SyncResult.Error("HTTP 503", serverError, emptyList()) to
          MemosAction.Loading.RemoteMemosFailed(loadFailure, emptyList()),
        SyncResult.Error("HTTP 503", serverError, null) to
          MemosAction.Loading.RemoteMemosFailed(loadFailure, null),
        SyncResult.NoCredentials to
          MemosAction.Loading.RemoteMemosFailed(ServerFailure(null, ServerFailure.Retry.LOAD), null),
      ).forEach { (result, expected) ->
        fakeSyncEngine.performSyncResult = result

        assertEquals(listOf<MemosAction>(expected), handler(MemosEffect.LoadRemoteMemos).toList(), "$result")
      }
      assertEquals(6, fakeSyncEngine.performSyncCallCount)
    }

  @Test
  fun `when PerformSync does not complete then the action carries the memos of the result`() =
    runTest {
      val syncFailure = ServerFailure(null, ServerFailure.Retry.SYNC)
      listOf(
        SyncResult.Conflict(listOf(testConflict), listOf(testMemo)) to
          MemosAction.Sync.SyncConflictDetected(listOf(testConflict), listOf(testMemo)),
        SyncResult.Error("Error", null, listOf(testMemo)) to MemosAction.Sync.SyncFailed(syncFailure, listOf(testMemo)),
        SyncResult.Error("Error", null, emptyList()) to MemosAction.Sync.SyncFailed(syncFailure, emptyList()),
      ).forEach { (result, expected) ->
        fakeSyncEngine.performSyncResult = result

        assertEquals(listOf(MemosAction.Sync.SyncStarted, expected), handler(MemosEffect.PerformSync).toList(), "$result")
      }
    }

  @Test
  fun `when ForceServerSync does not complete then the action carries the memos of the result`() =
    runTest {
      val syncFailure = ServerFailure(null, ServerFailure.Retry.SYNC)
      listOf(
        SyncResult.Conflict(listOf(testConflict), listOf(testMemo)) to
          MemosAction.Sync.SyncConflictDetected(listOf(testConflict), listOf(testMemo)),
        SyncResult.Error("Error", null, listOf(testMemo)) to MemosAction.Sync.SyncFailed(syncFailure, listOf(testMemo)),
        SyncResult.Error("Error", null, emptyList()) to MemosAction.Sync.SyncFailed(syncFailure, emptyList()),
        SyncResult.Error("Error", null, null) to MemosAction.Sync.SyncFailed(syncFailure, null),
      ).forEach { (result, expected) ->
        fakeSyncEngine.forceServerSyncResult = result

        assertEquals(listOf<MemosAction>(expected), handler(MemosEffect.ForceServerSync(emptySet())).toList(), "$result")
      }
    }

  @Test
  fun `when ForceLocalSync does not complete then the action carries the memos of the result`() =
    runTest {
      val keepLocalFailure = ServerFailure(null, ServerFailure.Retry.FORCE_LOCAL_SYNC)
      listOf(
        SyncResult.Conflict(listOf(testConflict), listOf(testMemo)) to MemosAction.Sync.SyncFailed(keepLocalFailure, listOf(testMemo)),
        SyncResult.Error("Error", null, listOf(testMemo)) to MemosAction.Sync.SyncFailed(keepLocalFailure, listOf(testMemo)),
        SyncResult.Error("Error", null, emptyList()) to MemosAction.Sync.SyncFailed(keepLocalFailure, emptyList()),
        SyncResult.Error("Error", null, null) to MemosAction.Sync.SyncFailed(keepLocalFailure, null),
      ).forEach { (result, expected) ->
        fakeSyncEngine.forceLocalSyncResult = result

        assertEquals(listOf<MemosAction>(expected), handler(MemosEffect.ForceLocalSync).toList(), "$result")
      }
    }

  @Test
  fun `when PerformSync succeeds then emits SyncStarted and SyncCompleted`() =
    runTest {
      fakeSyncEngine.performSyncResult = SyncResult.Success(listOf(testMemo))

      val actions = handler(MemosEffect.PerformSync).toList()

      assertEquals(2, actions.size)
      assertTrue(actions[0] is MemosAction.Sync.SyncStarted)
      val action = actions[1] as MemosAction.Sync.SyncCompleted
      assertEquals(1, action.memos.size)
    }

  @Test
  fun `when PerformSync fails then emits SyncStarted and SyncFailed`() =
    runTest {
      fakeSyncEngine.performSyncResult = SyncResult.Error("Network error", exception = null, memos = null)

      val actions = handler(MemosEffect.PerformSync).toList()

      assertEquals(
        listOf(MemosAction.Sync.SyncStarted, MemosAction.Sync.SyncFailed(ServerFailure(null, ServerFailure.Retry.SYNC), null)),
        actions,
      )
    }

  @Test
  fun `when PerformSync gets an http error then SyncFailed carries the status`() =
    runTest {
      fakeSyncEngine.performSyncResult = SyncResult.Error("HTTP 503", MemosHttpException(503), memos = null)

      val actions = handler(MemosEffect.PerformSync).toList()

      assertEquals(
        listOf(MemosAction.Sync.SyncStarted, MemosAction.Sync.SyncFailed(ServerFailure(503, ServerFailure.Retry.SYNC), null)),
        actions,
      )
    }

  @Test
  fun `when PerformSync has no credentials then emits SyncStarted and SyncFailed`() =
    runTest {
      fakeSyncEngine.performSyncResult = SyncResult.NoCredentials

      val actions = handler(MemosEffect.PerformSync).toList()

      assertEquals(
        listOf(MemosAction.Sync.SyncStarted, MemosAction.Sync.SyncFailed(ServerFailure(null, ServerFailure.Retry.LOAD), null)),
        actions,
      )
    }

  @Test
  fun `when ForceLocalSync succeeds then emits SyncCompleted`() =
    runTest {
      fakeSyncEngine.forceLocalSyncResult = SyncResult.Success(listOf(testMemo))

      val actions = handler(MemosEffect.ForceLocalSync).toList()

      assertEquals(1, actions.size)
      assertTrue(actions[0] is MemosAction.Sync.SyncCompleted)
    }

  @Test
  fun `when ForceLocalSync has no credentials then emits SyncFailed`() =
    runTest {
      fakeSyncEngine.forceLocalSyncResult = SyncResult.NoCredentials

      val actions = handler(MemosEffect.ForceLocalSync).toList()

      assertEquals(listOf(MemosAction.Sync.SyncFailed(ServerFailure(null, ServerFailure.Retry.LOAD), null)), actions)
    }

  @Test
  fun `when ForceServerSync succeeds then emits SyncCompleted`() =
    runTest {
      fakeSyncEngine.forceServerSyncResult = SyncResult.Success(listOf(testMemo))

      val actions = handler(MemosEffect.ForceServerSync(emptySet())).toList()

      assertEquals(1, actions.size)
      assertTrue(actions[0] is MemosAction.Sync.SyncCompleted)
    }

  @Test
  fun `when ForceServerSync then passes operation ids to sync engine`() =
    runTest {
      handler(MemosEffect.ForceServerSync(setOf("op-1", "op-2"))).toList()

      assertEquals(setOf("op-1", "op-2"), fakeSyncEngine.forceServerSyncOperationIds)
    }

  @Test
  fun `when ForceServerSync has no credentials then emits SyncFailed`() =
    runTest {
      fakeSyncEngine.forceServerSyncResult = SyncResult.NoCredentials

      val actions = handler(MemosEffect.ForceServerSync(emptySet())).toList()

      assertEquals(listOf(MemosAction.Sync.SyncFailed(ServerFailure(null, ServerFailure.Retry.LOAD), null)), actions)
    }

  @Test
  fun `when ObserveSyncStatus then emits SyncStatusUpdated from flow`() =
    runTest {
      fakeSyncQueue.syncStatus = SyncStatus(pendingCount = 3, failedCount = 1)

      val actions = handler(MemosEffect.ObserveSyncStatus).toList()

      assertEquals(1, actions.size)
      val action = actions[0] as MemosAction.Sync.SyncStatusUpdated
      assertEquals(3, action.status.pendingCount)
    }

  @Test
  fun `when the source of the queue status ends with its own timeout then the timeout goes out and nothing is retried`() =
    runTest {
      var subscriptions = 0
      val queue =
        object : SyncQueueRepository by fakeSyncQueue {
          override fun observeSyncStatus(): Flow<SyncStatus> =
            flow {
              subscriptions += 1
              if (subscriptions == 1) withTimeout(1.seconds) { awaitCancellation() }
            }
        }
      val handler = MemosSyncEffectHandler(fakeSyncEngine, queue, LoadSyncDebounceDurationUseCase(FakePreferencesRepository()))
      val logged = Log.logs

      assertFailsWith<TimeoutCancellationException> { handler(MemosEffect.ObserveSyncStatus).toList() }

      assertEquals(1, subscriptions)
      assertEquals(logged, Log.logs)
    }

  @Test
  @OptIn(ExperimentalCoroutinesApi::class)
  fun `when PerformSync requested repeatedly within debounce window then only latest request performs sync`() =
    runTest {
      val debouncePrefs =
        FakePreferencesRepository(
          UserPreferences(TimeRangeTab.WEEKS, memosAutoSyncDebounceDuration = 30.seconds),
        )
      val debounceHandler =
        MemosSyncEffectHandler(
          syncEngine = fakeSyncEngine,
          syncQueueRepository = fakeSyncQueue,
          loadSyncDebounceDuration = LoadSyncDebounceDurationUseCase(debouncePrefs),
        )
      fakeSyncEngine.performSyncResult = SyncResult.Success(listOf(testMemo))

      val firstRequest = async { debounceHandler(MemosEffect.PerformSync).toList() }
      advanceTimeBy(10_000)
      val secondRequest = async { debounceHandler(MemosEffect.PerformSync).toList() }
      advanceUntilIdle()

      val firstActions = firstRequest.await()
      val secondActions = secondRequest.await()

      assertTrue(firstActions.isEmpty())
      assertEquals(2, secondActions.size)
      assertTrue(secondActions[0] is MemosAction.Sync.SyncStarted)
      assertTrue(secondActions[1] is MemosAction.Sync.SyncCompleted)
      assertEquals(1, fakeSyncEngine.performSyncCallCount)
    }

  @Test
  @OptIn(ExperimentalCoroutinesApi::class)
  fun `when a retry sync is requested then it runs without waiting for the debounce`() =
    runTest {
      val retryHandler = handlerWithDebounce(30.seconds)
      fakeSyncEngine.performSyncResult = SyncResult.Success(listOf(testMemo))

      val retry = async { retryHandler(MemosEffect.PerformSyncNow).toList() }
      runCurrent()

      assertEquals(1, fakeSyncEngine.performSyncCallCount)
      assertEquals(0, currentTime)
      assertEquals(listOf(MemosAction.Sync.SyncStarted, MemosAction.Sync.SyncCompleted(listOf(testMemo))), retry.await())
    }

  @Test
  @OptIn(ExperimentalCoroutinesApi::class)
  fun `when a retry sync runs while a debounced request waits then the debounced request is skipped`() =
    runTest {
      val retryHandler = handlerWithDebounce(30.seconds)
      fakeSyncEngine.performSyncResult = SyncResult.Success(listOf(testMemo))

      val debounced = async { retryHandler(MemosEffect.PerformSync).toList() }
      advanceTimeBy(10_000)
      val retry = async { retryHandler(MemosEffect.PerformSyncNow).toList() }
      advanceUntilIdle()

      assertEquals(listOf(MemosAction.Sync.SyncStarted, MemosAction.Sync.SyncCompleted(listOf(testMemo))), retry.await())
      assertTrue(debounced.await().isEmpty())
      assertEquals(1, fakeSyncEngine.performSyncCallCount)
    }

  @Test
  @OptIn(ExperimentalCoroutinesApi::class)
  fun `when a change comes while a load runs then the load gives its result and the change is synced`() =
    runTest {
      val serverAnswer = CompletableDeferred<Unit>()
      val slowEngine =
        object : SyncEngine by fakeSyncEngine {
          override suspend fun performSync(): SyncResult = fakeSyncEngine.performSync().also { serverAnswer.await() }
        }
      val handler = handlerWithDebounce(30.seconds, slowEngine)

      val load = async { handler(MemosEffect.LoadRemoteMemos).toList() }
      runCurrent()
      val change = async { handler(MemosEffect.PerformSync).toList() }
      runCurrent()
      serverAnswer.complete(Unit)
      advanceUntilIdle()

      assertEquals(listOf<MemosAction>(MemosAction.Loading.RemoteMemosLoaded(emptyList(), emptyList())), load.await())
      assertEquals(listOf(MemosAction.Sync.SyncStarted, MemosAction.Sync.SyncCompleted(emptyList())), change.await())
      assertEquals(2, fakeSyncEngine.performSyncCallCount)
    }

  private fun handlerWithDebounce(
    debounce: Duration,
    syncEngine: SyncEngine = fakeSyncEngine,
  ) = MemosSyncEffectHandler(
    syncEngine = syncEngine,
    syncQueueRepository = fakeSyncQueue,
    loadSyncDebounceDuration =
      LoadSyncDebounceDurationUseCase(
        FakePreferencesRepository(UserPreferences(TimeRangeTab.WEEKS, memosAutoSyncDebounceDuration = debounce)),
      ),
  )
}
