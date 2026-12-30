package space.be1ski.vibits.feature.memos.presentation

import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.PostFilter
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.reducer.memosReducer
import space.be1ski.vibits.feature.memos.presentation.state.EditDraft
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class MemosReducerTest {
  private val testMemo =
    Memo(
      name = "memos/1",
      content = "Test content",
      createTime = Instant.fromEpochMilliseconds(1000L),
      updateTime = Instant.fromEpochMilliseconds(2000L),
    )

  private val onlineState = MemosState(baseUrl = "https://api.com", token = "token123")
  private val loadFailure = ServerFailure(503, ServerFailure.Retry.LOAD)
  private val syncFailure = ServerFailure(503, ServerFailure.Retry.SYNC)
  private val conflict =
    SyncConflict(
      operation = SyncOperation(id = "op1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "local"),
      localMemo = testMemo.copy(content = "local"),
      serverMemo = testMemo,
      conflictType = ConflictType.SERVER_NEWER,
    )

  @Test
  fun `when UpdateBaseUrl then updates baseUrl and clears error`() =
    memosReducer.test(MemosState(writeFailure = WriteFailure.SAVE)) {
      send(MemosAction.Credentials.UpdateBaseUrl("https://example.com"))

      assertState { baseUrl == "https://example.com" && writeFailure == null }
      assertNoEffects()
    }

  @Test
  fun `when UpdateToken then updates token and clears error`() =
    memosReducer.test(MemosState(writeFailure = WriteFailure.SAVE)) {
      send(MemosAction.Credentials.UpdateToken("secret-token"))

      assertState { token == "secret-token" && writeFailure == null }
      assertNoEffects()
    }

  @Test
  fun `when EditCredentials then sets credentials mode, clears the write failure and emits LoadCredentials`() =
    memosReducer.test(MemosState(writeFailure = WriteFailure.DELETE)) {
      send(MemosAction.Credentials.EditCredentials)

      assertState { credentialsMode && writeFailure == null }
      assertCommands(MemosEffect.LoadCredentials)
    }

  @Test
  fun `when CredentialsLoaded then updates baseUrl and token`() =
    memosReducer.test(MemosState()) {
      send(MemosAction.Credentials.CredentialsLoaded("https://api.com", "token123"))

      assertState { baseUrl == "https://api.com" && token == "token123" }
      assertNoEffects()
    }

  @Test
  fun `when LoadMemos without credentials then opens the credentials form and clears the write failure`() =
    memosReducer.test(MemosState(baseUrl = "", token = "", writeFailure = WriteFailure.DELETE)) {
      send(MemosAction.Loading.LoadMemos)

      assertState { credentialsMode && writeFailure == null }
      assertNoEffects()
    }

  @Test
  fun `when LoadMemos with credentials then starts loading and clears the write failure before the answer`() =
    memosReducer.test(MemosState(baseUrl = "https://api.com", token = "token123", writeFailure = WriteFailure.DELETE)) {
      send(MemosAction.Loading.LoadMemos)

      assertState { isLoading && !credentialsMode && writeFailure == null }
      assertCommands(MemosEffect.LoadRemoteMemos)
    }

  @Test
  fun `when LoadCachedMemos then emits LoadCachedMemos effect`() =
    memosReducer.test(MemosState()) {
      send(MemosAction.Loading.LoadCachedMemos)

      assertCommands(MemosEffect.LoadCachedMemos)
    }

  @Test
  fun `when the stored memos of a local mode are read then they are shown and nothing else is loaded`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Loading.CachedMemosLoaded(listOf(testMemo)))

      assertState { memos == listOf(testMemo) && initialDataLoaded && !isLoading }
      assertNoEffects()
    }

  @Test
  fun `when the stored memos are read online then they are shown and one load starts`() =
    memosReducer.test(onlineState) {
      send(MemosAction.Loading.CachedMemosLoaded(listOf(testMemo)))

      assertState { memos == listOf(testMemo) && initialDataLoaded && isLoading && remoteLoadsInFlight == 1 }
      assertCommands(MemosEffect.LoadRemoteMemos)
    }

  @Test
  fun `when the stored memos are read or cannot be read online during a load then no second load starts`() =
    listOf(MemosAction.Loading.CachedMemosLoaded(listOf(testMemo)), MemosAction.Loading.CachedMemosFailed).forEach { cacheResult ->
      memosReducer.test(onlineState) {
        send(MemosAction.Loading.LoadMemos)
        send(cacheResult)

        assertEquals(1, state.remoteLoadsInFlight, "$cacheResult")
        assertNoEffects()
      }
    }

  @Test
  fun `when the stored memos are read online without credentials then they are shown and the credentials form opens`() =
    memosReducer.test(MemosState()) {
      send(MemosAction.Loading.CachedMemosLoaded(listOf(testMemo)))

      assertState { memos == listOf(testMemo) && initialDataLoaded && credentialsMode }
      assertNoEffects()
    }

  @Test
  fun `when the stored memos are read online after a list came to the screen then it stays and the load starts`() =
    listOf(listOf(testMemo.copy(name = "memos/existing")), emptyList()).forEach { shown ->
      memosReducer.test(onlineState) {
        send(MemosAction.Loading.MemosLoaded(shown))
        send(MemosAction.Loading.CachedMemosLoaded(listOf(testMemo)))

        assertEquals(shown, state.memos)
        assertHasCommand<MemosEffect.LoadRemoteMemos>()
      }
    }

  @Test
  fun `when the stored memos of a local mode are read after a list came to the screen then it stays`() =
    listOf(listOf(testMemo.copy(name = "local/existing")), emptyList()).forEach { shown ->
      memosReducer.test(MemosState(isOfflineMode = true)) {
        send(MemosAction.Loading.MemosLoaded(shown))
        send(MemosAction.Loading.CachedMemosLoaded(listOf(testMemo)))

        assertEquals(shown, state.memos)
        assertNoEffects()
      }
    }

  @Test
  fun `when a memo is created before the first read ends then the read still shows all stored memos`() {
    val olderMemo = testMemo.copy(name = "memos/0", createTime = Instant.fromEpochMilliseconds(500L))
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Crud.MemoCreated(testMemo, null))
      send(MemosAction.Loading.CachedMemosLoaded(listOf(testMemo, olderMemo)))

      assertEquals(listOf(testMemo, olderMemo), state.memos)
      assertTrue(state.initialDataLoaded)
    }
  }

  @Test
  fun `when CachedMemosLoaded with empty cache in offline mode then marks as loaded`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Loading.CachedMemosLoaded(emptyList()))

      assertState { memos.isEmpty() && initialDataLoaded }
      assertNoEffects()
    }

  @Test
  fun `when CachedMemosLoaded with empty cache in online mode then loads from server`() =
    memosReducer.test(onlineState) {
      send(MemosAction.Loading.CachedMemosLoaded(emptyList()))

      assertState { memos.isEmpty() && !initialDataLoaded && isLoading }
      assertHasCommand<MemosEffect.LoadRemoteMemos>()
    }

  @Test
  fun `when ResetForModeChange to OFFLINE then clears memos and sets isOfflineMode true`() =
    memosReducer.test(MemosState(memos = listOf(testMemo), initialDataLoaded = true, remoteLoadsInFlight = 1)) {
      send(MemosAction.Loading.ResetForModeChange(AppMode.OFFLINE))

      assertState { memos.isEmpty() && !initialDataLoaded && !isLoading && isOfflineMode }
      assertCommands(MemosEffect.LoadCachedMemos)
    }

  @Test
  fun `when the mode switches to OFFLINE during a keep-server sync then isSyncing is reset`() =
    memosReducer.test(MemosState(showConflictDialog = true)) {
      send(MemosAction.Sync.ResolveKeepServer(setOf("op1")))
      send(MemosAction.Loading.ResetForModeChange(AppMode.OFFLINE))

      assertState { !isSyncing }
    }

  @Test
  fun `when the mode switches to DEMO during a keep-server sync then isSyncing is reset`() =
    memosReducer.test(MemosState(showConflictDialog = true)) {
      send(MemosAction.Sync.ResolveKeepServer(setOf("op1")))
      send(MemosAction.Loading.ResetForModeChange(AppMode.DEMO))

      assertState { !isSyncing }
    }

  @Test
  fun `when ResetForModeChange to ONLINE then clears memos and sets isOfflineMode false`() =
    memosReducer.test(MemosState(memos = listOf(testMemo), initialDataLoaded = true, remoteLoadsInFlight = 1, isOfflineMode = true)) {
      send(MemosAction.Loading.ResetForModeChange(AppMode.ONLINE))

      assertState { memos.isEmpty() && !initialDataLoaded && !isLoading && !isOfflineMode }
      assertCommands(MemosEffect.LoadCachedMemos)
    }

  @Test
  fun `when MemosLoaded then updates memos and leaves the write failure`() =
    memosReducer.test(MemosState(writeFailure = WriteFailure.DELETE)) {
      send(MemosAction.Loading.MemosLoaded(listOf(testMemo)))

      assertState { memos.size == 1 && writeFailure == WriteFailure.DELETE && initialDataLoaded }
      assertNoEffects()
    }

  @Test
  fun `when CreateMemo then emits CreateMemo effect`() =
    memosReducer.test(MemosState()) {
      send(MemosAction.Crud.CreateMemo("New memo content"))

      assertCommands(MemosEffect.CreateMemo("New memo content", null))
    }

  @Test
  fun `when UpdateMemo then emits UpdateMemo effect`() =
    memosReducer.test(MemosState()) {
      send(MemosAction.Crud.UpdateMemo("memos/1", "Updated content"))

      assertCommands(MemosEffect.UpdateMemo("memos/1", "Updated content", null))
    }

  @Test
  fun `when DeleteMemo then emits DeleteMemo effect`() =
    memosReducer.test(MemosState()) {
      send(MemosAction.Crud.DeleteMemo("memos/1"))

      val effect = assertHasCommand<MemosEffect.DeleteMemo>()
      assertEquals("memos/1", effect.name)
    }

  @Test
  fun `when MemoCreated then adds memo and triggers sync`() =
    memosReducer.test(MemosState(memos = listOf(testMemo))) {
      send(MemosAction.Crud.MemoCreated(Memo(name = "memos/2", content = "New"), null))

      assertState { memos.size == 2 }
      assertCommands(MemosEffect.PerformSync)
    }

  @Test
  fun `when MemoCreated and a sync already brought the memo then there is one card with the created text`() {
    val fromSync = Memo(name = "memos/new", content = "text from the sync")
    memosReducer.test(MemosState(memos = listOf(testMemo, fromSync))) {
      val created = fromSync.copy(content = "created text")

      send(MemosAction.Crud.MemoCreated(created, null))

      assertState { memos.toSet() == setOf(testMemo, created) && memos.size == 2 }
      assertCommands(MemosEffect.PerformSync)
    }
  }

  @Test
  fun `when MemoUpdated then updates memo and triggers sync`() =
    memosReducer.test(MemosState(memos = listOf(testMemo))) {
      send(MemosAction.Crud.MemoUpdated(testMemo.copy(content = "Updated content"), null))

      assertState { memos.size == 1 && memos.first().content == "Updated content" }
      assertCommands(MemosEffect.PerformSync)
    }

  @Test
  fun `when MemoUpdated Online for a memo that is not in the list then it is in its place there and one sync follows`() {
    val newest = testMemo.copy(name = "memos/2", createTime = Instant.fromEpochMilliseconds(3000L))
    val saved = Memo(name = "memos/gone", content = "a restored edit", createTime = Instant.fromEpochMilliseconds(2000L))
    memosReducer.test(MemosState(memos = listOf(newest, testMemo))) {
      send(MemosAction.Crud.MemoUpdated(saved, null))

      assertState { memos == listOf(newest, saved, testMemo) }
      assertCommands(MemosEffect.PerformSync)
    }
  }

  @Test
  fun `when MemoUpdated without a server for a memo that is not in the list then the list stays and the stored memos are read`() =
    memosReducer.test(MemosState(memos = listOf(testMemo), isOfflineMode = true)) {
      send(MemosAction.Crud.MemoUpdated(Memo(name = "memos/gone", content = "a restored edit"), null))

      assertState { memos == listOf(testMemo) }
      assertCommands(MemosEffect.RefreshMemos)
    }

  @Test
  fun `when MemoDeleted then removes memo and triggers sync`() =
    memosReducer.test(MemosState(memos = listOf(testMemo))) {
      send(MemosAction.Crud.MemoDeleted("memos/1"))

      assertState { memos.isEmpty() }
      assertCommands(MemosEffect.PerformSync)
    }

  @Test
  fun `when MemoCreated in offline mode then does not trigger sync`() =
    memosReducer.test(MemosState(memos = listOf(testMemo), isOfflineMode = true)) {
      send(MemosAction.Crud.MemoCreated(Memo(name = "memos/2", content = "New"), null))

      assertState { memos.size == 2 }
      assertNoEffects()
    }

  @Test
  fun `when a write without a dialog fails then its failure is set`() =
    memosReducer.test(MemosState()) {
      send(MemosAction.Crud.OperationFailed(WriteFailure.DELETE, null))

      assertEquals(WriteFailure.DELETE, state.writeFailure)
      assertNoEffects()
    }

  @Test
  fun `when MemosLoaded then memos are sorted by update time descending`() =
    memosReducer.test(MemosState()) {
      val oldMemo = Memo(name = "memos/old", updateTime = Instant.fromEpochMilliseconds(1000L))
      val newMemo = Memo(name = "memos/new", updateTime = Instant.fromEpochMilliseconds(2000L))

      send(MemosAction.Loading.MemosLoaded(listOf(oldMemo, newMemo)))

      assertState { memos.first().name == "memos/new" && memos.last().name == "memos/old" }
    }

  @Test
  fun `when MemosLoaded with tracking posts then sorted by tracked date not creation time`() =
    memosReducer.test(MemosState()) {
      val trackingJan15 =
        Memo(
          name = "memos/jan15",
          content = "#daily 2026-01-15\n\n#habits/exercise",
          createTime = Instant.fromEpochMilliseconds(3000L),
        )
      val trackingJan20 =
        Memo(
          name = "memos/jan20",
          content = "#daily 2026-01-20\n\n#habits/reading",
          createTime = Instant.fromEpochMilliseconds(1000L),
        )
      val regularPost =
        Memo(
          name = "memos/regular",
          content = "Just a regular post",
          createTime = Instant.fromEpochMilliseconds(2000L),
        )

      send(MemosAction.Loading.MemosLoaded(listOf(trackingJan15, regularPost, trackingJan20)))

      assertState {
        memos.size == 3 &&
          memos[0].name == "memos/jan20" &&
          memos[1].name == "memos/jan15" &&
          memos[2].name == "memos/regular"
      }
    }

  @Test
  fun `when LoadMemos in offline mode then only the local memos are loaded`() =
    memosReducer.test(MemosState(baseUrl = "https://api.com", token = "token", isOfflineMode = true)) {
      send(MemosAction.Loading.LoadMemos)

      assertState { isLoading }
      assertCommands(MemosEffect.LoadLocalMemos)
    }

  @Test
  fun `when ShowCreateDialog then opens dialog with empty content`() =
    memosReducer.test(MemosState()) {
      send(MemosAction.CreateDialog.ShowCreateDialog)

      assertState { showCreateDialog && createDialogContent == "" }
      assertNoEffects()
    }

  @Test
  fun `when UpdateCreateContent then updates create dialog content`() =
    memosReducer.test(MemosState(showCreateDialog = true)) {
      send(MemosAction.CreateDialog.UpdateCreateContent("New content"))

      assertState { createDialogContent == "New content" }
      assertNoEffects()
    }

  @Test
  fun `when DismissCreateDialog then closes dialog and clears content and failure`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Some content", createDialogFailed = true)) {
      send(MemosAction.CreateDialog.DismissCreateDialog)

      assertState { !showCreateDialog && createDialogContent == "" && !createDialogFailed }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmCreateDialog with content then keeps dialog open while saving and emits CreateMemo`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "  New memo  ")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)

      assertState { showCreateDialog && createDialogContent == "  New memo  " && createDialogSaving }
      assertCommands(MemosEffect.CreateMemo("New memo", 1))
    }

  @Test
  fun `when the memo is created then the create dialog closes and clears the text`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.Crud.MemoCreated(Memo(name = "memos/2", content = "Buy milk"), 1))

      assertState { !showCreateDialog && createDialogContent == "" && !createDialogSaving && memos.size == 1 }
    }

  @Test
  fun `when creating a memo fails then the dialog stays open with the typed text and the failure`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))

      assertState { showCreateDialog && createDialogContent == "Buy milk" && !createDialogSaving && createDialogFailed }
      assertNoEffects()
    }

  @Test
  fun `when creating a memo fails then the error stays in the dialog only`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))

      assertEquals(null, state.writeFailure)
    }

  @Test
  fun `when retrying after a failed create then emits CreateMemo with a new attempt and clears the failure`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
      send(MemosAction.CreateDialog.ConfirmCreateDialog)

      assertState { showCreateDialog && createDialogSaving && !createDialogFailed }
      assertCommands(MemosEffect.CreateMemo("Buy milk", 2))
    }

  @Test
  fun `when a retried create succeeds then no error is left`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.Crud.MemoCreated(Memo(name = "memos/2", content = "Buy milk"), 2))

      assertState { !showCreateDialog && !createDialogFailed && writeFailure == null }
    }

  @Test
  fun `when ConfirmCreateDialog while saving then does not create a second memo`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.CreateDialog.ConfirmCreateDialog)

      assertEquals(listOf<MemosEffect>(MemosEffect.CreateMemo("Buy milk", 1)), allEmittedCommands)
    }

  @Test
  fun `when text arrives after ConfirmCreateDialog then the dialog keeps the confirmed text`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.CreateDialog.UpdateCreateContent("Buy milk and eggs"))

      assertState { createDialogContent == "Buy milk" && createDialogSaving }
      assertNoEffects()
      assertEquals(listOf<MemosEffect>(MemosEffect.CreateMemo("Buy milk", 1)), allEmittedCommands)
    }

  @Test
  fun `when text arrives after ConfirmCreateDialog and the memo is created then the dialog closes`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.CreateDialog.UpdateCreateContent("Buy milk and eggs"))

      assertState { createDialogContent == "Buy milk" }

      send(MemosAction.Crud.MemoCreated(Memo(name = "memos/2", content = "Buy milk"), 1))
      assertState { !showCreateDialog && createDialogContent == "" && !createDialogSaving }
    }

  @Test
  fun `when text arrives after ConfirmCreateDialog and the create fails then the confirmed text stays editable`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.CreateDialog.UpdateCreateContent("Buy milk and eggs"))
      send(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))

      assertState { showCreateDialog && createDialogContent == "Buy milk" && createDialogFailed }

      send(MemosAction.CreateDialog.UpdateCreateContent("Buy milk and bread"))
      assertState { createDialogContent == "Buy milk and bread" }
    }

  @Test
  fun `when a delete fails before the create dialog confirms then the dialog shows no failure`() =
    memosReducer.test(MemosState(memos = listOf(testMemo))) {
      send(MemosAction.Crud.DeleteMemo("memos/1"))
      send(MemosAction.CreateDialog.ShowCreateDialog)
      send(MemosAction.CreateDialog.UpdateCreateContent("Buy milk"))
      send(MemosAction.Crud.OperationFailed(WriteFailure.DELETE, null))

      assertState { showCreateDialog && createDialogContent == "Buy milk" && !createDialogFailed }
      assertEquals(WriteFailure.DELETE, state.writeFailure)

      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      assertCommands(MemosEffect.CreateMemo("Buy milk", 1))
    }

  @Test
  fun `when a delete fails while the create dialog is saving then the dialog keeps saving`() =
    memosReducer.test(MemosState(memos = listOf(testMemo))) {
      send(MemosAction.Crud.DeleteMemo("memos/1"))
      send(MemosAction.CreateDialog.ShowCreateDialog)
      send(MemosAction.CreateDialog.UpdateCreateContent("Buy milk"))
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.Crud.OperationFailed(WriteFailure.DELETE, null))

      assertState { showCreateDialog && createDialogContent == "Buy milk" && createDialogSaving && !createDialogFailed }
      assertEquals(WriteFailure.DELETE, state.writeFailure)

      send(MemosAction.Crud.MemoCreated(Memo(name = "memos/2", content = "Buy milk"), 1))
      assertState { !showCreateDialog && createDialogContent == "" }
    }

  @Test
  fun `when an earlier create finishes before the reopened dialog confirms then the reopened dialog keeps its text`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.CreateDialog.DismissCreateDialog)
      send(MemosAction.CreateDialog.ShowCreateDialog)
      send(MemosAction.CreateDialog.UpdateCreateContent("Call mom"))
      send(MemosAction.Crud.MemoCreated(Memo(name = "memos/2", content = "Buy milk"), 1))

      assertState { showCreateDialog && createDialogContent == "Call mom" && !createDialogSaving && memos.size == 1 }

      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      assertCommands(MemosEffect.CreateMemo("Call mom", 2))
    }

  @Test
  fun `when an earlier create finishes while the reopened dialog is saving then the reopened dialog stays open`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.CreateDialog.DismissCreateDialog)
      send(MemosAction.CreateDialog.ShowCreateDialog)
      send(MemosAction.CreateDialog.UpdateCreateContent("Call mom"))
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.Crud.MemoCreated(Memo(name = "memos/2", content = "Buy milk"), 1))

      assertState { showCreateDialog && createDialogContent == "Call mom" && createDialogSaving && memos.size == 1 }

      send(MemosAction.Crud.MemoCreated(Memo(name = "memos/3", content = "Call mom"), 2))
      assertState { !showCreateDialog && createDialogContent == "" && memos.size == 2 }
    }

  @Test
  fun `when an earlier create fails while the reopened dialog is saving then the error goes to the screen`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.CreateDialog.DismissCreateDialog)
      send(MemosAction.CreateDialog.ShowCreateDialog)
      send(MemosAction.CreateDialog.UpdateCreateContent("Call mom"))
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))

      assertState { showCreateDialog && createDialogContent == "Call mom" && createDialogSaving && !createDialogFailed }
      assertEquals(WriteFailure.SAVE, state.writeFailure)
    }

  @Test
  fun `when a create fails while the edit dialog is saving then only the create dialog shows the failure`() =
    memosReducer.test(MemosState(memos = listOf(testMemo), showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)
      send(MemosAction.EditDialog.ShowEditDialog(testMemo))
      send(MemosAction.EditDialog.UpdateEditContent("Edited"))
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))

      assertState { createDialogFailed && !createDialogSaving && editDialogSaving && !editDialogFailed }
    }

  @Test
  fun `when ConfirmCreateDialog with blank content then does nothing`() =
    memosReducer.test(MemosState(showCreateDialog = true, createDialogContent = "   ")) {
      send(MemosAction.CreateDialog.ConfirmCreateDialog)

      assertState { showCreateDialog && createDialogContent == "   " }
      assertNoEffects()
    }

  @Test
  fun `when ShowEditDialog then opens dialog with memo content`() =
    memosReducer.test(MemosState()) {
      send(MemosAction.EditDialog.ShowEditDialog(testMemo))

      assertState { showEditDialog && editDialogContent == testMemo.content && editDialogMemo == testMemo }
      assertNoEffects()
    }

  @Test
  fun `when UpdateEditContent then updates edit dialog content`() =
    memosReducer.test(MemosState(showEditDialog = true, editDialogMemo = testMemo)) {
      send(MemosAction.EditDialog.UpdateEditContent("Updated content"))

      assertState { editDialogContent == "Updated content" }
      assertNoEffects()
    }

  @Test
  fun `when DismissEditDialog then closes dialog and clears state`() =
    memosReducer.test(
      MemosState(showEditDialog = true, editDialogContent = "Content", editDialogMemo = testMemo, editDialogFailed = true),
    ) {
      send(MemosAction.EditDialog.DismissEditDialog)

      assertState { !showEditDialog && editDialogContent == "" && editDialogMemo == null && !editDialogFailed }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditDialog with content then keeps dialog open while saving and emits UpdateMemo`() =
    memosReducer.test(
      MemosState(showEditDialog = true, editDialogContent = "  Updated  ", editDialogMemo = testMemo, editDialogFailed = true),
    ) {
      send(MemosAction.EditDialog.ConfirmEditDialog)

      assertState {
        showEditDialog && editDialogContent == "  Updated  " && editDialogMemo == testMemo && editDialogSaving &&
          !editDialogFailed
      }
      assertCommands(MemosEffect.UpdateMemo("memos/1", "Updated", 1))
    }

  @Test
  fun `when ConfirmEditDialog with blank content then does nothing`() {
    val blankDraft = MemosState(showEditDialog = true, editDialogContent = "   ", editDialogMemo = testMemo)
    memosReducer.test(blankDraft) {
      send(MemosAction.EditDialog.ConfirmEditDialog)

      assertState(blankDraft)
      assertNoEffects()
    }
  }

  @Test
  fun `when ConfirmEditDialog with null memo then does nothing`() {
    val draftWithoutMemo = MemosState(showEditDialog = true, editDialogContent = "Content", editDialogMemo = null)
    memosReducer.test(draftWithoutMemo) {
      send(MemosAction.EditDialog.ConfirmEditDialog)

      assertState(draftWithoutMemo)
      assertNoEffects()
    }
  }

  @Test
  fun `when the memo is updated then the edit dialog closes and clears its state`() =
    memosReducer.test(
      MemosState(memos = listOf(testMemo), showEditDialog = true, editDialogContent = "Edited", editDialogMemo = testMemo),
    ) {
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.Crud.MemoUpdated(testMemo.copy(content = "Edited"), 1))

      assertState { !showEditDialog && editDialogContent == "" && editDialogMemo == null && !editDialogSaving }
    }

  @Test
  fun `when editing a memo fails then the dialog stays open with the edited text and the failure`() =
    memosReducer.test(MemosState(showEditDialog = true, editDialogContent = "Edited", editDialogMemo = testMemo)) {
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))

      assertState {
        showEditDialog && editDialogContent == "Edited" && editDialogMemo == testMemo && !editDialogSaving &&
          editDialogFailed
      }
      assertNoEffects()
    }

  @Test
  fun `when editing a memo fails then the error stays in the dialog only`() =
    memosReducer.test(MemosState(showEditDialog = true, editDialogContent = "Edited", editDialogMemo = testMemo)) {
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))

      assertEquals(null, state.writeFailure)
    }

  @Test
  fun `when a retried edit succeeds then no error is left`() =
    memosReducer.test(
      MemosState(memos = listOf(testMemo), showEditDialog = true, editDialogContent = "Edited", editDialogMemo = testMemo),
    ) {
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))
      send(MemosAction.EditDialog.ConfirmEditDialog)
      assertCommands(MemosEffect.UpdateMemo("memos/1", "Edited", 2))
      send(MemosAction.Crud.MemoUpdated(testMemo.copy(content = "Edited"), 2))

      assertState { !showEditDialog && !editDialogFailed && writeFailure == null }
    }

  @Test
  fun `when ConfirmEditDialog while saving then does not send a second update`() =
    memosReducer.test(MemosState(showEditDialog = true, editDialogContent = "Edited", editDialogMemo = testMemo)) {
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.EditDialog.ConfirmEditDialog)

      assertEquals(listOf<MemosEffect>(MemosEffect.UpdateMemo("memos/1", "Edited", 1)), allEmittedCommands)
    }

  @Test
  fun `when text arrives after ConfirmEditDialog then the dialog keeps the confirmed text`() =
    memosReducer.test(MemosState(showEditDialog = true, editDialogContent = "Edited", editDialogMemo = testMemo)) {
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.EditDialog.UpdateEditContent("Edited again"))

      assertState { editDialogContent == "Edited" && editDialogSaving }
      assertNoEffects()
      assertEquals(listOf<MemosEffect>(MemosEffect.UpdateMemo("memos/1", "Edited", 1)), allEmittedCommands)
    }

  @Test
  fun `when text arrives after ConfirmEditDialog and the memo is updated then the dialog closes`() =
    memosReducer.test(
      MemosState(memos = listOf(testMemo), showEditDialog = true, editDialogContent = "Edited", editDialogMemo = testMemo),
    ) {
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.EditDialog.UpdateEditContent("Edited again"))

      assertState { editDialogContent == "Edited" }

      send(MemosAction.Crud.MemoUpdated(testMemo.copy(content = "Edited"), 1))
      assertState { !showEditDialog && editDialogContent == "" && !editDialogSaving }
    }

  @Test
  fun `when text arrives after ConfirmEditDialog and the edit fails then the confirmed text stays editable`() =
    memosReducer.test(MemosState(showEditDialog = true, editDialogContent = "Edited", editDialogMemo = testMemo)) {
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.EditDialog.UpdateEditContent("Edited again"))
      send(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))

      assertState { showEditDialog && editDialogContent == "Edited" && editDialogFailed }

      send(MemosAction.EditDialog.UpdateEditContent("Edited once more"))
      assertState { editDialogContent == "Edited once more" }
    }

  @Test
  fun `when a delete fails before the edit dialog confirms then the dialog shows no failure`() =
    memosReducer.test(MemosState(memos = listOf(testMemo))) {
      send(MemosAction.Crud.DeleteMemo("memos/2"))
      send(MemosAction.EditDialog.ShowEditDialog(testMemo))
      send(MemosAction.EditDialog.UpdateEditContent("Edited"))
      send(MemosAction.Crud.OperationFailed(WriteFailure.DELETE, null))

      assertState { showEditDialog && editDialogContent == "Edited" && !editDialogFailed }
      assertEquals(WriteFailure.DELETE, state.writeFailure)

      send(MemosAction.EditDialog.ConfirmEditDialog)
      assertCommands(MemosEffect.UpdateMemo("memos/1", "Edited", 1))
    }

  @Test
  fun `when a delete fails while the edit dialog is saving then the dialog keeps saving`() =
    memosReducer.test(MemosState(memos = listOf(testMemo))) {
      send(MemosAction.Crud.DeleteMemo("memos/2"))
      send(MemosAction.EditDialog.ShowEditDialog(testMemo))
      send(MemosAction.EditDialog.UpdateEditContent("Edited"))
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.Crud.OperationFailed(WriteFailure.DELETE, null))

      assertState { showEditDialog && editDialogContent == "Edited" && editDialogSaving && !editDialogFailed }
      assertEquals(WriteFailure.DELETE, state.writeFailure)

      send(MemosAction.Crud.MemoUpdated(testMemo.copy(content = "Edited"), 1))
      assertState { !showEditDialog && editDialogContent == "" }
    }

  @Test
  fun `when an earlier edit finishes before the reopened dialog confirms then the reopened dialog keeps its text`() =
    memosReducer.test(
      MemosState(memos = listOf(testMemo), showEditDialog = true, editDialogContent = "Edited", editDialogMemo = testMemo),
    ) {
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.EditDialog.DismissEditDialog)
      send(MemosAction.EditDialog.ShowEditDialog(testMemo))
      send(MemosAction.EditDialog.UpdateEditContent("Edited again"))
      send(MemosAction.Crud.MemoUpdated(testMemo.copy(content = "Edited"), 1))

      assertState {
        showEditDialog && editDialogContent == "Edited again" && !editDialogSaving && memos.single().content == "Edited"
      }

      send(MemosAction.EditDialog.ConfirmEditDialog)
      assertCommands(MemosEffect.UpdateMemo("memos/1", "Edited again", 2))
    }

  @Test
  fun `when an earlier edit finishes while the reopened dialog is saving then the reopened dialog stays open`() =
    memosReducer.test(
      MemosState(memos = listOf(testMemo), showEditDialog = true, editDialogContent = "Edited", editDialogMemo = testMemo),
    ) {
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.EditDialog.DismissEditDialog)
      send(MemosAction.EditDialog.ShowEditDialog(testMemo))
      send(MemosAction.EditDialog.UpdateEditContent("Edited again"))
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.Crud.MemoUpdated(testMemo.copy(content = "Edited"), 1))

      assertState {
        showEditDialog && editDialogContent == "Edited again" && editDialogSaving && memos.single().content == "Edited"
      }

      send(MemosAction.Crud.MemoUpdated(testMemo.copy(content = "Edited again"), 2))
      assertState { !showEditDialog && editDialogContent == "" && memos.single().content == "Edited again" }
    }

  @Test
  fun `when an earlier edit fails while the reopened dialog is saving then the error goes to the screen`() =
    memosReducer.test(MemosState(showEditDialog = true, editDialogContent = "Edited", editDialogMemo = testMemo)) {
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.EditDialog.DismissEditDialog)
      send(MemosAction.EditDialog.ShowEditDialog(testMemo))
      send(MemosAction.EditDialog.UpdateEditContent("Edited again"))
      send(MemosAction.EditDialog.ConfirmEditDialog)
      send(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1))

      assertState { showEditDialog && editDialogContent == "Edited again" && editDialogSaving && !editDialogFailed }
      assertEquals(WriteFailure.SAVE, state.writeFailure)
    }

  @Test
  fun `when the next write starts then the failure of the last one is cleared`() {
    val failed =
      MemosState(
        writeFailure = WriteFailure.DELETE,
        showCreateDialog = true,
        createDialogContent = "Buy milk",
        showEditDialog = true,
        editDialogContent = "Edited",
        editDialogMemo = testMemo,
      )
    listOf(
      MemosAction.Crud.DeleteMemo("memos/1"),
      MemosAction.CreateDialog.ConfirmCreateDialog,
      MemosAction.EditDialog.ConfirmEditDialog,
    ).forEach { write ->
      memosReducer.test(failed) {
        send(write)

        assertCommandCount(1)
        assertNull(state.writeFailure, "after $write")
      }
    }
  }

  @Test
  fun `when a delete fails during a load then the answer of the load leaves the failure and the next load clears it`() =
    memosReducer.test(onlineState.copy(memos = listOf(testMemo))) {
      send(MemosAction.Loading.LoadMemos)
      send(MemosAction.Crud.DeleteMemo("memos/1"))
      send(MemosAction.Crud.OperationFailed(WriteFailure.DELETE, null))
      send(MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), emptyList()))
      assertEquals(WriteFailure.DELETE, state.writeFailure)

      send(MemosAction.Loading.LoadMemos)
      assertNull(state.writeFailure)
    }

  @Test
  fun `when a dialog without a text is confirmed then no write starts and the failure stays`() {
    val failed =
      MemosState(writeFailure = WriteFailure.DELETE, showCreateDialog = true, showEditDialog = true, editDialogMemo = testMemo)
    listOf(MemosAction.CreateDialog.ConfirmCreateDialog, MemosAction.EditDialog.ConfirmEditDialog).forEach { confirm ->
      memosReducer.test(failed) {
        send(confirm)

        assertNoEffects()
        assertEquals(WriteFailure.DELETE, state.writeFailure, "after $confirm")
      }
    }
  }

  // ============ Loading Reducer - Additional Tests ============

  @Test
  fun `when RefreshMemos then emits RefreshMemos effect`() =
    memosReducer.test(MemosState()) {
      send(MemosAction.Loading.RefreshMemos)

      assertCommands(MemosEffect.RefreshMemos)
    }

  @Test
  fun `when ChangePostFilter then updates activePostFilter`() =
    memosReducer.test(MemosState(activePostFilter = PostFilter.ALL)) {
      send(MemosAction.Loading.ChangePostFilter(PostFilter.HABIT_TRACKING))

      assertState { activePostFilter == PostFilter.HABIT_TRACKING }
      assertNoEffects()
    }

  @Test
  fun `when ResetForModeChange to DEMO then clears memos and sets isOfflineMode true`() =
    memosReducer.test(MemosState(memos = listOf(testMemo), initialDataLoaded = true, remoteLoadsInFlight = 1)) {
      send(MemosAction.Loading.ResetForModeChange(AppMode.DEMO))

      assertState { memos.isEmpty() && !initialDataLoaded && !isLoading && isOfflineMode }
      assertCommands(MemosEffect.LoadCachedMemos)
    }

  @Test
  fun `when the mode changes then only what outlives a mode stays`() {
    val operation = SyncOperation(id = "op1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "Local")
    val everyFieldChanged =
      MemosState(
        memos = listOf(testMemo),
        memosRevision = 7,
        remoteLoadsInFlight = 2,
        loadGeneration = 3,
        lastRemoteRevision = 6,
        writeFailure = WriteFailure.SAVE,
        serverFailure = loadFailure,
        credentialsMode = true,
        baseUrl = "https://api.com",
        token = "token123",
        isOfflineMode = false,
        activePostFilter = PostFilter.HABIT_TRACKING,
        initialDataLoaded = true,
        lastWriteAttemptId = 5,
        showCreateDialog = true,
        createDialogOpeningId = 8,
        createDialogContent = "Buy bread",
        createDialogAttemptId = 4,
        createDialogFailed = true,
        showEditDialog = true,
        editDialogOpeningId = 9,
        editDialogContent = "Oat milk",
        editDialogMemo = testMemo,
        editDialogAttemptId = 5,
        editDialogFailed = true,
        editDrafts = mapOf("memos/1" to EditDraft(testMemo, "Oat milk")),
        syncStatus = SyncStatus(pendingCount = 1),
        isSyncing = true,
        syncConflicts = listOf(SyncConflict(operation, testMemo, testMemo, ConflictType.BOTH_MODIFIED)),
        showConflictDialog = true,
        showSyncLogDialog = true,
      )
    memosReducer.test(everyFieldChanged) {
      send(MemosAction.Loading.ResetForModeChange(AppMode.DEMO))

      assertState(
        MemosState(
          memosRevision = 8,
          loadGeneration = 4,
          baseUrl = "https://api.com",
          token = "token123",
          isOfflineMode = true,
          activePostFilter = PostFilter.HABIT_TRACKING,
          createDialogOpeningId = 8,
          createDialogContent = "Buy bread",
          editDialogOpeningId = 9,
          syncStatus = SyncStatus(pendingCount = 1),
        ),
      )
      assertCommands(MemosEffect.LoadCachedMemos)
    }
  }

  @Test
  fun `when the address or the token changes then nothing waits for the results of the old ones`() {
    val running =
      onlineState.copy(
        isSyncing = true,
        remoteLoadsInFlight = 2,
        showCreateDialog = true,
        createDialogContent = "Buy bread",
        createDialogAttemptId = 1,
        showEditDialog = true,
        editDialogContent = "Oat milk",
        editDialogMemo = testMemo,
        editDialogAttemptId = 2,
      )
    val idle =
      running.copy(
        loadGeneration = 1,
        isSyncing = false,
        remoteLoadsInFlight = 0,
        createDialogAttemptId = null,
        editDialogAttemptId = null,
      )
    memosReducer.test(running) {
      send(MemosAction.Credentials.UpdateBaseUrl("https://new.example"))
      assertState(idle.copy(baseUrl = "https://new.example"))
    }
    memosReducer.test(running) {
      send(MemosAction.Credentials.UpdateToken("token456"))
      assertState(idle.copy(token = "token456"))
    }
  }

  // ============ Server Loads ============

  @Test
  fun `when LoadMemos online then one server load is counted`() =
    memosReducer.test(onlineState) {
      send(MemosAction.Loading.LoadMemos)

      assertEquals(1, state.remoteLoadsInFlight)
      assertHasCommand<MemosEffect.LoadRemoteMemos>()
    }

  @Test
  fun `when the cache is empty online then one server load is counted`() =
    memosReducer.test(onlineState) {
      send(MemosAction.Loading.CachedMemosLoaded(emptyList()))

      assertEquals(1, state.remoteLoadsInFlight)
      assertCommands(MemosEffect.LoadRemoteMemos)
    }

  @Test
  fun `when two server loads overlap then the count holds until the second result`() =
    memosReducer.test(onlineState) {
      send(MemosAction.Loading.LoadMemos)
      send(MemosAction.Loading.LoadMemos)
      assertEquals(2, state.remoteLoadsInFlight)

      send(MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), emptyList()))
      assertEquals(1, state.remoteLoadsInFlight)

      send(MemosAction.Loading.RemoteMemosFailed(ServerFailure(null, ServerFailure.Retry.LOAD), null))
      assertEquals(0, state.remoteLoadsInFlight)
    }

  @Test
  fun `when a local refresh or a crud result arrives during a load then the count and the server revision stay`() =
    memosReducer.test(onlineState.copy(memosRevision = 3, lastRemoteRevision = 2)) {
      send(MemosAction.Loading.LoadMemos)

      send(MemosAction.Loading.MemosLoaded(listOf(testMemo)))
      assertEquals(1, state.remoteLoadsInFlight)

      listOf(
        MemosAction.Crud.MemoCreated(testMemo.copy(name = "memos/2"), null),
        MemosAction.Crud.MemoUpdated(testMemo.copy(content = "Updated content"), null),
        MemosAction.Crud.MemoDeleted("memos/2"),
        MemosAction.Crud.OperationFailed(WriteFailure.DELETE, null),
      ).forEach { action ->
        send(action)
        assertEquals(1, state.remoteLoadsInFlight, "after $action")
        assertEquals(2, state.lastRemoteRevision, "after $action")
      }
    }

  @Test
  fun `when a write ends during a load then isLoading stays until the load ends`() {
    val bothSaving = onlineState.copy(memos = listOf(testMemo), createDialogAttemptId = 1, editDialogAttemptId = 2)
    listOf(
      MemosAction.Crud.MemoCreated(testMemo.copy(name = "memos/2"), 1),
      MemosAction.Crud.MemoUpdated(testMemo.copy(content = "Updated content"), 2),
      MemosAction.Crud.MemoDeleted("memos/1"),
      MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 1),
      MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 2),
      MemosAction.Crud.OperationFailed(WriteFailure.DELETE, null),
    ).forEach { result ->
      memosReducer.test(bothSaving) {
        send(MemosAction.Loading.LoadMemos)
        send(result)
        assertTrue(state.isLoading, "after $result")

        send(MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), emptyList()))
        assertFalse(state.isLoading, "after $result and the load")
      }
    }
  }

  @Test
  fun `when the cache is refreshed during a load then isLoading stays until the load ends`() =
    memosReducer.test(onlineState) {
      send(MemosAction.Loading.LoadMemos)
      send(MemosAction.Loading.MemosLoaded(listOf(testMemo)))
      assertTrue(state.isLoading)

      send(MemosAction.Loading.RemoteMemosFailed(loadFailure, null))
      assertFalse(state.isLoading)
    }

  @Test
  fun `when the offline cache cannot be read during a load then isLoading stays until the load ends`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Loading.LoadMemos)
      send(MemosAction.Loading.CachedMemosFailed)
      assertTrue(state.isLoading)

      send(MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), emptyList()))
      assertFalse(state.isLoading)
    }

  @Test
  fun `when a write starts without a load then isLoading stays false`() {
    val bothOpen =
      onlineState.copy(
        showCreateDialog = true,
        createDialogContent = "Buy milk",
        showEditDialog = true,
        editDialogContent = "Edited",
        editDialogMemo = testMemo,
      )
    listOf(
      MemosAction.Crud.CreateMemo("Buy milk"),
      MemosAction.Crud.UpdateMemo("memos/1", "Edited"),
      MemosAction.Crud.DeleteMemo("memos/1"),
      MemosAction.CreateDialog.ConfirmCreateDialog,
      MemosAction.EditDialog.ConfirmEditDialog,
    ).forEach { write ->
      memosReducer.test(bothOpen) {
        send(write)

        assertCommandCount(1)
        assertFalse(state.isLoading, "after $write")
      }
    }
  }

  @Test
  fun `when a server load succeeds then its memos are shown and the write failure stays`() =
    memosReducer.test(onlineState.copy(remoteLoadsInFlight = 1, writeFailure = WriteFailure.DELETE)) {
      send(MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), emptyList()))

      assertEquals(listOf(testMemo), state.memos)
      assertState { !isLoading && writeFailure == WriteFailure.DELETE && initialDataLoaded }
      assertNoEffects()
    }

  @Test
  fun `when a server load succeeds then its revision is remembered`() =
    memosReducer.test(onlineState.copy(memosRevision = 3, remoteLoadsInFlight = 1)) {
      send(MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), emptyList()))
      assertEquals(4, state.memosRevision)
      assertEquals(4, state.lastRemoteRevision)
      assertEquals(0, state.remoteLoadsInFlight)

      send(MemosAction.Loading.MemosLoaded(listOf(testMemo)))
      assertEquals(5, state.memosRevision)
      assertEquals(4, state.lastRemoteRevision)
    }

  @Test
  fun `when a server load fails then the data stays and the typed failure is set`() =
    memosReducer.test(
      onlineState.copy(
        memos = listOf(testMemo),
        memosRevision = 7,
        lastRemoteRevision = 4,
        remoteLoadsInFlight = 1,
        initialDataLoaded = true,
      ),
    ) {
      send(MemosAction.Loading.RemoteMemosFailed(loadFailure, null))

      assertEquals(listOf(testMemo), state.memos)
      assertEquals(7, state.memosRevision)
      assertEquals(4, state.lastRemoteRevision)
      assertEquals(loadFailure, state.serverFailure)
      assertState { !isLoading && hasSyncError && showsLastLoadedData }
      assertEquals(0, state.remoteLoadsInFlight)
      assertNoEffects()
    }

  @Test
  fun `when a failed load carries memos then the screen shows them sorted and offers to load again`() {
    val olderMemo = testMemo.copy(name = "memos/0", createTime = Instant.fromEpochMilliseconds(500L))
    memosReducer.test(onlineState.copy(memosRevision = 7, lastRemoteRevision = 4, remoteLoadsInFlight = 1)) {
      send(MemosAction.Loading.RemoteMemosFailed(loadFailure, listOf(olderMemo, testMemo)))

      assertEquals(listOf(testMemo, olderMemo), state.memos)
      assertEquals(8, state.memosRevision)
      assertEquals(4, state.lastRemoteRevision)
      assertEquals(loadFailure, state.serverFailure)
      assertState { initialDataLoaded && !isLoading && remoteLoadsInFlight == 0 }
      assertNoEffects()
    }
  }

  @Test
  fun `when a failed load carries an empty list then the screen is empty`() =
    memosReducer.test(onlineState.copy(memos = listOf(testMemo), memosRevision = 7, remoteLoadsInFlight = 1)) {
      send(MemosAction.Loading.RemoteMemosFailed(loadFailure, emptyList()))

      assertState { memos.isEmpty() && memosRevision == 8 && initialDataLoaded && !isLoading && remoteLoadsInFlight == 0 }
      assertEquals(loadFailure, state.serverFailure)
    }

  @Test
  fun `when the first load of a mode ends in a conflict then its memos and the conflict dialog are shown`() =
    memosReducer.test(onlineState.copy(remoteLoadsInFlight = 1, serverFailure = loadFailure)) {
      send(MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), listOf(conflict)))

      assertEquals(listOf(testMemo), state.memos)
      assertEquals(listOf(conflict), state.syncConflicts)
      assertState { showConflictDialog && initialDataLoaded && serverFailure == null && !isLoading && remoteLoadsInFlight == 0 }
    }

  @Test
  fun `when a load finds no conflicts then the conflict dialog closes`() =
    memosReducer.test(onlineState.copy(syncConflicts = listOf(conflict), showConflictDialog = true, remoteLoadsInFlight = 1)) {
      send(MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), emptyList()))

      assertState { !showConflictDialog && syncConflicts.isEmpty() }
    }

  @Test
  fun `when a retry starts after a failed load then the failure stays until the result`() =
    memosReducer.test(onlineState.copy(memos = listOf(testMemo), serverFailure = loadFailure)) {
      send(MemosAction.Loading.Retry)

      assertEquals(loadFailure, state.serverFailure)
    }

  @Test
  fun `when a server load succeeds after a failure then the failure clears`() =
    memosReducer.test(onlineState.copy(memos = listOf(testMemo), serverFailure = loadFailure, remoteLoadsInFlight = 1)) {
      send(MemosAction.Loading.RemoteMemosLoaded(emptyList(), emptyList()))

      assertEquals(null, state.serverFailure)
      assertState { memos.isEmpty() && !hasSyncError && !showsLastLoadedData }
    }

  @Test
  fun `when the mode resets after a failed load then the failure clears`() =
    memosReducer.test(onlineState.copy(serverFailure = loadFailure)) {
      send(MemosAction.Loading.ResetForModeChange(AppMode.OFFLINE))

      assertEquals(null, state.serverFailure)
    }

  @Test
  fun `when a load returned no memos and the next load fails then the failure marks the last loaded data`() =
    memosReducer.test(onlineState) {
      send(MemosAction.Loading.LoadMemos)
      send(MemosAction.Loading.RemoteMemosLoaded(emptyList(), emptyList()))
      send(MemosAction.Loading.LoadMemos)
      send(MemosAction.Loading.RemoteMemosFailed(loadFailure, null))

      assertEquals(loadFailure, state.serverFailure)
      assertState { memos.isEmpty() && showsLastLoadedData }
    }

  @Test
  fun `when Retry follows a failed sync then the sync runs instead of a list reload`() {
    val pendingLocalMemo = testMemo.copy(name = "memos/new", content = "Created offline")
    memosReducer.test(onlineState.copy(memos = listOf(testMemo, pendingLocalMemo), syncStatus = SyncStatus(pendingCount = 1))) {
      send(MemosAction.Sync.SyncFailed(syncFailure, null))
      send(MemosAction.Loading.Retry)

      assertCommands(MemosEffect.PerformSyncNow)
      assertState { isSyncing && remoteLoadsInFlight == 0 && memos == listOf(testMemo, pendingLocalMemo) }
    }
  }

  @Test
  fun `when Retry follows a failed keep-server sync then a regular sync runs`() =
    memosReducer.test(onlineState.copy(showConflictDialog = true)) {
      send(MemosAction.Sync.ResolveKeepServer(setOf("op1")))
      send(MemosAction.Sync.SyncFailed(ServerFailure(503, ServerFailure.Retry.SYNC), null))
      send(MemosAction.Loading.Retry)

      assertCommands(MemosEffect.PerformSyncNow)
      assertState { isSyncing }
    }

  @Test
  fun `when Retry follows a failed keep-local sync then the keep-local sync repeats`() =
    memosReducer.test(onlineState.copy(serverFailure = ServerFailure(503, ServerFailure.Retry.FORCE_LOCAL_SYNC))) {
      send(MemosAction.Loading.Retry)

      assertCommands(MemosEffect.ForceLocalSync)
      assertState { isSyncing }
    }

  @Test
  fun `when Retry follows a failed load then the list reloads`() =
    memosReducer.test(onlineState.copy(serverFailure = loadFailure)) {
      send(MemosAction.Loading.Retry)

      assertCommands(MemosEffect.LoadRemoteMemos)
      assertEquals(1, state.remoteLoadsInFlight)
    }

  @Test
  fun `when Retry follows a sync without credentials then the credentials form opens`() =
    memosReducer.test(MemosState(serverFailure = ServerFailure(null, ServerFailure.Retry.LOAD))) {
      send(MemosAction.Loading.Retry)

      assertState { credentialsMode }
      assertNoCommands()
    }

  @Test
  fun `when Retry is sent twice after a failed load then one load starts`() =
    memosReducer.test(onlineState.copy(serverFailure = loadFailure)) {
      send(MemosAction.Loading.Retry)
      send(MemosAction.Loading.Retry)

      assertEquals(listOf<MemosEffect>(MemosEffect.LoadRemoteMemos), allEmittedCommands)
      assertEquals(1, state.remoteLoadsInFlight)
    }

  @Test
  fun `when Retry is sent twice after a failed sync then one sync starts`() =
    memosReducer.test(onlineState.copy(serverFailure = syncFailure)) {
      send(MemosAction.Loading.Retry)
      send(MemosAction.Loading.Retry)

      assertEquals(listOf<MemosEffect>(MemosEffect.PerformSyncNow), allEmittedCommands)
    }

  @Test
  fun `when Retry comes without a failure then nothing starts`() =
    memosReducer.test(onlineState) {
      send(MemosAction.Loading.Retry)

      assertNoEffects()
      assertEquals(0, state.remoteLoadsInFlight)
    }

  @Test
  fun `when the first load fails with an empty cache then the failure stays through Retry and an empty answer opens the account`() =
    memosReducer.test(onlineState) {
      send(MemosAction.Loading.CachedMemosLoaded(emptyList()))
      assertNull(state.firstLoadFailure)

      send(MemosAction.Loading.RemoteMemosFailed(loadFailure, null))
      assertEquals(loadFailure, state.firstLoadFailure)
      assertFalse(state.initialDataLoaded)

      send(MemosAction.Loading.Retry)
      assertEquals(loadFailure, state.firstLoadFailure)
      assertEquals(1, state.remoteLoadsInFlight)

      send(MemosAction.Loading.RemoteMemosLoaded(emptyList(), emptyList()))
      assertState { initialDataLoaded && memos.isEmpty() && firstLoadFailure == null && serverFailure == null }
    }

  @Test
  fun `when the retried first load fails again then the new failure shows`() =
    memosReducer.test(onlineState) {
      val noStatus = ServerFailure(null, ServerFailure.Retry.LOAD)
      send(MemosAction.Loading.CachedMemosLoaded(emptyList()))
      send(MemosAction.Loading.RemoteMemosFailed(loadFailure, null))
      send(MemosAction.Loading.Retry)
      send(MemosAction.Loading.RemoteMemosFailed(noStatus, null))

      assertEquals(noStatus, state.firstLoadFailure)
    }

  @Test
  fun `when the offline memos cannot be read before the first load then the first load fails with a Retry that reads them again`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      val readFailure = ServerFailure(null, ServerFailure.Retry.LOAD)
      send(MemosAction.Loading.CachedMemosFailed)

      assertState { !isLoading && !initialDataLoaded && memos.isEmpty() }
      assertEquals(readFailure, state.firstLoadFailure)
      assertNoEffects()

      send(MemosAction.Loading.Retry)
      assertHasCommand<MemosEffect.LoadLocalMemos>()
    }

  @Test
  fun `when the cache cannot be read online then the load starts and its failure offers Retry`() =
    memosReducer.test(onlineState) {
      send(MemosAction.Loading.CachedMemosFailed)

      assertState { isLoading && remoteLoadsInFlight == 1 && serverFailure == null }
      assertHasCommand<MemosEffect.LoadRemoteMemos>()

      send(MemosAction.Loading.RemoteMemosFailed(loadFailure, null))
      assertEquals(loadFailure, state.firstLoadFailure)
    }

  @Test
  fun `when the offline memos cannot be read after the first load then nothing changes`() {
    val loaded = MemosState(isOfflineMode = true, initialDataLoaded = true, memos = listOf(testMemo))
    memosReducer.test(loaded) {
      send(MemosAction.Loading.CachedMemosFailed)

      assertEquals(loaded, state)
      assertNoEffects()
    }
  }

  @Test
  fun `when the same base URL and token are set again then the running load still counts`() =
    memosReducer.test(onlineState) {
      send(MemosAction.Loading.LoadMemos)
      send(MemosAction.Credentials.UpdateBaseUrl("https://api.com"))
      send(MemosAction.Credentials.UpdateToken("token123"))
      assertEquals(0, state.loadGeneration)
      assertEquals(1, state.remoteLoadsInFlight)

      send(MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), emptyList()))

      assertEquals(listOf(testMemo), state.memos)
      assertEquals(0, state.remoteLoadsInFlight)
    }

  // ============ Crud Reducer - Additional Tests ============

  @Test
  fun `when MemoUpdated in offline mode then does not trigger sync`() =
    memosReducer.test(MemosState(memos = listOf(testMemo), isOfflineMode = true)) {
      send(MemosAction.Crud.MemoUpdated(testMemo.copy(content = "Updated content"), null))

      assertState { memos.size == 1 && memos.first().content == "Updated content" }
      assertNoEffects()
    }

  @Test
  fun `when MemoDeleted in offline mode then does not trigger sync`() =
    memosReducer.test(MemosState(memos = listOf(testMemo), isOfflineMode = true)) {
      send(MemosAction.Crud.MemoDeleted("memos/1"))

      assertState { memos.isEmpty() }
      assertNoEffects()
    }

  // ============ Sync Reducer Tests ============

  @Test
  fun `when StartSync in online mode then emits PerformSync without setting isSyncing`() =
    memosReducer.test(MemosState(isOfflineMode = false, writeFailure = WriteFailure.SAVE)) {
      send(MemosAction.Sync.StartSync)

      assertState { !isSyncing && writeFailure == WriteFailure.SAVE }
      assertCommands(MemosEffect.PerformSync)
    }

  @Test
  fun `when StartSync in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Sync.StartSync)

      assertState { !isSyncing }
      assertNoEffects()
    }

  @Test
  fun `when SyncCompleted in online mode then updates memos, clears sync state and leaves the write failure`() {
    val syncedMemos = listOf(testMemo.copy(name = "memos/synced"))
    memosReducer.test(
      MemosState(
        isOfflineMode = false,
        isSyncing = true,
        syncConflicts =
          listOf(
            SyncConflict(
              operation = SyncOperation(id = "op1", type = SyncOperationType.CREATE, memoName = "memos/1", content = "content"),
              localMemo = testMemo,
              serverMemo = null,
              conflictType = ConflictType.SERVER_NEWER,
            ),
          ),
        showConflictDialog = true,
        writeFailure = WriteFailure.DELETE,
      ),
    ) {
      send(MemosAction.Sync.SyncCompleted(syncedMemos))

      assertState {
        memos.size == 1 &&
          memos.first().name == "memos/synced" &&
          !isSyncing &&
          syncConflicts.isEmpty() &&
          !showConflictDialog &&
          writeFailure == WriteFailure.DELETE
      }
      assertNoEffects()
    }
  }

  @Test
  fun `when SyncCompleted in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true, isSyncing = true)) {
      send(MemosAction.Sync.SyncCompleted(listOf(testMemo)))

      assertState { isSyncing }
      assertNoEffects()
    }

  @Test
  fun `when SyncConflictDetected in online mode then updates conflicts and shows dialog`() {
    val conflicts =
      listOf(
        SyncConflict(
          operation = SyncOperation(id = "op1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "content"),
          localMemo = testMemo,
          serverMemo = testMemo.copy(content = "Server content"),
          conflictType = ConflictType.BOTH_MODIFIED,
        ),
      )
    memosReducer.test(MemosState(isOfflineMode = false, isSyncing = true)) {
      send(MemosAction.Sync.SyncConflictDetected(conflicts, emptyList()))

      assertState {
        !isSyncing &&
          syncConflicts.size == 1 &&
          showConflictDialog
      }
      assertNoEffects()
    }
  }

  @Test
  fun `when SyncConflictDetected in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true, isSyncing = true)) {
      send(MemosAction.Sync.SyncConflictDetected(emptyList(), emptyList()))

      assertState { isSyncing && !showConflictDialog }
      assertNoEffects()
    }

  @Test
  fun `when SyncFailed in online mode then sets the typed failure and stops syncing`() =
    memosReducer.test(MemosState(isOfflineMode = false, isSyncing = true, memos = listOf(testMemo))) {
      send(MemosAction.Sync.SyncFailed(syncFailure, null))

      assertEquals(syncFailure, state.serverFailure)
      assertState { !isSyncing && memos == listOf(testMemo) && hasSyncError }
      assertNoEffects()
    }

  @Test
  fun `when sync completes after a failure then the failure clears`() =
    memosReducer.test(MemosState(isOfflineMode = false, isSyncing = true, serverFailure = ServerFailure(null, ServerFailure.Retry.SYNC))) {
      send(MemosAction.Sync.SyncCompleted(listOf(testMemo)))

      assertEquals(null, state.serverFailure)
      assertState { !hasSyncError }
    }

  @Test
  fun `when SyncFailed in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true, isSyncing = true)) {
      send(MemosAction.Sync.SyncFailed(ServerFailure(null, ServerFailure.Retry.SYNC), null))

      assertState { isSyncing && serverFailure == null }
      assertNoEffects()
    }

  @Test
  fun `when SyncStatusUpdated in online mode then updates syncStatus`() {
    val newStatus = SyncStatus(pendingCount = 5, failedCount = 1)
    memosReducer.test(MemosState(isOfflineMode = false)) {
      send(MemosAction.Sync.SyncStatusUpdated(newStatus))

      assertState { syncStatus.pendingCount == 5 && syncStatus.failedCount == 1 }
      assertNoEffects()
    }
  }

  @Test
  fun `when ResolveKeepLocal in online mode then starts syncing and emits ForceLocalSync`() =
    memosReducer.test(MemosState(isOfflineMode = false)) {
      send(MemosAction.Sync.ResolveKeepLocal)

      assertState { isSyncing }
      assertCommands(MemosEffect.ForceLocalSync)
    }

  @Test
  fun `when ResolveKeepLocal in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Sync.ResolveKeepLocal)

      assertState { !isSyncing }
      assertNoEffects()
    }

  @Test
  fun `when ResolveKeepServer in online mode then starts syncing and emits ForceServerSync`() =
    memosReducer.test(MemosState(isOfflineMode = false)) {
      send(MemosAction.Sync.ResolveKeepServer(setOf("op1")))

      assertState { isSyncing }
      assertCommands(MemosEffect.ForceServerSync(setOf("op1")))
    }

  @Test
  fun `when ResolveKeepServer in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true)) {
      send(MemosAction.Sync.ResolveKeepServer(setOf("op1")))

      assertState { !isSyncing }
      assertNoEffects()
    }

  @Test
  fun `when DismissConflictDialog in online mode then hides dialog`() =
    memosReducer.test(MemosState(isOfflineMode = false, showConflictDialog = true)) {
      send(MemosAction.Sync.DismissConflictDialog)

      assertState { !showConflictDialog }
      assertNoEffects()
    }

  @Test
  fun `when DismissConflictDialog in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true, showConflictDialog = true)) {
      send(MemosAction.Sync.DismissConflictDialog)

      assertState { showConflictDialog }
      assertNoEffects()
    }

  @Test
  fun `when ShowSyncLogDialog in online mode then shows dialog`() =
    memosReducer.test(MemosState(isOfflineMode = false)) {
      send(MemosAction.Sync.ShowSyncLogDialog)

      assertState { showSyncLogDialog }
      assertNoEffects()
    }

  @Test
  fun `when ShowSyncLogDialog in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true, showSyncLogDialog = false)) {
      send(MemosAction.Sync.ShowSyncLogDialog)

      assertState { !showSyncLogDialog }
      assertNoEffects()
    }

  @Test
  fun `when DismissSyncLogDialog in online mode then hides dialog`() =
    memosReducer.test(MemosState(isOfflineMode = false, showSyncLogDialog = true)) {
      send(MemosAction.Sync.DismissSyncLogDialog)

      assertState { !showSyncLogDialog }
      assertNoEffects()
    }

  @Test
  fun `when DismissSyncLogDialog in offline mode then does nothing`() =
    memosReducer.test(MemosState(isOfflineMode = true, showSyncLogDialog = true)) {
      send(MemosAction.Sync.DismissSyncLogDialog)

      assertState { showSyncLogDialog }
      assertNoEffects()
    }
}
