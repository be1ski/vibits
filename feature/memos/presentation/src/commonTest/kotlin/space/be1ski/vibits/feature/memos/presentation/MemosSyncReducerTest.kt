package space.be1ski.vibits.feature.memos.presentation

import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.reducer.memosReducer
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.memos.presentation.state.WriteFailure
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

internal val refusedCreate =
  SyncOperation("op-refused", SyncOperationType.CREATE, "memos/refused", "Refused", status = SyncOperationStatus.FAILED)

class MemosSyncReducerTest {
  private val testMemo =
    Memo(
      name = "memos/1",
      content = "Test content",
      createTime = Instant.fromEpochMilliseconds(1000L),
      updateTime = Instant.fromEpochMilliseconds(2000L),
    )

  private val testOperation =
    SyncOperation(
      id = "op1",
      type = SyncOperationType.CREATE,
      memoName = "memos/1",
      content = "Test content",
    )

  private val testConflict =
    SyncConflict(
      operation = testOperation,
      operationIds = setOf("op1"),
      localMemo = testMemo,
      serverMemo = testMemo.copy(content = "Server content"),
    )
  private val otherConflict =
    testConflict.copy(
      operation = testOperation.copy(id = "op2", memoName = "memos/2"),
      operationIds = setOf("op2"),
    )
  private val thirdConflict =
    testConflict.copy(
      operation = testOperation.copy(id = "op3", memoName = "memos/3"),
      operationIds = setOf("op3"),
    )
  private val closedQuestion = MemosState(syncConflicts = listOf(testConflict))
  private val openQuestion = closedQuestion.copy(showConflictDialog = true)
  private val offline = ServerFailure(null, ServerFailure.Retry.SYNC)
  private val withRefusal = SyncStatus(refused = listOf(refusedCreate))
  private val loadedList =
    MemosState(memos = listOf(testMemo), initialDataLoaded = true, baseUrl = "https://memos.example.com", token = "test-token")

  // ========== Sync Actions in Online Mode ==========

  @Test
  fun `when StartSync in online mode then emits PerformSync without setting isSyncing`() =
    memosReducer.test(MemosState(isOfflineMode = false)) {
      send(MemosAction.Sync.StartSync)

      assertState { !isSyncing }
      assertCommands(MemosEffect.PerformSync)
    }

  @Test
  fun `when SyncStarted then sets isSyncing to true and leaves the write failure`() =
    memosReducer.test(MemosState(isOfflineMode = false, writeFailure = WriteFailure.DELETE)) {
      send(MemosAction.Sync.SyncStarted)

      assertState { isSyncing && writeFailure == WriteFailure.DELETE }
      assertNoEffects()
    }

  @Test
  fun `when SyncCompleted then updates memos and leaves the write failure`() =
    memosReducer.test(MemosState(isSyncing = true, writeFailure = WriteFailure.DELETE)) {
      send(MemosAction.Sync.SyncCompleted(listOf(testMemo), emptyList()))

      assertState {
        memos.size == 1 &&
          memos.first().name == "memos/1" &&
          !isSyncing &&
          syncConflicts.isEmpty() &&
          !showConflictDialog &&
          writeFailure == WriteFailure.DELETE
      }
      assertNoEffects()
    }

  @Test
  fun `when SyncCompleted brings an older daily memo first then the newer memo is first on the screen`() =
    memosReducer.test(MemosState(isSyncing = true)) {
      val olderDailyMemo = Memo(name = "memos/daily", content = "#habits/daily 2026-12-01\n\n#habits/a\n")
      val newerNote = Memo(name = "memos/note", content = "note", createTime = Instant.parse("2026-12-20T10:00:00Z"))

      send(MemosAction.Sync.SyncCompleted(listOf(olderDailyMemo, newerNote), emptyList()))

      assertEquals(listOf("memos/note", "memos/daily"), state.memos.map { it.name })
    }

