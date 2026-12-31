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
import space.be1ski.vibits.core.platform.logging.LogLevel
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.refusedCreate
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.settings.domain.model.DEFAULT_MEMOS_AUTO_SYNC_DEBOUNCE_DURATION
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.model.UserPreferences
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadSyncDebounceDurationUseCase
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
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
      clock = FakeClock(),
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
      operationIds = setOf("op-1"),
      localMemo = testMemo,
      serverMemo = testMemo.copy(content = "server"),
    )

  @Test
  fun `when a load ends then the engine result comes back with its memos`() =
    runTest {
      val serverError = MemosHttpException(503)
      val loadFailure = ServerFailure(503, ServerFailure.Retry.LOAD)
      listOf(
        SyncResult.Success(listOf(testMemo), emptyList()) to
          MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), conflicts = emptyList()),
        SyncResult.Success(listOf(testMemo), listOf(testConflict)) to
          MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), conflicts = listOf(testConflict)),
        SyncResult.Error(serverError, listOf(testMemo), listOf(testConflict)) to
          MemosAction.Loading.RemoteMemosFailed(loadFailure, listOf(testMemo), listOf(testConflict)),
        SyncResult.Error(serverError, emptyList(), emptyList()) to
          MemosAction.Loading.RemoteMemosFailed(loadFailure, emptyList(), emptyList()),
        SyncResult.Error(serverError, null, null) to
          MemosAction.Loading.RemoteMemosFailed(loadFailure, null, null),
        SyncResult.NoCredentials to
          MemosAction.Loading.RemoteMemosFailed(ServerFailure(null, ServerFailure.Retry.LOAD), null, null),
      ).forEach { (result, expected) ->
        fakeSyncEngine.performSyncResult = result

        assertEquals(listOf<MemosAction>(expected), handler(MemosEffect.LoadRemoteMemos).toList(), "$result")
      }
      assertEquals(6, fakeSyncEngine.performSyncCallCount)
    }

  private val syncResults =
    listOf(
      SyncResult.Success(listOf(testMemo), listOf(testConflict)) to
        MemosAction.Sync.SyncCompleted(listOf(testMemo), listOf(testConflict)),
      SyncResult.Success(emptyList(), emptyList()) to MemosAction.Sync.SyncCompleted(emptyList(), emptyList()),
      SyncResult.Error(MemosHttpException(503), listOf(testMemo), listOf(testConflict)) to
        MemosAction.Sync.SyncFailed(ServerFailure(503, ServerFailure.Retry.SYNC), listOf(testMemo), listOf(testConflict)),
      SyncResult.Error(null, emptyList(), emptyList()) to
        MemosAction.Sync.SyncFailed(ServerFailure(null, ServerFailure.Retry.SYNC), emptyList(), emptyList()),
      SyncResult.Error(null, null, null) to
        MemosAction.Sync.SyncFailed(ServerFailure(null, ServerFailure.Retry.SYNC), null, null),
      SyncResult.NoCredentials to MemosAction.Sync.SyncFailed(ServerFailure(null, ServerFailure.Retry.LOAD), null, null),
    )

  @Test
  fun `when PerformSync ends then the action after SyncStarted carries the memos and the conflicts and the failure of the result`() =
    runTest {
      syncResults.forEach { (result, expected) ->
        fakeSyncEngine.performSyncResult = result

        assertEquals(listOf(MemosAction.Sync.SyncStarted, expected), handler(MemosEffect.PerformSync).toList(), "$result")
      }
    }

  @Test
  fun `when conflicts are answered then the engine gets the shown ones and the action has its result with a plain sync as Retry`() =
    runTest {
      ConflictChoice.entries.forEach { choice ->
        syncResults.forEach { (result, expected) ->
          fakeSyncEngine.answers.clear()
          fakeSyncEngine.resolveConflictsResult = result

          val actions = handler(MemosEffect.ResolveConflicts(listOf(testConflict), choice)).toList()

          assertEquals(
            listOf(MemosAction.Sync.SyncStarted, MemosAction.Sync.ConflictsAnswered(listOf(testConflict)), expected),
            actions,
            "$result",
          )
          assertEquals(listOf(listOf(testConflict) to choice), fakeSyncEngine.answers.toList())
        }
      }
    }

  @Test
  fun `when refused changes are answered then the engine gets the shown ones and the action has its result with a plain sync as Retry`() =
    runTest {
      RefusalChoice.entries.forEach { choice ->
        syncResults.forEach { (result, expected) ->
          fakeSyncEngine.refusalAnswers.clear()
          fakeSyncEngine.answerRefusedResult = result

          val actions = handler(MemosEffect.AnswerRefused(listOf(refusedCreate), choice)).toList()

          assertEquals(listOf(MemosAction.Sync.SyncStarted, expected), actions, "$result")
          assertEquals(listOf(listOf(refusedCreate) to choice), fakeSyncEngine.refusalAnswers.toList())
        }
      }
    }

  @Test
  fun `when a load and a sync fail then the log has the class of the failure and not its message`() =
    runTest {
      Log.clear()
      fakeSyncEngine.performSyncResult = SyncResult.Error(IllegalStateException("quoted text"), null, null)

      handler(MemosEffect.LoadRemoteMemos).toList()
      handler(MemosEffect.PerformSyncNow).toList()

      assertEquals(
        listOf("Sync error: IllegalStateException", "Load error: IllegalStateException"),
        Log.logs.filter { it.level == LogLevel.ERROR }.map { it.message },
      )
    }

  @Test
  fun `when ObserveSyncStatus then emits SyncStatusUpdated from flow`() =
    runTest {
      fakeSyncQueue.syncStatus = SyncStatus(pendingCount = 3)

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
      val handler =
        MemosSyncEffectHandler(fakeSyncEngine, queue, LoadSyncDebounceDurationUseCase(FakePreferencesRepository()), FakeClock())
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
          clock = FakeClock(),
        )
      fakeSyncEngine.performSyncResult = SyncResult.Success(listOf(testMemo), emptyList())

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
      fakeSyncEngine.performSyncResult = SyncResult.Success(listOf(testMemo), emptyList())

      val retry = async { retryHandler(MemosEffect.PerformSyncNow).toList() }
      runCurrent()

      assertEquals(1, fakeSyncEngine.performSyncCallCount)
      assertEquals(0, currentTime)
      assertEquals(listOf(MemosAction.Sync.SyncStarted, MemosAction.Sync.SyncCompleted(listOf(testMemo), emptyList())), retry.await())
    }

  @Test
  @OptIn(ExperimentalCoroutinesApi::class)
  fun `when a retry sync runs while a debounced request waits then the debounced request is skipped`() =
    runTest {
      val retryHandler = handlerWithDebounce(30.seconds)
      fakeSyncEngine.performSyncResult = SyncResult.Success(listOf(testMemo), emptyList())

      val debounced = async { retryHandler(MemosEffect.PerformSync).toList() }
      advanceTimeBy(10_000)
      val retry = async { retryHandler(MemosEffect.PerformSyncNow).toList() }
      advanceUntilIdle()

      assertEquals(listOf(MemosAction.Sync.SyncStarted, MemosAction.Sync.SyncCompleted(listOf(testMemo), emptyList())), retry.await())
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
      assertEquals(listOf(MemosAction.Sync.SyncStarted, MemosAction.Sync.SyncCompleted(emptyList(), emptyList())), change.await())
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
    clock = FakeClock(),
  )
}
