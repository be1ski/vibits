package space.be1ski.vibits.feature.memos.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.SaveCredentialsUseCase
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
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadSyncDebounceDurationUseCase
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncEngine
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class MemosFeatureTest {
  private val memosRepository = FakeMemosRepository()
  private val syncEngine = FakeSyncEngine()
  private val queueStatus = MutableStateFlow(SyncStatus())
  private val memo = Memo(name = "memos/1", content = "note", createTime = Instant.parse("2026-12-01T10:00:00Z"))
  private val privateMemo = memo.copy(content = "private note")
  private val memoOfB = memo.copy(name = "memos/b", content = "note of B")

  /** A call of the repository or the engine takes its result at once and returns when the gate it found is open. */
  private var gate = CompletableDeferred(Unit)

  @Test
  fun `when debounced syncs are waiting then a memo save starts at once`() =
    runTest {
      val feature = launchFeature()

      repeat(16) { feature.send(MemosAction.Sync.StartSync) }
      feature.confirmNewNote("note")
      runCurrent()

      assertEquals(1, memosRepository.createMemoCalls)
      assertEquals(0, syncEngine.performSyncCallCount)
    }

  // region Results of an earlier mode or account

  @Test
  fun `when a cache read ends after the change to Demo then nothing changes`() = assertDroppedInDemo(MemosAction.Loading.RefreshMemos)

  @Test
  fun `when a list request ends after the change to Demo then nothing changes`() = assertDroppedInDemo(MemosAction.Loading.LoadMemos)

  @Test
  fun `when a sync ends after the change to Demo then nothing changes`() = assertDroppedInDemo(MemosAction.Sync.StartSync)

  @Test
  fun `when a create ends after the change to Demo then nothing changes`() =
    assertDroppedInDemo(MemosAction.Crud.CreateMemo("private note"))

  @Test
  fun `when an update ends after the change to Demo then nothing changes`() =
    assertDroppedInDemo(MemosAction.Crud.UpdateMemo("memos/1", "private note"))

  @Test
  fun `when a delete ends after the change to Demo then nothing changes`() = assertDroppedInDemo(MemosAction.Crud.DeleteMemo("memos/1"))

  @Test
  fun `when a create fails after the change to Demo then nothing changes`() =
    assertDroppedInDemo(MemosAction.Crud.CreateMemo("private note"), createResult = Result.failure(IllegalStateException("disk I/O error")))

  @Test
  fun `when a keep-local sync fails after the change to Demo then nothing changes and the memos are not read again`() =
    assertDroppedInDemo(MemosAction.Sync.ResolveKeepLocal)

  @Test
  fun `when a keep-server sync ends in a conflict after the change to Demo then nothing changes and the memos are not read again`() =
    assertDroppedInDemo(MemosAction.Sync.ResolveKeepServer(setOf("op-1")))

  private fun assertDroppedInDemo(
    action: MemosAction,
    createResult: Result<Memo> = Result.success(privateMemo.copy(name = "memos/2")),
  ) = runTest {
    memosRepository.cachedMemosResult = listOf(privateMemo)
    memosRepository.listMemosResult = Result.success(listOf(privateMemo))
    memosRepository.createMemoResult = createResult
    memosRepository.updateMemoResult = Result.success(privateMemo)
    syncEngine.performSyncResult = SyncResult.Success(listOf(privateMemo))
    syncEngine.forceLocalSyncResult = SyncResult.Error("connection lost", exception = null, memos = null)
    syncEngine.forceServerSyncResult = SyncResult.Conflict(conflicts = emptyList(), memos = listOf(privateMemo))
    val feature = launchFeature()
    val onlineGate = closeGate()
    feature.send(action)
    waitForDebounce()

    gate = CompletableDeferred(Unit)
    memosRepository.listMemosResult = Result.success(listOf(memo))
    feature.send(MemosAction.Loading.ResetForModeChange(AppMode.DEMO))
    feature.send(MemosAction.Loading.LoadMemos)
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
    assertDroppedAfterTokenChange(MemosAction.Crud.CreateMemo("private note"))

  @Test
  fun `when a list request of A ends after the list of B has loaded then the list of B stays`() =
    assertDroppedAfterTokenChange(MemosAction.Loading.LoadMemos)

  @Test
  fun `when a list request of A fails after the list of B has loaded then no failure is shown`() =
    assertDroppedAfterTokenChange(MemosAction.Loading.LoadMemos, listResult = Result.failure(IllegalStateException("connection lost")))

  private fun assertDroppedAfterTokenChange(
    action: MemosAction,
    listResult: Result<List<Memo>> = Result.success(listOf(privateMemo)),
  ) = runTest {
    memosRepository.cachedMemosResult = listOf(privateMemo)
    memosRepository.listMemosResult = listResult
    memosRepository.createMemoResult = Result.success(privateMemo.copy(name = "memos/2"))
    syncEngine.performSyncResult = SyncResult.Success(listOf(privateMemo))
    val feature = launchFeature()
    val gateOfA = closeGate()
    feature.send(action)
    waitForDebounce()

    gate = CompletableDeferred(Unit)
    memosRepository.listMemosResult = Result.success(listOf(memoOfB))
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
      val feature = launchFeature(isOfflineMode = true)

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

  private fun Feature<MemosAction, MemosState, MemosEffect, Nothing>.confirmNewNote(text: String) {
    send(MemosAction.CreateDialog.ShowCreateDialog)
    send(MemosAction.CreateDialog.UpdateCreateContent(text))
    send(MemosAction.CreateDialog.ConfirmCreateDialog)
  }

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

      assertEquals(0, syncEngine.performSyncCallCount)
      assertEquals(changedState, feature.state.value)
    }

  @Test
  fun `when neither the mode nor the account changes then a waiting sync runs and shows its result`() =
    runTest {
      syncEngine.performSyncResult = SyncResult.Success(listOf(memo))
      val feature = launchFeature()
      val syncGate = closeGate()

      feature.send(MemosAction.Sync.StartSync)
      waitForDebounce()
      assertTrue(feature.state.value.isSyncing)
      syncGate.complete(Unit)
      runCurrent()

      assertEquals(1, syncEngine.performSyncCallCount)
      assertEquals(listOf(memo), feature.state.value.memos)
      assertFalse(feature.state.value.isSyncing)
    }

  // endregion

  @Test
  fun `when the app starts in Offline then it knows the state of the queue and follows it after the change to Online`() =
    runTest {
      queueStatus.value = SyncStatus(pendingCount = 2, failedCount = 1)
      val feature = launchFeature(isOfflineMode = true)
      assertEquals(SyncStatus(pendingCount = 2, failedCount = 1), feature.state.value.syncStatus)

      feature.send(MemosAction.Loading.ResetForModeChange(AppMode.ONLINE))
      runCurrent()
      assertEquals(SyncStatus(pendingCount = 2, failedCount = 1), feature.state.value.syncStatus)

      queueStatus.value = SyncStatus(pendingCount = 3)
      runCurrent()
      assertEquals(SyncStatus(pendingCount = 3), feature.state.value.syncStatus)
    }

  private fun TestScope.launchFeature(isOfflineMode: Boolean = false): Feature<MemosAction, MemosState, MemosEffect, Nothing> {
    val feature = createMemosFeature(createDependencies(), isOfflineMode)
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
    )

  private inner class GatedMemosRepository : MemosRepository {
    override suspend fun listMemos(): List<Memo> = behindGate { memosRepository.listMemos() }

    override suspend fun cachedMemos(): List<Memo> = behindGate { memosRepository.cachedMemos() }

    override suspend fun updateMemo(
      name: String,
      content: String,
    ): Memo = behindGate { memosRepository.updateMemo(name, content) }

    override suspend fun createMemo(content: String): Memo = behindGate { memosRepository.createMemo(content) }

    override suspend fun deleteMemo(name: String) = behindGate { memosRepository.deleteMemo(name) }
  }

  private inner class GatedSyncEngine : SyncEngine by syncEngine {
    override suspend fun performSync(): SyncResult = behindGate { syncEngine.performSync() }

    override suspend fun forceLocalSync(): SyncResult = behindGate { syncEngine.forceLocalSync() }

    override suspend fun forceServerSync(operationIds: Set<String>): SyncResult = behindGate { syncEngine.forceServerSync(operationIds) }
  }

  private inner class ObservedSyncQueue : SyncQueueRepository by FakeSyncQueueRepository() {
    override fun observeSyncStatus(): Flow<SyncStatus> = queueStatus

    override suspend fun getSyncStatus(): SyncStatus = queueStatus.value
  }

  private fun createDependencies(): MemosDependencies {
    val repository = GatedMemosRepository()
    val credentialsRepository = FakeCredentialsRepository(Credentials(baseUrl = "https://memos.example.com", token = "test-token"))
    return MemosDependencies(
      loadMemos = LoadMemosUseCase(repository),
      loadCachedMemos = LoadCachedMemosUseCase(repository),
      loadCredentials = LoadCredentialsUseCase(credentialsRepository),
      saveCredentials = SaveCredentialsUseCase(credentialsRepository),
      createMemo = CreateMemoUseCase(repository),
      updateMemo = UpdateMemoUseCase(repository),
      deleteMemo = DeleteMemoUseCase(repository),
      loadSyncDebounceDuration = LoadSyncDebounceDurationUseCase(FakePreferencesRepository()),
      syncEngine = GatedSyncEngine(),
      syncQueueRepository = ObservedSyncQueue(),
    )
  }
}
