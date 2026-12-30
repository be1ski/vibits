package space.be1ski.vibits.feature.memos.presentation.effect

import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict

sealed interface MemosEffect {
  sealed interface Credentials : MemosEffect

  sealed interface Load : MemosEffect

  sealed interface Write : MemosEffect

  sealed interface Sync : MemosEffect

  data object LoadCredentials : Credentials

  data object LoadCachedMemos : Load

  data object LoadLocalMemos : Load

  /** Refresh memos from cache, also when memos are already shown. */
  data object RefreshMemos : Load

  data class CreateMemo(
    val content: String,
    val attemptId: Int?,
  ) : Write

  data class UpdateMemo(
    val memo: Memo,
    val content: String,
    val attemptId: Int?,
  ) : Write

  data class DeleteMemo(
    val memo: Memo,
  ) : Write

  data object LoadRemoteMemos : Sync

  data object PerformSync : Sync

  /** Sync without the debounce delay, for an explicit Retry. */
  data object PerformSyncNow : Sync

  /** Store the answer to the conflicts the user saw, then sync. */
  data class ResolveConflicts(
    val conflicts: List<SyncConflict>,
    val choice: ConflictChoice,
  ) : Sync

  data object ObserveSyncStatus : Sync
}
