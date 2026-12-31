package space.be1ski.vibits.feature.memos.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.memos.di.MemosDependencies
import space.be1ski.vibits.feature.memos.di.createMemosFeature
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.memos.domain.usecase.CreateMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.DeleteMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.LoadCachedMemosUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.LoadMemosUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.UpdateMemoUseCase
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.model.DEFAULT_MEMOS_AUTO_SYNC_DEBOUNCE_DURATION
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadSyncDebounceDurationUseCase
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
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
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class MemosFeatureTest {
  private val memosRepository = FakeMemosRepository()
  private val syncEngine = FakeSyncEngine()
  private val credentialsRepository =
    FakeCredentialsRepository(Credentials(baseUrl = "https://memos.example.com", token = "test-token"))
  private val queueStatus = MutableStateFlow(SyncStatus())
  private val clock = FakeClock()
  private val memo = Memo(name = "memos/1", content = "note", createTime = Instant.parse("2026-12-01T10:00:00Z"))
  private val privateMemo = memo.copy(content = "private note")
  private val memoOfB = memo.copy(name = "memos/b", content = "note of B")
  private val conflict =
    SyncConflict(
      operation = SyncOperation(id = "op-1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "local"),
      operationIds = setOf("op-1"),
      localMemo = null,
      serverMemo = null,
    )

  /** A call of the repository or the engine takes its result at once and returns when the gate it found is open. */
  private var gate = CompletableDeferred(Unit)

  @Test
  fun `when the user closes a conflict of a load then an older sync that waits does not open it again`() =
    runTest {
      val feature = launchFeature()
      feature.send(MemosAction.Sync.StartSync)
      runCurrent()
      syncEngine.performSyncResult = SyncResult.Success(emptyList(), listOf(conflict))

      feature.send(MemosAction.Loading.LoadMemos)
      runCurrent()
      assertTrue(feature.state.value.showConflictDialog)
      feature.send(MemosAction.Sync.DismissConflictDialog)
      waitForDebounce()

      assertFalse(feature.state.value.showConflictDialog)
      assertEquals(2, syncEngine.performSyncCallCount, "the start and the load")
    }

  @Test
  fun `when debounced syncs are waiting then a memo save starts at once`() =
    runTest {
      val feature = launchFeature()

      repeat(16) { feature.send(MemosAction.Sync.StartSync) }
      feature.confirmNewNote("note")
      runCurrent()

      assertEquals(1, memosRepository.createMemoCalls)
      assertEquals(1, syncEngine.performSyncCallCount, "only the start")
    }

  // region Results of an earlier mode or account

  @Test
  fun `when the mode changes then the first read of the new mode is shown`() =
    runTest {
      memosRepository.cachedMemosResult = listOf(privateMemo)
      val feature = launchFeature()

      memosRepository.cachedMemosResult = listOf(memo)
      feature.send(MemosAction.Loading.ResetForModeChange(AppMode.DEMO))
      runCurrent()

      assertEquals(listOf(memo), feature.state.value.memos)
      assertTrue(feature.state.value.initialDataLoaded)
    }

  @Test
  fun `when a cache read ends after the change to Demo then nothing changes`() = assertDroppedInDemo(MemosAction.Loading.RefreshMemos)

  @Test
  fun `when a load ends after the change to Demo then nothing changes`() = assertDroppedInDemo(MemosAction.Loading.LoadMemos)

  @Test
  fun `when a load ends in a conflict after the change to Demo then nothing changes`() =
    assertDroppedInDemo(MemosAction.Loading.LoadMemos, syncResult = SyncResult.Success(listOf(privateMemo), listOf(conflict)))

  @Test
  fun `when a sync ends after the change to Demo then nothing changes`() = assertDroppedInDemo(MemosAction.Sync.StartSync)

  @Test
  fun `when a create ends after the change to Demo then nothing changes`() = assertDroppedInDemo(*confirmedNewNote("private note"))

  @Test
  fun `when an update ends after the change to Demo then nothing changes`() =
    assertDroppedInDemo(
      MemosAction.EditDialog.ShowEditDialog(memo),
      MemosAction.EditDialog.UpdateEditContent("private note"),
      MemosAction.EditDialog.ConfirmEditDialog,
    )

  @Test
  fun `when a delete ends after the change to Demo then nothing changes`() = assertDroppedInDemo(MemosAction.Crud.DeleteMemo(privateMemo))

  @Test
  fun `when a create fails after the change to Demo then nothing changes`() =
    assertDroppedInDemo(*confirmedNewNote("private note"), createResult = Result.failure(IllegalStateException("disk I/O error")))

  private fun assertDroppedInDemo(
    vararg actions: MemosAction,
    createResult: Result<Memo> = Result.success(privateMemo.copy(name = "memos/2")),
    syncResult: SyncResult = SyncResult.Success(listOf(privateMemo), emptyList()),
  ) = runTest {
    memosRepository.cachedMemosResult = listOf(privateMemo)
    memosRepository.createMemoResult = createResult
    memosRepository.updateMemoResult = Result.success(privateMemo)
    syncEngine.performSyncResult = syncResult
    val feature = launchFeature()
    val onlineGate = closeGate()
    actions.forEach { feature.send(it) }
    waitForDebounce()

    gate = CompletableDeferred(Unit)
    memosRepository.cachedMemosResult = listOf(memo)
    feature.send(MemosAction.Loading.ResetForModeChange(AppMode.DEMO))
    waitForDebounce()
    val demoState = feature.state.value
    val demoCalls = calls()
    assertEquals(listOf(memo), demoState.memos)

    onlineGate.complete(Unit)
    waitForDebounce()

    assertEquals(demoState, feature.state.value)
    assertEquals(demoCalls, calls())
  }

  @Test
  fun `when a result is already waiting for the reducer at the change to Demo then it is dropped too`() =
    runTest {
      memosRepository.cachedMemosResult = listOf(privateMemo)
      val feature = launchFeature()
      val onlineGate = closeGate()
      feature.send(MemosAction.Loading.RefreshMemos)
      runCurrent()

      memosRepository.cachedMemosResult = emptyList()
      onlineGate.complete(Unit)
      feature.send(MemosAction.Loading.ResetForModeChange(AppMode.DEMO))
      runCurrent()

      assertEquals(emptyList(), feature.state.value.memos)
    }

  @Test
  fun `when a sync of A ends after the list of B has loaded then the list of B stays`() =
    assertDroppedAfterTokenChange(MemosAction.Sync.StartSync)

  @Test
  fun `when a create of A ends after the list of B has loaded then the note is not shown and no sync follows`() =
    assertDroppedAfterTokenChange(*confirmedNewNote("private note"))

  @Test
  fun `when an edit of A ends after the list of B has loaded then the memo is not shown and no sync follows`() {
    memosRepository.updateMemoResult = Result.success(privateMemo.copy(content = "private text"))
    assertDroppedAfterTokenChange(
      MemosAction.EditDialog.ShowEditDialog(privateMemo),
      MemosAction.EditDialog.UpdateEditContent("private text"),
      MemosAction.EditDialog.ConfirmEditDialog,
    )
  }

  @Test
  fun `when another account connects in Online then the old memos are gone at once and a failed load leaves the list empty`() =
    runTest {
      memosRepository.cachedMemosResult = listOf(privateMemo)
      syncEngine.performSyncResult = SyncResult.Success(listOf(privateMemo), conflicts = emptyList())
      val feature = launchFeature()
      assertEquals(listOf(privateMemo), feature.state.value.memos)

      memosRepository.cachedMemosResult = emptyList()
      syncEngine.performSyncResult = SyncResult.Error(exception = null, memos = null, conflicts = null)
      val gateOfRead = closeGate()
      feature.send(MemosAction.Credentials.UpdateBaseUrl("https://b.example"))
      feature.send(MemosAction.Credentials.UpdateToken("token-b"))
      feature.send(MemosAction.Loading.ResetForModeChange(AppMode.ONLINE))
      runCurrent()
      assertEquals(emptyList(), feature.state.value.memos)

      val gateOfLoad = closeGate()
      gateOfRead.complete(Unit)
      runCurrent()
      assertEquals(emptyList(), feature.state.value.memos)
      assertTrue(feature.state.value.isLoading)

      gateOfLoad.complete(Unit)
      runCurrent()
      assertEquals(emptyList(), feature.state.value.memos)
      assertFalse(feature.state.value.initialDataLoaded)
      assertNotNull(feature.state.value.firstLoadFailure)
    }

  @Test
  fun `when a load runs while the screen still holds the old pair then the stored pair stays the new one`() =
    runTest {
      val feature = launchFeature()
      val pairOfB = Credentials("https://b.example", "token-b")
      credentialsRepository.save(pairOfB)

      feature.send(MemosAction.Loading.LoadMemos)
      runCurrent()

      assertEquals(2, syncEngine.performSyncCallCount)
      assertEquals(pairOfB, credentialsRepository.stored)
      assertEquals(1, credentialsRepository.saveCount)
    }

  @Test
  fun `when a load of A ends after the list of B has loaded then the list of B stays`() =
    assertDroppedAfterTokenChange(MemosAction.Loading.LoadMemos)

  @Test
  fun `when a load of A fails after the list of B has loaded then no failure is shown`() =
    assertDroppedAfterTokenChange(
      MemosAction.Loading.LoadMemos,
      syncResult = SyncResult.Error(exception = null, memos = null, conflicts = null),
    )

  @Test
  fun `when a sync with an answer fails for A after the list of B has loaded then the list of B stays and no failure is shown`() =
    assertDroppedAfterTokenChange(
      MemosAction.Sync.ResolveConflicts(listOf(conflict), ConflictChoice.KEEP_LOCAL),
      syncResult = SyncResult.Error(exception = null, memos = listOf(privateMemo), conflicts = null),
      assertRunning = { assertEquals(1, syncEngine.answers.size) },
    )

  @Test
  fun `when a sync with an answer finds a conflict for A after the list of B has loaded then the list of B stays and no dialog opens`() =
    assertDroppedAfterTokenChange(
      MemosAction.Sync.ResolveConflicts(listOf(conflict), ConflictChoice.KEEP_SERVER),
      syncResult = SyncResult.Success(listOf(privateMemo), listOf(conflict)),
      assertRunning = { assertEquals(1, syncEngine.answers.size) },
    )

  private fun assertDroppedAfterTokenChange(
    vararg actions: MemosAction,
    syncResult: SyncResult = SyncResult.Success(listOf(privateMemo), emptyList()),
    assertRunning: () -> Unit = {},
  ) = runTest {
    memosRepository.cachedMemosResult = listOf(privateMemo)
    memosRepository.createMemoResult = Result.success(privateMemo.copy(name = "memos/2"))
    syncEngine.performSyncResult = syncResult
    syncEngine.resolveConflictsResult = syncResult
    val feature = launchFeature()
    val gateOfA = closeGate()
    actions.forEach { feature.send(it) }
    waitForDebounce()
    assertRunning()

    gate = CompletableDeferred(Unit)
    syncEngine.performSyncResult = SyncResult.Success(listOf(memoOfB), emptyList())
    feature.send(MemosAction.Credentials.UpdateToken("token-b"))
    feature.send(MemosAction.Loading.LoadMemos)
    waitForDebounce()
    val stateOfB = feature.state.value
    val callsOfB = calls()
    assertEquals(listOf(memoOfB), stateOfB.memos)
    assertFalse(stateOfB.isLoading)
    assertFalse(stateOfB.isSyncing)
    assertEquals(0, stateOfB.remoteLoadsInFlight)

    gateOfA.complete(Unit)
    waitForDebounce()

    assertEquals(stateOfB, feature.state.value)
    assertEquals(callsOfB, calls())
  }

  // endregion

  // region A command that has not started at the change

  @Test
  fun `when the mode changes before a confirmed note is written then nothing is written and the text stays as a draft`() =
    runTest {
      val feature = launchFeature(AppMode.OFFLINE)

      feature.confirmNewNote("private note")
      feature.send(MemosAction.Loading.ResetForModeChange(AppMode.ONLINE))
      runCurrent()

      assertEquals(0, memosRepository.createMemoCalls)
      assertEquals("private note", feature.state.value.createDialogContent)
    }

  @Test
  fun `when the token changes before a confirmed note is written then nothing is written and the dialog can be confirmed again`() =
    runTest {
      val feature = launchFeature()

      feature.confirmNewNote("private note")
      feature.send(MemosAction.Credentials.UpdateToken("token-b"))
      runCurrent()

      assertEquals(0, memosRepository.createMemoCalls)
      assertEquals("private note", feature.state.value.createDialogContent)
      assertTrue(feature.state.value.showCreateDialog)
      assertFalse(feature.state.value.createDialogSaving)

      feature.send(MemosAction.CreateDialog.ConfirmCreateDialog)
      runCurrent()
      assertEquals(1, memosRepository.createMemoCalls)
    }

  private fun Feature<MemosAction, MemosState, MemosEffect, Nothing>.confirmNewNote(text: String) =
    confirmedNewNote(text).forEach { send(it) }

  private fun confirmedNewNote(text: String): Array<MemosAction> =
    arrayOf(
      MemosAction.CreateDialog.ShowCreateDialog,
      MemosAction.CreateDialog.UpdateCreateContent(text),
      MemosAction.CreateDialog.ConfirmCreateDialog,
    )

  // endregion

  // region A sync that waits for the debounce

  @Test
  fun `when the mode changes to Demo then a waiting sync does not start`() =
    assertWaitingSyncDoesNotStart(MemosAction.Loading.ResetForModeChange(AppMode.DEMO))

  @Test
  fun `when the token changes then a waiting sync does not start`() =
    assertWaitingSyncDoesNotStart(MemosAction.Credentials.UpdateToken("token-b"))

  @Test
  fun `when the address changes then a waiting sync does not start`() =
    assertWaitingSyncDoesNotStart(MemosAction.Credentials.UpdateBaseUrl("https://b.example.com"))

  private fun assertWaitingSyncDoesNotStart(change: MemosAction) =
    runTest {
      val feature = launchFeature()
      feature.send(MemosAction.Sync.StartSync)
      runCurrent()

      feature.send(change)
      runCurrent()
      val changedState = feature.state.value
      waitForDebounce()

      assertEquals(1, syncEngine.performSyncCallCount, "only the start")
      assertEquals(changedState, feature.state.value)
    }

  @Test
  fun `when neither the mode nor the account changes then a waiting sync runs and shows its result`() =
    runTest {
      val feature = launchFeature()
      syncEngine.performSyncResult = SyncResult.Success(listOf(memo), emptyList())
      val syncGate = closeGate()

      feature.send(MemosAction.Sync.StartSync)
      waitForDebounce()
      assertTrue(feature.state.value.isSyncing)
      syncGate.complete(Unit)
      runCurrent()

      assertEquals(2, syncEngine.performSyncCallCount, "the start and the sync")
      assertEquals(listOf(memo), feature.state.value.memos)
      assertFalse(feature.state.value.isSyncing)
    }

  // endregion

  // region One sync at a time

  @Test
  fun `when a change waits for the sync of a resume then the app counts as syncing until both have ended`() =
    runTest {
      val feature = launchFeature()
      clock.move(60.seconds)
      val answerToResume = closeGate()
      feature.send(MemosAction.Sync.AppResumed)
      feature.send(MemosAction.Sync.StartSync)
      waitForDebounce()
      assertTrue(feature.state.value.isSyncing)
      assertEquals(2, syncEngine.performSyncCallCount, "the start and the resume")

      val answerToChange = closeGate()
      answerToResume.complete(Unit)
      runCurrent()
      assertTrue(feature.state.value.isSyncing)
      assertEquals(3, syncEngine.performSyncCallCount, "the change too")

      clock.move(60.seconds)
      feature.send(MemosAction.Sync.AppResumed)
      runCurrent()
      answerToChange.complete(Unit)
      runCurrent()
      assertFalse(feature.state.value.isSyncing)
      assertEquals(3, syncEngine.performSyncCallCount, "no further one")
    }

  @Test
  fun `when a change is synced just before an answer that then fails then the answered question does not come back`() =
    runTest {
      syncEngine.performSyncResult = SyncResult.Success(emptyList(), listOf(conflict))
      syncEngine.resolveConflictsResult = SyncResult.Error(exception = null, memos = null, conflicts = null)
      val feature = launchFeature()
      assertTrue(feature.state.value.showConflictDialog)

      feature.send(MemosAction.Sync.StartSync)
      runCurrent()
      advanceTimeBy(DEFAULT_MEMOS_AUTO_SYNC_DEBOUNCE_DURATION)
      feature.send(MemosAction.Sync.ResolveConflicts(listOf(conflict), ConflictChoice.KEEP_LOCAL))
      runCurrent()

      assertEquals(2, syncEngine.performSyncCallCount, "the start and the change")
      assertEquals(listOf(listOf(conflict) to ConflictChoice.KEEP_LOCAL), syncEngine.answers.toList())
      assertEquals(emptyList(), feature.state.value.syncConflicts)
      assertFalse(feature.state.value.showConflictDialog)
      assertFalse(feature.state.value.isSyncing)
    }

  @Test
  fun `when a load is ahead of an answer that then fails then the answered question does not come back`() =
    runTest {
      syncEngine.performSyncResult = SyncResult.Success(emptyList(), listOf(conflict))
      syncEngine.resolveConflictsResult = SyncResult.Error(exception = null, memos = null, conflicts = null)
      val feature = launchFeature(engine = OrderedSyncEngine(GatedSyncEngine()))
      feature.send(MemosAction.Sync.StartSync)
      runCurrent()

      val endOfChange = closeGate()
      advanceTimeBy(DEFAULT_MEMOS_AUTO_SYNC_DEBOUNCE_DURATION)
      feature.send(MemosAction.Sync.ResolveConflicts(listOf(conflict), ConflictChoice.KEEP_LOCAL))
      runCurrent()
      feature.send(MemosAction.Loading.LoadMemos)
      runCurrent()
      assertEquals(2, syncEngine.performSyncCallCount, "the start and the change")

      val endOfLoad = closeGate()
      endOfChange.complete(Unit)
      runCurrent()
      assertEquals(3, syncEngine.performSyncCallCount, "the load too")
      assertEquals(0, syncEngine.answers.size, "the answer waits for the load")

      val endOfAnswer = closeGate()
      endOfLoad.complete(Unit)
      runCurrent()
      assertFalse(feature.state.value.isLoading)
      assertEquals(listOf(conflict), feature.state.value.syncConflicts, "named by the load")
      assertTrue(feature.state.value.isSyncing)

      endOfAnswer.complete(Unit)
      runCurrent()
      assertEquals(emptyList(), feature.state.value.syncConflicts)
      assertFalse(feature.state.value.showConflictDialog)
      assertFalse(feature.state.value.isSyncing)
      assertEquals(listOf(listOf(conflict) to ConflictChoice.KEEP_LOCAL), syncEngine.answers.toList())
    }

  // endregion

  @Test
  fun `when the app starts in Offline then it knows the state of the queue and follows it after the change to Online`() =
    runTest {
      val status = SyncStatus(pendingCount = 2, refused = listOf(refusedCreate))
      queueStatus.value = status
      val feature = launchFeature(AppMode.OFFLINE)
      assertEquals(status, feature.state.value.syncStatus)

      feature.send(MemosAction.Loading.ResetForModeChange(AppMode.ONLINE))
      runCurrent()
      assertEquals(status, feature.state.value.syncStatus)

      queueStatus.value = SyncStatus(pendingCount = 3)
      runCurrent()
      assertEquals(SyncStatus(pendingCount = 3), feature.state.value.syncStatus)
    }

  @Test
  fun `when the queue status cannot be observed then commands go on and the status comes when the store works again`() =
    runTest {
      val failures =
        mapOf<String, () -> Flow<SyncStatus>>(
          "creating the flow" to { error("the database cannot be opened") },
          "collecting the flow" to { flow { error("the database cannot be read") } },
        )
      failures.forEach { (failure, observeBroken) ->
        var isBroken = true
        val status = SyncStatus(pendingCount = 2)
        memosRepository.createMemoResult = Result.success(Memo(name = "memos/1", content = failure))
        val feature = launchFeature(AppMode.OFFLINE) { if (isBroken) observeBroken() else flowOf(status) }

        isBroken = false
        feature.confirmNewNote(failure)
        advanceTimeBy(9.seconds)
        assertEquals(
          listOf(failure),
          feature.state.value.memos
            .map { it.content },
        )
        assertEquals(SyncStatus(), feature.state.value.syncStatus, failure)

        advanceTimeBy(2.seconds)
        assertEquals(status, feature.state.value.syncStatus, failure)
      }
    }

  private fun TestScope.launchFeature(
    appMode: AppMode = AppMode.ONLINE,
    engine: SyncEngine = GatedSyncEngine(),
    observeQueue: () -> Flow<SyncStatus> = { queueStatus },
  ): Feature<MemosAction, MemosState, MemosEffect, Nothing> {
    val feature = createMemosFeature(createDependencies(engine, observeQueue), appMode)
    feature.launchIn(backgroundScope)
    runCurrent()
    return feature
  }

  private fun closeGate(): CompletableDeferred<Unit> = CompletableDeferred<Unit>().also { gate = it }

  private suspend fun <T> behindGate(call: suspend () -> T): T {
    val gateOfCall = gate
    val result = runSuspendCatching { call() }
    gateOfCall.await()
    return result.getOrThrow()
  }

  private fun TestScope.waitForDebounce() {
    advanceTimeBy(1.minutes)
    runCurrent()
  }

  private fun calls(): List<Int> =
    listOf(
      memosRepository.cachedMemosCalls,
      memosRepository.listMemosCalls,
      memosRepository.createMemoCalls,
      memosRepository.updateMemoCalls,
      memosRepository.deleteMemoCalls,
      syncEngine.performSyncCallCount,
      syncEngine.answers.size,
    )

  private inner class GatedMemosRepository : MemosRepository {
    override suspend fun listMemos(): List<Memo> = behindGate { memosRepository.listMemos() }

    override suspend fun cachedMemos(): List<Memo> = behindGate { memosRepository.cachedMemos() }

    override suspend fun updateMemo(
      memo: Memo,
      content: String,
    ): Memo = behindGate { memosRepository.updateMemo(memo, content) }

    override suspend fun createMemo(content: String): Memo = behindGate { memosRepository.createMemo(content) }

    override suspend fun deleteMemo(memo: Memo) = behindGate { memosRepository.deleteMemo(memo) }
  }

  private inner class GatedSyncEngine : SyncEngine by syncEngine {
    override suspend fun performSync(): SyncResult = behindGate { syncEngine.performSync() }

    override suspend fun resolveConflicts(
      conflicts: List<SyncConflict>,
      choice: ConflictChoice,
    ): SyncResult = behindGate { syncEngine.resolveConflicts(conflicts, choice) }
  }

  /** Takes one call after the other, as the real engine does. */
  private class OrderedSyncEngine(
    private val engine: SyncEngine,
  ) : SyncEngine by engine {
    private val mutex = Mutex()

    override suspend fun performSync(): SyncResult = mutex.withLock { engine.performSync() }

    override suspend fun resolveConflicts(
      conflicts: List<SyncConflict>,
      choice: ConflictChoice,
    ): SyncResult = mutex.withLock { engine.resolveConflicts(conflicts, choice) }
  }

  private class ObservedSyncQueue(
    private val observe: () -> Flow<SyncStatus>,
  ) : SyncQueueRepository by FakeSyncQueueRepository() {
    override fun observeSyncStatus(): Flow<SyncStatus> = observe()
  }

  private fun createDependencies(
    engine: SyncEngine,
    observeQueue: () -> Flow<SyncStatus>,
  ): MemosDependencies {
    val repository = GatedMemosRepository()
    return MemosDependencies(
      loadMemos = LoadMemosUseCase(repository),
      loadCachedMemos = LoadCachedMemosUseCase(repository),
      loadCredentials = LoadCredentialsUseCase(credentialsRepository),
      onlineAccountStore = FakeOnlineAccountStore(),
      createMemo = CreateMemoUseCase(repository),
      updateMemo = UpdateMemoUseCase(repository),
      deleteMemo = DeleteMemoUseCase(repository),
      loadSyncDebounceDuration = LoadSyncDebounceDurationUseCase(FakePreferencesRepository()),
      syncEngine = engine,
      syncQueueRepository = ObservedSyncQueue(observeQueue),
      clock = clock,
    )
  }
}
