package space.be1ski.vibits.feature.memos.presentation.state

import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.PostFilter
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus

data class MemosState(
  val memos: List<Memo> = emptyList(),
  // Made of the memos: whoever changes them in a copy sets both, see withChangedMemos
  val journal: Journal = journalOf(memos),
  val memosRevision: Int = 0,
  val remoteLoadsInFlight: Int = 0,
  // Grows with a change of the mode, the address or the token: what was started before it no longer counts
  val loadGeneration: Int = 0,
  val lastRemoteRevision: Int = 0,
  val writeFailure: WriteFailure? = null,
  val serverFailure: ServerFailure? = null,
  val credentialsMode: Boolean = false,
  val baseUrl: String = "",
  val token: String = "",
  val isOfflineMode: Boolean = false,
  val activePostFilter: PostFilter = PostFilter.ALL,
  val initialDataLoaded: Boolean = false,
  val lastWriteAttemptId: Int = 0,
  // Create dialog
  val showCreateDialog: Boolean = false,
  val createDialogOpeningId: Int = 0,
  val createDialogContent: String = "",
  val createDialogAttemptId: Int? = null,
  val createDialogFailed: Boolean = false,
  // Edit dialog
  val showEditDialog: Boolean = false,
  val editDialogOpeningId: Int = 0,
  val editDialogContent: String = "",
  val editDialogMemo: Memo? = null,
  val editDialogAttemptId: Int? = null,
  val editDialogFailed: Boolean = false,
  // Texts of closed edit dialogs by memo name; the text of an open dialog is in editDialogContent only
  val editDrafts: Map<String, EditDraft> = emptyMap(),
  // Sync state
  val syncStatus: SyncStatus = SyncStatus(),
  val isSyncing: Boolean = false,
  val syncConflicts: List<SyncConflict> = emptyList(),
  val showConflictDialog: Boolean = false,
  // What the open dialog of refused changes shows, whatever the queue does meanwhile; null when it is closed
  val openRefusals: List<SyncOperation>? = null,
  val showSyncLogDialog: Boolean = false,
) {
  val hasCredentials: Boolean get() = baseUrl.isNotBlank() && token.isNotBlank()
  val needsCredentials: Boolean get() = !isOfflineMode && !hasCredentials
  val hasSyncConflicts: Boolean get() = syncConflicts.isNotEmpty()
  val createDialogSaving: Boolean get() = createDialogAttemptId != null
  val editDialogSaving: Boolean get() = editDialogAttemptId != null
  val hasSyncError: Boolean get() = serverFailure != null || syncStatus.hasRefusedChanges
  val showsLastLoadedData: Boolean get() = serverFailure != null && initialDataLoaded
  val isLoading: Boolean get() = remoteLoadsInFlight > 0
  val hasRequestInFlight: Boolean get() = isLoading || isSyncing
  val firstLoadFailure: ServerFailure? get() = serverFailure?.takeIf { !initialDataLoaded }
}
