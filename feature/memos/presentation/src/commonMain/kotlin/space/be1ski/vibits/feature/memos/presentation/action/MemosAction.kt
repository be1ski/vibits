package space.be1ski.vibits.feature.memos.presentation.action

import space.be1ski.vibits.core.elm.Action
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.PostFilter
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.memos.presentation.state.WriteFailure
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

    data object EditCredentials : Credentials

    data class CredentialsLoaded(
      val baseUrl: String,
      val token: String,
    ) : Credentials
  }

  sealed interface Loading : MemosAction {
    data object LoadMemos : Loading

    data object LoadCachedMemos : Loading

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
    ) : Loading
  }

  sealed interface Crud : MemosAction {
    data class CreateMemo(
      val content: String,
    ) : Crud

    data class UpdateMemo(
      val name: String,
      val content: String,
    ) : Crud

    data class DeleteMemo(
      val name: String,
    ) : Crud

    data class MemoCreated(
      val memo: Memo,
      val attemptId: Int?,
    ) : Crud

    data class MemoUpdated(
      val memo: Memo,
      val attemptId: Int?,
    ) : Crud

    data class MemoDeleted(
      val name: String,
    ) : Crud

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

    data object SyncStarted : Sync

    data class SyncCompleted(
      val memos: List<Memo>,
    ) : Sync

    data class SyncConflictDetected(
      val conflicts: List<SyncConflict>,
      val memos: List<Memo>,
    ) : Sync

    data class SyncFailed(
      val failure: ServerFailure,
      val memos: List<Memo>?,
    ) : Sync

    data class SyncStatusUpdated(
      val status: SyncStatus,
    ) : Sync

    /** User chose to keep local changes. */
    data object ResolveKeepLocal : Sync

    /** User chose to keep server data for the conflicts the dialog showed. */
    data class ResolveKeepServer(
      val operationIds: Set<String>,
    ) : Sync

    data object DismissConflictDialog : Sync

    data object ShowSyncLogDialog : Sync

    data object DismissSyncLogDialog : Sync
  }
}