  @Test
  fun `when a sync finds a conflict then shows conflict dialog`() =
    memosReducer.test(MemosState(isSyncing = true)) {
      send(MemosAction.Sync.SyncCompleted(listOf(testMemo), listOf(testConflict)))

      assertState {
        !isSyncing &&
          syncConflicts.size == 1 &&
          showConflictDialog
      }
      assertNoEffects()
    }

  @Test
  fun `when SyncFailed then sets the typed failure`() =
    memosReducer.test(MemosState(isSyncing = true)) {
      send(MemosAction.Sync.SyncFailed(ServerFailure(503, ServerFailure.Retry.SYNC), null, null))

      assertState { !isSyncing && serverFailure == ServerFailure(503, ServerFailure.Retry.SYNC) }
      assertNoEffects()
    }

  @Test
  fun `when SyncStatusUpdated then updates sync status`() {
    val status = SyncStatus(pendingCount = 5, refused = listOf(refusedCreate))
    memosReducer.test(MemosState()) {
      send(MemosAction.Sync.SyncStatusUpdated(status))

      assertState { syncStatus == status }
      assertNoEffects()
    }
  }

  // ========== The App Comes Back to the Front ==========

  @Test
  fun `when the app comes back with a loaded list and no request then a sync is asked for and nothing else changes`() =
    memosReducer.test(loadedList) {
      send(MemosAction.Sync.AppResumed)

      assertState(loadedList)
      assertCommands(MemosEffect.SyncAfterResume)
    }

  @Test
  fun `when the app comes back but cannot or need not sync then nothing happens`() =
    mapOf(
      "Offline or Demo" to loadedList.copy(isOfflineMode = true),
      "no address" to loadedList.copy(baseUrl = ""),
      "no token" to loadedList.copy(token = ""),
      "no first list" to loadedList.copy(initialDataLoaded = false),
      "a load runs" to loadedList.copy(remoteLoadsInFlight = 1),
      "a sync runs" to loadedList.copy(isSyncing = true),
    ).forEach { (reason, before) ->
      memosReducer.test(before) {
        send(MemosAction.Sync.AppResumed)

        assertEquals(before, state, reason)
        assertEquals(emptyList(), commands, reason)
      }
    }

  @Test
  fun `when a sync nobody asked for fails then its memos and conflicts are taken and the failure line stays as it was`() =
    listOf(null, offline).forEach { shownFailure ->
      memosReducer.test(MemosState(isSyncing = true, serverFailure = shownFailure)) {
        send(MemosAction.Sync.SyncFailed(failure = null, listOf(testMemo), listOf(testConflict)))

        assertEquals(shownFailure, state.serverFailure)
        assertEquals(listOf(testMemo), state.memos)
        assertEquals(listOf(testConflict), state.syncConflicts)
        assertState { !isSyncing && showConflictDialog }
        assertNoEffects()
      }
    }

  // ========== Questions ==========

  @Test
  fun `when a sync names only the memo of a closed question then the dialog stays closed`() {
    val changedAgain = testConflict.copy(serverMemo = testMemo.copy(content = "Changed again"))
    memosReducer.test(closedQuestion) {
      send(MemosAction.Sync.SyncCompleted(listOf(testMemo), listOf(changedAgain)))

      assertEquals(listOf(changedAgain), state.syncConflicts)
      assertState { !showConflictDialog }
    }
  }

  @Test
  fun `when a sync names another memo than the closed question then the dialog opens`() =
    memosReducer.test(closedQuestion) {
      send(MemosAction.Sync.SyncCompleted(listOf(testMemo), listOf(testConflict, otherConflict)))

      assertEquals(listOf(testConflict, otherConflict), state.syncConflicts)
      assertState { showConflictDialog }
    }

