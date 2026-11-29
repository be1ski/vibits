package space.be1ski.vibits.feature.memos.presentation.state

import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.PostFilter
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus

data class MemosState(
  val memos: List<Memo> = emptyList(),
  val memosRevision: Int = 0,
  val isLoading: Boolean = false,
  val remoteLoadsInFlight: Int = 0,
  val lastRemoteRevision: Int = 0,
  val errorMessage: String? = null,
  val credentialsMode: Boolean = false,
  val baseUrl: String = "",
  val token: String = "",
  val isOfflineMode: Boolean = false,
  val activePostFilter: PostFilter = PostFilter.ALL,
  val initialDataLoaded: Boolean = false,
  // Create dialog
  val showCreateDialog: Boolean = false,
  val createDialogContent: String = "",
  val createDialogSaving: Boolean = false,
  val createDialogError: String? = null,
  // Edit dialog
  val showEditDialog: Boolean = false,
  val editDialogContent: String = "",
  val editDialogMemo: Memo? = null,
  val editDialogSaving: Boolean = false,
  val editDialogError: String? = null,
  // Sync state
  val syncStatus: SyncStatus = SyncStatus(),
  val isSyncing: Boolean = false,
  val syncConflicts: List<SyncConflict> = emptyList(),
  val showConflictDialog: Boolean = false,
  val showSyncLogDialog: Boolean = false,
) {
  val hasCredentials: Boolean get() = baseUrl.isNotBlank() && token.isNotBlank()
  val needsCredentials: Boolean get() = !isOfflineMode && !hasCredentials
  val hasPendingSync: Boolean get() = syncStatus.hasPendingOperations
  val hasSyncConflicts: Boolean get() = syncConflicts.isNotEmpty()
}
