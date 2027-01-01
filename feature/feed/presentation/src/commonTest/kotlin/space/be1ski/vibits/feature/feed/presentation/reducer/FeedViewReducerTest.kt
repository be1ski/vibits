package space.be1ski.vibits.feature.feed.presentation.reducer

import kotlinx.serialization.json.JsonObject
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.feed.presentation.PostFilter
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffect
import space.be1ski.vibits.feature.feed.presentation.state.EditDraft
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.state.OwnedEdits
import space.be1ski.vibits.feature.feed.presentation.state.WriteFailure
import space.be1ski.vibits.feature.feed.presentation.state.shownIn
import space.be1ski.vibits.feature.journal.domain.DEMO_OWNER
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class FeedViewReducerTest {
  private val milk = thought("Buy milk", "2027-01-05T08:00:00Z", id = "milk")
  private val mom = thought("Call mom", "2027-01-05T09:00:00Z", id = "mom")
  private val ended = Instant.parse("2027-01-05T10:00:00Z")
  private val view =
    JournalView(
      journal = journal(thoughts = listOf(milk)),
      owner = "account",
      unsent = emptyList(),
      state = SyncState.Idle,
      loaded = true,
      meta = null,
      passEndedAt = ended,
    )
  private val heldEntry = Unsent(DeleteThought("command", "milk", "Buy milk"), moment("2027-01-05T08:00:00Z"), JsonObject(emptyMap()))
  private val shown = FeedState(view = view, journalRevision = 3, lastReadRevision = 2)

  // region Revisions

  @Test
  fun `when the first view comes then it is shown with a new revision`() =
    feedReducer.test(FeedState()) {
      send(FeedAction.Loading.ViewChanged(view))

      assertState(FeedState(view = view, journalRevision = 1, lastReadRevision = 1))
      assertNoEffects()
    }

  @Test
  fun `when a view has the same journal then the revision stays`() =
    feedReducer.test(shown) {
      send(FeedAction.Loading.ViewChanged(view.copy(state = SyncState.NoConnection, unsent = listOf(heldEntry))))

      assertState { journalRevision == 3 && lastReadRevision == 2 && failure == SyncState.NoConnection }
    }

  @Test
  fun `when a change is made here then the revision grows and the one of the last read stays`() =
    feedReducer.test(shown) {
      send(FeedAction.Loading.ViewChanged(view.copy(journal = journal(thoughts = listOf(milk, mom)))))

      assertState { journalRevision == 4 && lastReadRevision == 2 }
    }

  @Test
  fun `when a pass ends whose start was never seen then its revision is the one of the last read`() =
    feedReducer.test(shown) {
      val later = Instant.parse("2027-01-05T10:05:00Z")
      send(FeedAction.Loading.ViewChanged(view.copy(journal = journal(thoughts = listOf(milk, mom)), passEndedAt = later)))

      assertState { journalRevision == 4 && lastReadRevision == 4 }
    }

  @Test
  fun `when a pass ends that brought nothing new then the last read has the revision that is shown`() =
    feedReducer.test(shown) {
      send(FeedAction.Loading.ViewChanged(view.copy(passEndedAt = Instant.parse("2027-01-05T10:05:00Z"))))

      assertState { journalRevision == 3 && lastReadRevision == 3 }
    }

  @Test
  fun `when a journal comes that has no passes then the revision of the last read stays`() =
    feedReducer.test(shown) {
      send(FeedAction.Loading.ViewChanged(view.copy(journal = emptyJournal, owner = OFFLINE_OWNER, passEndedAt = null)))

      assertState { journalRevision == 4 && lastReadRevision == 2 }
    }

  // endregion

  // region Another owner

  @Test
  fun `when a view has another owner then what was opened on the old data closes and the new thought stays`() {
    val open =
      shown.copy(
        view = view.copy(unsent = listOf(heldEntry)),
        activePostFilter = PostFilter.REGULAR,
        writeFailure = WriteFailure.DELETE,
        showCreateDialog = true,
        createDialogContent = "Buy bread",
        editDialog = EditDraft(milk, "Oat milk", heldCommand = null),
        editDialogAttemptId = 7,
        editDialogFailed = true,
        editDrafts = mapOf("mom" to EditDraft(mom, "Call dad", heldCommand = null)),
        showHeldDialog = true,
      )
    val other = view.copy(owner = "other account", unsent = listOf(heldEntry))
    feedReducer.test(open) {
      send(FeedAction.Loading.ViewChanged(other))

      assertState(
        shown.copy(
          view = other,
          activePostFilter = PostFilter.REGULAR,
          showCreateDialog = true,
          createDialogContent = "Buy bread",
        ),
      )
    }
  }

  @Test
  fun `when a tap on a thought comes after the view of another owner then it does nothing even to a copy of the thought`() {
    val other = shown.copy(view = view.copy(owner = OFFLINE_OWNER))
    listOf(FeedAction.Crud.DeleteThought(milk, "account"), FeedAction.EditDialog.ShowEditDialog(milk, "account")).forEach { late ->
      feedReducer.test(other) {
        send(late)

        assertState(other)
        assertNoEffects()
      }
    }
  }

  @Test
  fun `when the answer to a change of another owner comes late then nothing changes`() {
    val open = shown.copy(editDialog = EditDraft(milk, "Oat milk", heldCommand = null), editDialogAttemptId = 7)
    listOf(
      FeedAction.Crud.ThoughtDeleted("milk", "other account"),
      FeedAction.Crud.OperationFailed(WriteFailure.DELETE, null, "other account"),
      FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 6, "other account"),
    ).forEach { late ->
      feedReducer.test(open) {
        send(late)

        assertState(open)
      }
    }
  }

  @Test
  fun `when the save of a new thought fails after the owner has changed then its dialog says so`() =
    feedReducer.test(shown.copy(showCreateDialog = true, createDialogContent = "Buy bread", createDialogAttemptId = 7)) {
      send(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 7, "other account"))

      assertState { showCreateDialog && createDialogFailed && createDialogContent == "Buy bread" && writeFailure == null }
    }

  @Test
  fun `when a view of the same owner comes then what is open stays`() {
    val open =
      shown.copy(
        view = view.copy(unsent = listOf(heldEntry)),
        writeFailure = WriteFailure.DELETE,
        editDialog = EditDraft(milk, "Oat milk", heldCommand = null),
        editDrafts = mapOf("mom" to EditDraft(mom, "Call dad", heldCommand = null)),
        showHeldDialog = true,
      )
    val changed = view.copy(journal = emptyJournal, unsent = listOf(heldEntry))
    feedReducer.test(open) {
      send(FeedAction.Loading.ViewChanged(changed))

      assertState(open.copy(view = changed, journalRevision = 4))
    }
  }

  @Test
  fun `when the view names no owner for a while then the edits wait and come back with theirs`() {
    val edit = EditDraft(milk, "Oat milk", heldCommand = null)
    val closed = mapOf("mom" to EditDraft(mom, "Call dad", heldCommand = null))
    feedReducer.test(shown.copy(editDialog = edit, editDialogAttemptId = 7, editDrafts = closed)) {
      send(FeedAction.Loading.ViewChanged(unreadView))
      assertState { !showEditDialog && editDrafts.isEmpty() && waitingEdits == OwnedEdits("account", edit, closed) }

      send(FeedAction.Loading.ViewChanged(view))
      assertState { editDialog == edit && !editDialogSaving && editDrafts == closed && waitingEdits == null }
    }
  }

  @Test
  fun `when another owner follows the view without one then the waiting edits are dropped`() =
    feedReducer.test(shown.copy(editDialog = EditDraft(milk, "Oat milk", heldCommand = null))) {
      send(FeedAction.Loading.ViewChanged(unreadView))
      send(FeedAction.Loading.ViewChanged(view.copy(owner = "other account")))

      assertState { !showEditDialog && waitingEdits == null }
    }

  @Test
  fun `when the last held change leaves the queue then the dialog closes and does not open with the next one`() =
    feedReducer.test(shown.copy(view = view.copy(unsent = listOf(heldEntry)), showHeldDialog = true)) {
      send(FeedAction.Loading.ViewChanged(view))
      send(FeedAction.Loading.ViewChanged(view.copy(unsent = listOf(heldEntry))))

      assertState { !showHeldDialog }
    }

  // endregion

  // region The mode

  @Test
  fun `when the mode owns the view then the state is shown as it is`() {
    assertEquals(shown, shown.shownIn(AppMode.ONLINE))
    listOf(AppMode.OFFLINE to OFFLINE_OWNER, AppMode.DEMO to DEMO_OWNER).forEach { (mode, owner) ->
      val state = shown.copy(view = view.copy(owner = owner))

      assertEquals(state, state.shownIn(mode))
    }
  }

  @Test
  fun `when the mode does not own the view then nothing of it is shown`() {
    val open =
      shown.copy(
        view = view.copy(unsent = listOf(heldEntry)),
        editDialog = EditDraft(milk, "Oat milk", heldCommand = null),
        showHeldDialog = true,
        showSyncLogDialog = true,
        createDialogContent = "Buy bread",
      )
    listOf(
      AppMode.OFFLINE to "account",
      AppMode.DEMO to OFFLINE_OWNER,
      AppMode.ONLINE to OFFLINE_OWNER,
      AppMode.ONLINE to DEMO_OWNER,
    ).forEach { (mode, owner) ->
      val masked = open.copy(view = open.view.copy(owner = owner)).shownIn(mode)

      assertEquals(unreadView, masked.view, "$mode")
      assertEquals(false, masked.showEditDialog || masked.showHeldDialog || masked.showSyncLogDialog, "$mode")
      assertEquals("Buy bread", masked.createDialogContent, "$mode")
    }
  }

  // endregion

  // region Actions of the screen

  @Test
  fun `when ChangePostFilter then the filter changes`() =
    feedReducer.test(shown) {
      send(FeedAction.Loading.ChangePostFilter(PostFilter.CONFIG))

      assertState(shown.copy(activePostFilter = PostFilter.CONFIG))
      assertNoEffects()
    }

  @Test
  fun `when Retry then a pass starts and the failure of the last write is cleared`() =
    feedReducer.test(shown.copy(writeFailure = WriteFailure.DELETE)) {
      send(FeedAction.Loading.Retry)

      assertState(shown)
      assertCommands(FeedEffect.Synchronize)
    }

  @Test
  fun `when the app resumes then a pass is asked for`() =
    feedReducer.test(shown) {
      send(FeedAction.Sync.AppResumed)

      assertState(shown)
      assertCommands(FeedEffect.SynchronizeAfterResume)
    }

  @Test
  fun `when the sync dot is clicked without held changes then the log opens and closes`() =
    feedReducer.test(shown) {
      send(FeedAction.Sync.StatusClicked)
      assertState(shown.copy(showSyncLogDialog = true))
      assertNoEffects()

      send(FeedAction.Sync.DismissSyncLogDialog)
      assertState(shown)
      assertNoEffects()
    }

  @Test
  fun `when the sync dot is clicked with a held change then it opens and no pass starts`() {
    val holding = shown.copy(view = view.copy(unsent = listOf(heldEntry)))
    feedReducer.test(holding) {
      send(FeedAction.Sync.StatusClicked)

      assertState(holding.copy(showHeldDialog = true))
      assertNoEffects()
    }
  }

  @Test
  fun `when a click on the sync dot comes after the change to a mode without a server then it does nothing`() {
    listOf(OFFLINE_OWNER, DEMO_OWNER).forEach { owner ->
      val local = shown.copy(view = view.copy(owner = owner))
      feedReducer.test(local) {
        send(FeedAction.Sync.StatusClicked)

        assertState(local)
      }
    }
  }

  @Test
  fun `when the view is of a mode without a server then the log closes and with an account it stays open`() {
    listOf(OFFLINE_OWNER to false, DEMO_OWNER to false, null to true, "other account" to true).forEach { (owner, isOpen) ->
      feedReducer.test(shown.copy(showSyncLogDialog = true)) {
        send(FeedAction.Loading.ViewChanged(view.copy(owner = owner)))

        assertEquals(isOpen, state.showSyncLogDialog, "$owner")
      }
    }
  }

  // endregion
}