  @Test
  fun `when a load names the memo of a closed question then the dialog opens also when the load fails after it`() =
    listOf(
      MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), listOf(testConflict)),
      MemosAction.Loading.RemoteMemosFailed(ServerFailure(503, ServerFailure.Retry.LOAD), listOf(testMemo), listOf(testConflict)),
    ).forEach { loadResult ->
      memosReducer.test(closedQuestion.copy(remoteLoadsInFlight = 1)) {
        send(loadResult)

        assertEquals(listOf(testConflict), state.syncConflicts)
        assertState { showConflictDialog }
      }
    }

  @Test
  fun `when a sync leaves one of two open questions then the dialog stays open with this one`() =
    memosReducer.test(MemosState(syncConflicts = listOf(testConflict, otherConflict), showConflictDialog = true)) {
      send(MemosAction.Sync.SyncCompleted(listOf(testMemo), listOf(testConflict)))

      assertEquals(listOf(testConflict), state.syncConflicts)
      assertState { showConflictDialog }
    }

  @Test
  fun `when a result brings the same number of questions about other memos then the dialog closes and the dot opens it`() =
    listOf(
      listOf(testConflict) to listOf(otherConflict),
      listOf(testConflict, otherConflict) to listOf(otherConflict, thirdConflict),
    ).forEach { (shown, brought) ->
      val duringSync = MemosState(syncConflicts = shown, showConflictDialog = true, isSyncing = true)
      val duringLoad = MemosState(syncConflicts = shown, showConflictDialog = true, remoteLoadsInFlight = 1)
      listOf(
        duringSync to MemosAction.Sync.SyncCompleted(listOf(testMemo), brought),
        duringSync to MemosAction.Sync.SyncFailed(offline, listOf(testMemo), brought),
        duringLoad to MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), brought),
        duringLoad to MemosAction.Loading.RemoteMemosFailed(offline, listOf(testMemo), brought),
      ).forEach { (before, result) ->
        memosReducer.test(before) {
          send(result)

          assertEquals(brought, state.syncConflicts)
          assertState("open after $result") { !showConflictDialog }

          send(MemosAction.Sync.SyncStatusClicked)

          assertState { showConflictDialog }
        }
      }
    }

  @Test
  fun `when a result brings another number of questions then the open dialog stays open with them`() =
    listOf(
      listOf(testConflict) to listOf(otherConflict, thirdConflict),
      listOf(testConflict, otherConflict) to listOf(thirdConflict),
    ).forEach { (shown, brought) ->
      memosReducer.test(MemosState(syncConflicts = shown, showConflictDialog = true)) {
        send(MemosAction.Sync.SyncCompleted(listOf(testMemo), brought))

        assertEquals(brought, state.syncConflicts)
        assertState { showConflictDialog }
      }
    }

  @Test
  fun `when a question is settled and the same sync then fails then the question is gone and the failure is shown`() =
    memosReducer.test(openQuestion) {
      send(MemosAction.Sync.SyncFailed(offline, listOf(testMemo), conflicts = emptyList()))

      assertState { !hasSyncConflicts && !showConflictDialog && serverFailure == offline }
    }

  @Test
  fun `when a sync fails after it found a conflict then both are shown`() =
    memosReducer.test(MemosState(isSyncing = true)) {
      send(MemosAction.Sync.SyncFailed(offline, listOf(testMemo), listOf(testConflict)))

      assertEquals(listOf(testConflict), state.syncConflicts)
      assertState { showConflictDialog && serverFailure == offline && !isSyncing }
    }

  @Test
  fun `when a sync or a load fails before the first judgement then the questions stay as they are`() =
    listOf(openQuestion, closedQuestion).forEach { question ->
      listOf(
        question.copy(isSyncing = true) to MemosAction.Sync.SyncFailed(offline, memos = null, conflicts = null),
        question.copy(remoteLoadsInFlight = 1) to MemosAction.Loading.RemoteMemosFailed(offline, memos = null, conflicts = null),
      ).forEach { (before, failure) ->
        memosReducer.test(before) {
          send(failure)

          assertEquals(listOf(testConflict), state.syncConflicts)
          assertEquals(question.showConflictDialog, state.showConflictDialog)
        }
      }
    }

  @Test
  fun `when a question is answered then it is gone at once and the dialog closes and the engine gets the answer`() =
    ConflictChoice.entries.forEach { choice ->
      memosReducer.test(MemosState(syncConflicts = listOf(testConflict, otherConflict), showConflictDialog = true)) {
        send(MemosAction.Sync.ResolveConflicts(listOf(testConflict), choice))

        assertEquals(listOf(otherConflict), state.syncConflicts)
        assertState { isSyncing && !showConflictDialog }
        assertCommands(MemosEffect.ResolveConflicts(listOf(testConflict), choice))
      }
    }

  @Test
  fun `when a question is answered while a request runs then the answer is not taken`() =
    listOf(openQuestion.copy(isSyncing = true), openQuestion.copy(remoteLoadsInFlight = 1)).forEach { before ->
      memosReducer.test(before) {
        send(MemosAction.Sync.ResolveConflicts(listOf(testConflict), ConflictChoice.KEEP_LOCAL))

        assertState(before)
        assertNoEffects()
      }
    }

  @Test
  fun `when an answer has ended then its conflicts are out again and the dialog stays open only for others`() =
    listOf(
      openQuestion.copy(isSyncing = true) to MemosState(isSyncing = true),
      openQuestion.copy(syncConflicts = listOf(testConflict, otherConflict)) to
        MemosState(syncConflicts = listOf(otherConflict), showConflictDialog = true),
      MemosState(syncConflicts = listOf(otherConflict)) to MemosState(syncConflicts = listOf(otherConflict)),
    ).forEach { (before, after) ->
      memosReducer.test(before) {
        send(MemosAction.Sync.ConflictsAnswered(listOf(testConflict)))

        assertState(after)
        assertNoEffects()
      }
    }

  @Test
  fun `when a new conflict of the same memo follows an answer then the dialog opens again`() =
    memosReducer.test(openQuestion) {
      send(MemosAction.Sync.ResolveConflicts(listOf(testConflict), ConflictChoice.KEEP_LOCAL))
      send(MemosAction.Sync.SyncCompleted(listOf(testMemo), listOf(testConflict)))

      assertEquals(listOf(testConflict), state.syncConflicts)
      assertState { showConflictDialog }
    }

  @Test
  fun `when the shown question was replaced by a newer one of the same memo then the answer takes that out too`() =
    memosReducer.test(MemosState(syncConflicts = listOf(testConflict.copy(serverMemo = null)), showConflictDialog = true)) {
      send(MemosAction.Sync.ResolveConflicts(listOf(testConflict), ConflictChoice.KEEP_LOCAL))

      assertState { !hasSyncConflicts }
    }

  @Test
  fun `when the status dot is clicked then the conflicts come before the refused changes and these before the log`() {
    memosReducer.test(closedQuestion.copy(syncStatus = withRefusal)) {
      send(MemosAction.Sync.SyncStatusClicked)

      assertState { showConflictDialog && openRefusals == null && !showSyncLogDialog }
      assertNoEffects()
    }
    memosReducer.test(MemosState(syncStatus = withRefusal)) {
      send(MemosAction.Sync.SyncStatusClicked)

      assertState { !showConflictDialog && openRefusals == listOf(refusedCreate) && !showSyncLogDialog }
      assertNoEffects()
    }
    memosReducer.test(MemosState()) {
      send(MemosAction.Sync.SyncStatusClicked)

      assertState { !showConflictDialog && openRefusals == null && showSyncLogDialog }
      assertNoEffects()
    }
  }

  @Test
  fun `when the line of the refused changes is clicked then the dialog shows them unless they are gone by then`() {
    memosReducer.test(closedQuestion.copy(syncStatus = withRefusal)) {
      send(MemosAction.Sync.ShowRefusedChanges)

      assertState { openRefusals == listOf(refusedCreate) && !showConflictDialog }
      assertNoEffects()
    }
    memosReducer.test(MemosState()) {
      send(MemosAction.Sync.ShowRefusedChanges)

      assertState { openRefusals == null }
      assertNoEffects()
    }
  }

  @Test
  fun `when the queue changes behind the open dialog then it keeps its list and the answer is about that list`() =
    RefusalChoice.entries.forEach { choice ->
      memosReducer.test(MemosState(syncStatus = withRefusal)) {
        send(MemosAction.Sync.ShowRefusedChanges)
        val changed = refusedCreate.copy(status = SyncOperationStatus.TOO_LONG)
        send(MemosAction.Sync.SyncStatusUpdated(SyncStatus(refused = listOf(changed, refusedCreate.copy(id = "op-later")))))
        assertState { openRefusals == listOf(refusedCreate) }

        send(MemosAction.Sync.AnswerRefused(choice))

        assertState { openRefusals == null && isSyncing }
        assertCommands(MemosEffect.AnswerRefused(listOf(refusedCreate), choice))
      }
    }

  @Test
  fun `when the refused changes go and the dialog is closed then a new one does not open it`() =
    memosReducer.test(MemosState(syncStatus = withRefusal)) {
      send(MemosAction.Sync.ShowRefusedChanges)
      send(MemosAction.Sync.SyncStatusUpdated(SyncStatus()))
      assertState { openRefusals == listOf(refusedCreate) }

      send(MemosAction.Sync.DismissRefusedDialog)
      assertState { openRefusals == null }
      send(MemosAction.Sync.SyncStatusUpdated(withRefusal))

      assertState { openRefusals == null && syncStatus == withRefusal && !isSyncing }
      assertNoEffects()
    }

  @Test
  fun `when the refused changes are answered twice then only the first answer counts`() =
    memosReducer.test(MemosState(syncStatus = withRefusal, openRefusals = listOf(refusedCreate))) {
      send(MemosAction.Sync.AnswerRefused(RefusalChoice.DISCARD))
      assertCommands(MemosEffect.AnswerRefused(listOf(refusedCreate), RefusalChoice.DISCARD))

      send(MemosAction.Sync.AnswerRefused(RefusalChoice.SEND_AGAIN))

      assertNoEffects()
    }

  @Test
  fun `when a sync ends with refused changes then no dialog opens`() =
    memosReducer.test(MemosState(isSyncing = true, syncStatus = withRefusal)) {
      send(MemosAction.Sync.SyncCompleted(listOf(testMemo), emptyList()))

      assertState { openRefusals == null && !isSyncing }
      assertNoEffects()
    }

  @Test
  fun `when the mode changes then the dialog of the refused changes closes`() =
    memosReducer.test(MemosState(syncStatus = withRefusal, openRefusals = listOf(refusedCreate))) {
      send(MemosAction.Loading.ResetForModeChange(AppMode.OFFLINE))

      assertState { openRefusals == null && syncStatus == withRefusal }
      assertCommands(MemosEffect.LoadCachedMemos)
    }

  @Test
  fun `when the refused changes are shown or answered or closed in offline mode then nothing happens`() {
    val open = MemosState(isOfflineMode = true, syncStatus = withRefusal, openRefusals = listOf(refusedCreate))
    val closed = open.copy(openRefusals = null)
    listOf(
      closed to MemosAction.Sync.ShowRefusedChanges,
      open to MemosAction.Sync.AnswerRefused(RefusalChoice.DISCARD),
      open to MemosAction.Sync.DismissRefusedDialog,
    ).forEach { (before, action) ->
      memosReducer.test(before) {
        send(action)

        assertState(before)
        assertNoEffects()
      }
    }
  }

  @Test
  fun `when a sync ends in a conflict then its memos and the dialog and nothing of the old failure are shown`() {
    val olderMemo = testMemo.copy(name = "memos/0", createTime = Instant.fromEpochMilliseconds(500L))
    val oldFailure = ServerFailure(503, ServerFailure.Retry.SYNC)
    memosReducer.test(MemosState(isSyncing = true, serverFailure = oldFailure, memosRevision = 3)) {
      send(MemosAction.Sync.SyncCompleted(listOf(olderMemo, testMemo), listOf(testConflict)))

      assertEquals(listOf(testMemo, olderMemo), state.memos)
      assertState { memosRevision == 4 && initialDataLoaded && showConflictDialog && serverFailure == null && !isSyncing }
    }
  }

  @Test
  fun `when a failed sync carries memos then the screen shows them and offers a retry`() {
    val olderMemo = testMemo.copy(name = "memos/0", createTime = Instant.fromEpochMilliseconds(500L))
    val failure = ServerFailure(503, ServerFailure.Retry.SYNC)
    memosReducer.test(MemosState(isSyncing = true, memosRevision = 3)) {
      send(MemosAction.Sync.SyncFailed(failure, listOf(olderMemo, testMemo), null))

      assertEquals(listOf(testMemo, olderMemo), state.memos)
      assertEquals(failure, state.serverFailure)
      assertState { memosRevision == 4 && initialDataLoaded && !isSyncing }
    }
  }

  @Test
  fun `when a sync completes before the first load of a mode then the data counts as loaded`() =
    memosReducer.test(MemosState(isSyncing = true)) {
      send(MemosAction.Sync.SyncCompleted(emptyList(), emptyList()))

      assertState { initialDataLoaded }
    }

  @Test
  fun `when DismissConflictDialog then hides dialog`() =
    memosReducer.test(MemosState(showConflictDialog = true)) {
      send(MemosAction.Sync.DismissConflictDialog)

      assertState { !showConflictDialog }
      assertNoEffects()
    }

  // ========== Sync Actions in Offline Mode (No-ops Except the State of the Queue) ==========

  @Test
  fun `when StartSync in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Sync.StartSync)

      assertState { !isSyncing }
      assertNoEffects()
    }

  @Test
  fun `when SyncCompleted in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true, memos = emptyList())) {
      send(MemosAction.Sync.SyncCompleted(listOf(testMemo), emptyList()))

      assertState { memos.isEmpty() }
      assertNoEffects()
    }

  @Test
  fun `when a sync finds a conflict in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Sync.SyncCompleted(listOf(testMemo), listOf(testConflict)))

      assertState { syncConflicts.isEmpty() && !showConflictDialog }
      assertNoEffects()
    }

  @Test
  fun `when SyncFailed in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Sync.SyncFailed(ServerFailure(null, ServerFailure.Retry.SYNC), null, null))

      assertState { serverFailure == null }
      assertNoEffects()
    }

  @Test
  fun `when SyncStatusUpdated in offline mode then updates sync status`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Sync.SyncStatusUpdated(SyncStatus(pendingCount = 5)))

      assertState(MemosState(isOfflineMode = true, syncStatus = SyncStatus(pendingCount = 5)))
      assertNoEffects()
    }

  @Test
  fun `when ResolveConflicts in offline mode then does nothing`() =
    memosReducer.test(openQuestion.copy(isOfflineMode = true)) {
      send(MemosAction.Sync.ResolveConflicts(listOf(testConflict), ConflictChoice.KEEP_LOCAL))

      assertState(openQuestion.copy(isOfflineMode = true))
      assertNoEffects()
    }

  @Test
  fun `when SyncStatusClicked in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Sync.SyncStatusClicked)

      assertState(MemosState(isOfflineMode = true))
      assertNoEffects()
    }

  @Test
  fun `when DismissConflictDialog in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true, showConflictDialog = true)) {
      send(MemosAction.Sync.DismissConflictDialog)

      // In offline mode, the state shouldn't change from the reducer
      // But showConflictDialog starts as true, and offline mode skips the action
      assertState { showConflictDialog }
      assertNoEffects()
    }

  // ========== Computed Properties ==========

  @Test
  fun `hasSyncConflicts returns true when there are conflicts`() {
    val state = MemosState(syncConflicts = listOf(testConflict))
    assertTrue(state.hasSyncConflicts)
  }

  @Test
  fun `hasSyncConflicts returns false when no conflicts`() {
    val state = MemosState(syncConflicts = emptyList())
    assertFalse(state.hasSyncConflicts)
  }

  @Test
  fun `when SyncCompleted then increments memosRevision`() {
    val initialState = MemosState(memosRevision = 5, isSyncing = true)
    memosReducer.test(initialState) {
      send(MemosAction.Sync.SyncCompleted(listOf(testMemo), emptyList()))

      assertState { memosRevision == 6 }
    }
  }
}
