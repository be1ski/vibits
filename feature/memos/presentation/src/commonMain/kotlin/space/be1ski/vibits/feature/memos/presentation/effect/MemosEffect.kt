package space.be1ski.vibits.feature.memos.presentation.effect

import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation

sealed interface MemosEffect {
  sealed interface Load : MemosEffect

  sealed interface Write : MemosEffect

  sealed interface Sync : MemosEffect

  data object LoadCachedMemos : Load

  data object LoadLocalMemos : Load

  /** Refresh memos from cache, also when memos are already shown. */
  data object RefreshMemos : Load

  data class CreateMemo(
    val content: String,
    val attemptId: Int,
  ) : Write

  data class UpdateMemo(
    val memo: Memo,
    val content: String,
    val attemptId: Int,
  ) : Write

  data class DeleteMemo(
    val memo: Memo,
  ) : Write

  data object LoadRemoteMemos : Sync

  data object PerformSync : Sync

  /** Sync without the debounce delay, for an explicit Retry. */
  data object PerformSyncNow : Sync

  /** Sync because the app came back to the front: only if the last one is long enough ago, and its failure stays silent. */
  data object SyncAfterResume : Sync

  /** Store the answer to the conflicts the user saw, then sync. */
  data class ResolveConflicts(
    val conflicts: List<SyncConflict>,
    val choice: ConflictChoice,
  ) : Sync

  /** Store the answer to the refused changes the user saw, then sync. */
  data class AnswerRefused(
    val shown: List<SyncOperation>,
    val choice: RefusalChoice,
  ) : Sync

  data object ObserveSyncStatus : Sync
}
