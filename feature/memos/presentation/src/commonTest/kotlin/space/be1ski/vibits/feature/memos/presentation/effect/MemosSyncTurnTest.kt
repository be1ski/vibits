package space.be1ski.vibits.feature.memos.presentation.effect

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.refusedCreate
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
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
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncEngine
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

private const val ENGINE_CALL = "engine call"

/** The turn that syncs take one after the other, and when a return to the app is worth a sync. */
@OptIn(ExperimentalCoroutinesApi::class)
class MemosSyncTurnTest {
  private val debounce = 30.seconds
  private val memo = Memo(name = "memos/1", content = "note")
  private val conflict =
    SyncConflict(
      operation = SyncOperation(id = "op-1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "local"),
      operationIds = setOf("op-1"),
      localMemo = memo,
      serverMemo = null,
    )
  private val change = MemosEffect.PerformSync
  private val conflictAnswer = MemosEffect.ResolveConflicts(listOf(conflict), ConflictChoice.KEEP_LOCAL)
  private val refusalAnswer = MemosEffect.AnswerRefused(listOf(refusedCreate), RefusalChoice.DISCARD)
  private val syncs = listOf(change, MemosEffect.PerformSyncNow, MemosEffect.SyncAfterResume, conflictAnswer, refusalAnswer)

  private val success = SyncResult.Success(listOf(memo), listOf(conflict))
  private val completed = MemosAction.Sync.SyncCompleted(listOf(memo), listOf(conflict))
  private val syncOfResume = listOf(MemosAction.Sync.SyncStarted, completed)

  /** A device with an engine that answers a call when the gate the call found is open. */
  private inner class Device {
    val clock = FakeClock()
    val events = mutableListOf<Any>()
    var result: SyncResult = success
    private var gate = CompletableDeferred(Unit)
    private val engine =
      object : SyncEngine by FakeSyncEngine() {
        override suspend fun performSync(): SyncResult = answer()

        override suspend fun resolveConflicts(
          conflicts: List<SyncConflict>,
          choice: ConflictChoice,
        ): SyncResult = answer()

        override suspend fun answerRefused(
          shown: List<SyncOperation>,
          choice: RefusalChoice,
        ): SyncResult = answer()
      }
    val handler =
      MemosSyncEffectHandler(
        syncEngine = engine,
        syncQueueRepository = FakeSyncQueueRepository(),
        loadSyncDebounceDuration =
          LoadSyncDebounceDurationUseCase(
            FakePreferencesRepository(UserPreferences(TimeRangeTab.WEEKS, memosAutoSyncDebounceDuration = debounce)),
          ),
        clock = clock,
      )
    val engineCalls: Int get() = events.count { it == ENGINE_CALL }

    fun closeGate() = CompletableDeferred<Unit>().also { gate = it }

    suspend fun resume(): List<MemosAction> = handler(MemosEffect.SyncAfterResume).toList()

    private suspend fun answer(): SyncResult {
      events += ENGINE_CALL
      gate.await()
      return result
    }
  }

  /** Runs [effect] beside the test until it waits for the engine, for the turn, for [beforeTaking] or for nothing more. */
  private fun TestScope.start(
    device: Device,
    effect: MemosEffect.Sync,
    beforeTaking: suspend (MemosAction) -> Unit = {},
  ): Job {
    val job =
      backgroundScope.launch {
        device.handler(effect).collect {
          beforeTaking(it)
          device.events += it
        }
      }
    if (effect == change) advanceTimeBy(debounce)
    runCurrent()
    return job
  }

  // region 60 seconds

  @Test
  fun `when the app comes back before any sync then it syncs`() =
    runTest {
      assertEquals(syncOfResume, Device().resume())
    }

  @Test
  fun `when the app comes back 59 seconds after any answer of the engine then nothing happens and at 60 it syncs`() =
    runTest {
      (syncs + MemosEffect.LoadRemoteMemos).forEach { effect ->
        listOf(success, SyncResult.Error(MemosHttpException(503), null, null), SyncResult.NoCredentials).forEach { result ->
          val device = Device()
          device.result = result
          device.handler(effect).toList()
          device.result = success

          device.clock.move(59.seconds)
          assertEquals(emptyList(), device.resume(), "59 s after $effect with $result")
          assertEquals(1, device.engineCalls, "59 s after $effect with $result")

          device.clock.move(1.seconds)
          assertEquals(syncOfResume, device.resume(), "60 s after $effect with $result")
        }
      }
    }

  @Test
  fun `when the engine needs long for its answer then the 60 seconds count from the answer`() =
    runTest {
      (syncs + MemosEffect.LoadRemoteMemos).forEach { effect ->
        val device = Device()
        val answer = device.closeGate()
        start(device, effect)
        device.clock.move(50.seconds)
        answer.complete(Unit)
        runCurrent()

        device.clock.move(59.seconds)
        assertEquals(emptyList(), device.resume(), "59 s after $effect")

        device.clock.move(1.seconds)
        assertEquals(syncOfResume, device.resume(), "60 s after $effect")
      }
    }

  @Test
  fun `when the clock was set back then the app syncs once and counts from the new time`() =
    runTest {
      val device = Device()
      device.resume()

      device.clock.move(-1.hours)
      assertEquals(syncOfResume, device.resume())

      device.clock.move(59.seconds)
      assertEquals(emptyList(), device.resume())

      device.clock.move(1.seconds)
      assertEquals(syncOfResume, device.resume())
    }

  @Test
  fun `when a sync or a load is cancelled then the next return to the app syncs at once`() =
    runTest {
      (syncs + MemosEffect.LoadRemoteMemos).forEach { effect ->
        val device = Device()
        device.closeGate()
        val cancelled = start(device, effect)
        assertEquals(1, device.engineCalls, "$effect")

        cancelled.cancel()
        runCurrent()
        device.closeGate().complete(Unit)
        val resume = async { device.resume() }
        runCurrent()

        assertTrue(resume.isCompleted, "waits after $effect")
        assertEquals(syncOfResume, resume.await(), "after $effect")
      }
    }

  // endregion

  // region One at a time

  @Test
  fun `when the app comes back while a sync runs then nothing happens whatever the clock says`() =
    runTest {
      listOf(MemosEffect.SyncAfterResume, change).forEach { running ->
        listOf(0.hours, 1.hours, -1.hours).forEach { moved ->
          val device = Device()
          device.closeGate()
          start(device, running)

          device.clock.move(moved)
          val resume = async { device.resume() }
          runCurrent()

          assertTrue(resume.isCompleted, "waits for $running, clock moved by $moved")
          assertEquals(emptyList(), resume.await(), "during $running, clock moved by $moved")
          assertEquals(1, device.engineCalls, "during $running, clock moved by $moved")
        }
      }
    }

  @Test
  fun `when a sync gets its turn during the sync of a resume or of a Retry then it starts after the result of that one was taken`() =
    runTest {
      val started = listOf(MemosAction.Sync.SyncStarted, ENGINE_CALL)
      listOf(MemosEffect.SyncAfterResume, MemosEffect.PerformSyncNow).forEach { first ->
        mapOf(
          change to listOf(completed),
          MemosEffect.PerformSyncNow to listOf(completed),
          conflictAnswer to listOf(MemosAction.Sync.ConflictsAnswered(listOf(conflict)), completed),
          refusalAnswer to listOf(completed),
        ).forEach { (second, ended) ->
          val device = Device()
          val firstAnswer = device.closeGate()
          val firstIsTaken = CompletableDeferred<Unit>()
          start(device, first) { if (it == completed) firstIsTaken.await() }
          val secondAnswer = device.closeGate()
          start(device, second)
          assertEquals<List<Any>>(started, device.events, "$second waits for the engine to answer $first")

          firstAnswer.complete(Unit)
          runCurrent()
          assertEquals<List<Any>>(started, device.events, "$second waits until the result of $first is taken")

          firstIsTaken.complete(Unit)
          runCurrent()
          assertEquals(started + completed + started, device.events, "$second runs after $first")

          secondAnswer.complete(Unit)
          runCurrent()
          assertEquals(started + completed + started + ended, device.events, "$second has ended after $first")
        }
      }
    }

  @Test
  fun `when a command ends at the report of its start then the engine is not asked and the turn is free`() =
    runTest {
      syncs.forEach { effect ->
        val device = Device()

        device.handler(effect).first()
        assertEquals(0, device.engineCalls, "$effect")

        assertEquals(syncOfResume, device.resume(), "after $effect")
      }
    }

  // endregion

  @Test
  fun `when the sync of a resume fails then its memos and conflicts come without a failure`() =
    runTest {
      listOf(
        SyncResult.Error(MemosHttpException(503), listOf(memo), listOf(conflict)) to
          MemosAction.Sync.SyncFailed(failure = null, listOf(memo), listOf(conflict)),
        SyncResult.Error(null, null, null) to MemosAction.Sync.SyncFailed(null, null, null),
        SyncResult.NoCredentials to MemosAction.Sync.SyncFailed(null, null, null),
      ).forEach { (result, failed) ->
        val device = Device()
        device.result = result

        assertEquals(listOf(MemosAction.Sync.SyncStarted, failed), device.resume(), "$result")
      }
    }

  @Test
  fun `when the app comes back while a change waits for its sync then the change is synced and its failure is reported`() =
    runTest {
      listOf(true, false).forEach { isDue ->
        val device = Device()
        if (!isDue) device.resume()
        device.result = SyncResult.Error(MemosHttpException(503), null, null)
        val sync = async { device.handler(change).toList() }
        advanceTimeBy(10.seconds)

        assertEquals(isDue, device.resume().isNotEmpty())
        val callsBefore = device.engineCalls

        advanceTimeBy(debounce - 10.seconds)
        assertEquals(callsBefore, device.engineCalls, "before the debounce has ended, the resume was due: $isDue")

        runCurrent()
        assertEquals(callsBefore + 1, device.engineCalls, "after the debounce, the resume was due: $isDue")
        assertEquals(
          listOf(
            MemosAction.Sync.SyncStarted,
            MemosAction.Sync.SyncFailed(ServerFailure(503, ServerFailure.Retry.SYNC), null, null),
          ),
          sync.await(),
          "the resume was due: $isDue",
        )
      }
    }
}
