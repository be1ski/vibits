package space.be1ski.vibits.feature.memos.presentation.action

import space.be1ski.vibits.core.elm.Action
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.PostFilter
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.memos.presentation.state.WriteFailure
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus

sealed interface MemosAction : Action {
  sealed interface Credentials : MemosAction {
    data class UpdateBaseUrl(
      val value: String,
    ) : Credentials

    data class UpdateToken(
      val value: String,
    ) : Credentials
  }

  sealed interface Loading : MemosAction {
    data object LoadMemos : Loading

    /** Refresh memos from cache, also when memos are already shown (used after local changes). */
    data object RefreshMemos : Loading

    data object Retry : Loading

    data class ResetForModeChange(
      val newMode: AppMode,
    ) : Loading

    data class ChangePostFilter(
      val filter: PostFilter,
    ) : Loading

    data class CachedMemosLoaded(
      val memos: List<Memo>,
    ) : Loading

    data object CachedMemosFailed : Loading

    data class MemosLoaded(
      val memos: List<Memo>,
    ) : Loading

    data class RemoteMemosLoaded(
      val memos: List<Memo>,
      val conflicts: List<SyncConflict>,
    ) : Loading

    data class RemoteMemosFailed(
      val failure: ServerFailure,
      val memos: List<Memo>?,
      val conflicts: List<SyncConflict>?,
    ) : Loading
  }

  sealed interface Crud : MemosAction {
    data class DeleteMemo(
      val memo: Memo,
    ) : Crud

    data class MemoCreated(
      val memo: Memo,
      val attemptId: Int,
    ) : Crud

    /** [shownName] is the one the screen has: a sync can have given the memo another name meanwhile. */
    data class MemoUpdated(
      val memo: Memo,
      val shownName: String,
      val attemptId: Int,
    ) : Crud

    /** [name] and [shownName] differ as in [MemoUpdated]. */
    data class MemoDeleted(
      val name: String,
      val shownName: String,
    ) : Crud

    /** Without [attemptId] it was a deletion: no dialog waits for its end. */
    data class OperationFailed(
      val failure: WriteFailure,
      val attemptId: Int?,
    ) : Crud
  }

  sealed interface CreateDialog : MemosAction {
    data object ShowCreateDialog : CreateDialog

    data class UpdateCreateContent(
      val content: String,
    ) : CreateDialog

    /** Closed without a decision (tap outside, Back): the text stays as a draft. */
    data object CloseCreateDialog : CreateDialog

    /** Cancel: the text is discarded. */
    data object DismissCreateDialog : CreateDialog

    data object ConfirmCreateDialog : CreateDialog
  }

  sealed interface EditDialog : MemosAction {
    data class ShowEditDialog(
      val memo: Memo,
    ) : EditDialog

    data class UpdateEditContent(
      val content: String,
    ) : EditDialog

    /** Closed without a decision (tap outside, Back): a changed text stays as a draft of its memo. */
    data object CloseEditDialog : EditDialog

    /** Cancel: the text is discarded. */
    data object DismissEditDialog : EditDialog

    data object ConfirmEditDialog : EditDialog
  }

  sealed interface Sync : MemosAction {
    data object StartSync : Sync

    /** The app came back to the front: another device can have changed the list meanwhile. */
    data object AppResumed : Sync

    data object SyncStarted : Sync

    data class SyncCompleted(
      val memos: List<Memo>,
      val conflicts: List<SyncConflict>,
    ) : Sync

    /** Without [failure] nobody asked for this sync, so nobody is told that it failed. */
    data class SyncFailed(
      val failure: ServerFailure?,
      val memos: List<Memo>?,
      val conflicts: List<SyncConflict>?,
    ) : Sync

    data class SyncStatusUpdated(
      val status: SyncStatus,
    ) : Sync

    /** The answer of the user to the conflicts the dialog showed. */
    data class ResolveConflicts(
      val conflicts: List<SyncConflict>,
      val choice: ConflictChoice,
    ) : Sync

    /** The result of the answer comes next. A sync or a load that was ahead of it can have named its [conflicts] once more. */
    data class ConflictsAnswered(
      val conflicts: List<SyncConflict>,
    ) : Sync

    data object DismissConflictDialog : Sync

    data object ShowRefusedChanges : Sync

    /** The answer of the user to the refused changes the dialog shows. */
    data class AnswerRefused(
      val choice: RefusalChoice,
    ) : Sync

    data object DismissRefusedDialog : Sync

    data object SyncStatusClicked : Sync

    data object DismissSyncLogDialog : Sync
  }
}
