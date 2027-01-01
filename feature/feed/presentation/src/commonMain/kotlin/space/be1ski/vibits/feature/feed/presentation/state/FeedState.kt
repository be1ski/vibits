package space.be1ski.vibits.feature.feed.presentation.state

import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.feature.feed.presentation.PostFilter
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.unreadView

data class FeedState(
  val view: JournalView = unreadView,
  // Grows with every other journal
  val journalRevision: Int = 0,
  // The revision of the journal that the last pass left
  val lastReadRevision: Int = 0,
  val activePostFilter: PostFilter = PostFilter.ALL,
  val writeFailure: WriteFailure? = null,
  val lastWriteAttemptId: Int = 0,
  // Create dialog
  val showCreateDialog: Boolean = false,
  val createDialogOpeningId: Int = 0,
  val createDialogContent: String = "",
  val createDialogAttemptId: Int? = null,
  val createDialogFailed: Boolean = false,
  // Edit dialog, null when it is closed
  val editDialog: EditDraft? = null,
  val editDialogOpeningId: Int = 0,
  val editDialogAttemptId: Int? = null,
  val editDialogFailed: Boolean = false,
  // Texts of closed edit dialogs by their key
  val editDrafts: Map<String, EditDraft> = emptyMap(),
  // Edits that come back when the view names their owner. Until then it names none
  val waitingEdits: OwnedEdits? = null,
  val showHeldDialog: Boolean = false,
  val showSyncLogDialog: Boolean = false,
) {
  val journal: Journal get() = view.journal
  val owner: String? get() = view.owner
  val meta: Meta? get() = view.meta
  val initialDataLoaded: Boolean get() = view.loaded
  val isPassRunning: Boolean get() = view.state == SyncState.Running

  val failure: SyncState? get() = view.state.takeUnless { it == SyncState.Idle || it == SyncState.Running }
  val firstLoadFailure: SyncState? get() = failure.takeIf { !initialDataLoaded }
  val showsLastLoadedData: Boolean get() = failure != null && initialDataLoaded

  val unsent: List<Unsent> get() = view.unsent
  val held: List<Unsent> get() = unsent.filter { it.error != null }
  val waiting: Int get() = unsent.count { it.error == null }
  val hasSyncError: Boolean get() = failure != null || held.isNotEmpty()

  val createDialogSaving: Boolean get() = createDialogAttemptId != null
  val showEditDialog: Boolean get() = editDialog != null
  val editDialogThought: Thought? get() = editDialog?.thought
  val editDialogContent: String get() = editDialog?.text.orEmpty()
  val editDialogSaving: Boolean get() = editDialogAttemptId != null
}
