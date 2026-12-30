package space.be1ski.vibits.feature.memos.presentation

import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.reducer.memosReducer
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.memos.presentation.state.WriteFailure
import space.be1ski.vibits.feature.sync.domain.model.ConflictType
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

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
      localMemo = testMemo,
      serverMemo = testMemo.copy(content = "Server content"),
      conflictType = ConflictType.BOTH_MODIFIED,
    )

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
      send(MemosAction.Sync.SyncCompleted(listOf(testMemo)))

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

      send(MemosAction.Sync.SyncCompleted(listOf(olderDailyMemo, newerNote)))

      assertEquals(listOf("memos/note", "memos/daily"), state.memos.map { it.name })
    }

  @Test
  fun `when SyncConflictDetected then shows conflict dialog`() =
    memosReducer.test(MemosState(isSyncing = true)) {
      send(MemosAction.Sync.SyncConflictDetected(listOf(testConflict), listOf(testMemo)))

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
      send(MemosAction.Sync.SyncFailed(ServerFailure(503, ServerFailure.Retry.SYNC), null))

      assertState { !isSyncing && serverFailure == ServerFailure(503, ServerFailure.Retry.SYNC) }
      assertNoEffects()
    }

  @Test
  fun `when SyncStatusUpdated then updates sync status`() {
    val status = SyncStatus(pendingCount = 5, failedCount = 1)
    memosReducer.test(MemosState()) {
      send(MemosAction.Sync.SyncStatusUpdated(status))

      assertState { syncStatus.pendingCount == 5 && syncStatus.failedCount == 1 }
      assertNoEffects()
    }
  }

  @Test
  fun `when ResolveKeepLocal then closes the conflict dialog, starts syncing and emits ForceLocalSync`() =
    memosReducer.test(MemosState(syncConflicts = listOf(testConflict), showConflictDialog = true)) {
      send(MemosAction.Sync.ResolveKeepLocal)

      assertState { isSyncing && !showConflictDialog }
      assertCommands(MemosEffect.ForceLocalSync)
    }

  @Test
  fun `when ResolveKeepServer then emits ForceServerSync with the operation ids from the action`() {
    val newerConflict = testConflict.copy(operation = testOperation.copy(id = "op2", memoName = "memos/2"))
    memosReducer.test(MemosState(syncConflicts = listOf(testConflict, newerConflict))) {
      send(MemosAction.Sync.ResolveKeepServer(setOf("op1")))

      assertCommands(MemosEffect.ForceServerSync(setOf("op1")))
    }
  }

  @Test
  fun `when a sync ends in a conflict then its memos, the dialog and nothing of the old failure are shown`() {
    val olderMemo = testMemo.copy(name = "memos/0", createTime = Instant.fromEpochMilliseconds(500L))
    val oldFailure = ServerFailure(503, ServerFailure.Retry.SYNC)
    memosReducer.test(MemosState(isSyncing = true, serverFailure = oldFailure, memosRevision = 3)) {
      send(MemosAction.Sync.SyncConflictDetected(listOf(testConflict), listOf(olderMemo, testMemo)))

      assertEquals(listOf(testMemo, olderMemo), state.memos)
      assertState { memosRevision == 4 && initialDataLoaded && showConflictDialog && serverFailure == null && !isSyncing }
    }
  }

  @Test
  fun `when a failed sync carries memos then the screen shows them and offers its own retry`() {
    val olderMemo = testMemo.copy(name = "memos/0", createTime = Instant.fromEpochMilliseconds(500L))
    val failure = ServerFailure(503, ServerFailure.Retry.FORCE_LOCAL_SYNC)
    memosReducer.test(MemosState(isSyncing = true, memosRevision = 3)) {
      send(MemosAction.Sync.SyncFailed(failure, listOf(olderMemo, testMemo)))

      assertEquals(listOf(testMemo, olderMemo), state.memos)
      assertEquals(failure, state.serverFailure)
      assertState { memosRevision == 4 && initialDataLoaded && !isSyncing }
    }
  }

  @Test
  fun `when a sync completes before the first load of a mode then the data counts as loaded`() =
    memosReducer.test(MemosState(isSyncing = true)) {
      send(MemosAction.Sync.SyncCompleted(emptyList()))

      assertState { initialDataLoaded }
    }

  @Test
  fun `when ResolveKeepServer then closes the conflict dialog and keeps syncing`() =
    memosReducer.test(MemosState(syncConflicts = listOf(testConflict), showConflictDialog = true)) {
      send(MemosAction.Sync.ResolveKeepServer(setOf("op1")))

      assertState { isSyncing && !showConflictDialog }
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
      send(MemosAction.Sync.SyncCompleted(listOf(testMemo)))

      assertState { memos.isEmpty() }
      assertNoEffects()
    }

  @Test
  fun `when SyncConflictDetected in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Sync.SyncConflictDetected(listOf(testConflict), listOf(testMemo)))

      assertState { syncConflicts.isEmpty() && !showConflictDialog }
      assertNoEffects()
    }

  @Test
  fun `when SyncFailed in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Sync.SyncFailed(ServerFailure(null, ServerFailure.Retry.SYNC), null))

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
  fun `when ResolveKeepLocal in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Sync.ResolveKeepLocal)

      assertState { !isSyncing }
      assertNoEffects()
    }

  @Test
  fun `when ResolveKeepServer in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Sync.ResolveKeepServer(setOf("op1")))

      assertState { !isSyncing }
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
  fun `hasPendingSync returns true when there are pending operations`() {
    val state = MemosState(syncStatus = SyncStatus(pendingCount = 3))
    assertTrue(state.hasPendingSync)
  }

  @Test
  fun `hasPendingSync returns false when no pending operations`() {
    val state = MemosState(syncStatus = SyncStatus(pendingCount = 0))
    assertFalse(state.hasPendingSync)
  }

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
      send(MemosAction.Sync.SyncCompleted(listOf(testMemo)))

      assertState { memosRevision == 6 }
    }
  }
}
