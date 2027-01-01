package space.be1ski.vibits.feature.feed.presentation.action

import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.core.elm.Action
import space.be1ski.vibits.feature.feed.presentation.PostFilter
import space.be1ski.vibits.feature.feed.presentation.state.WriteFailure
import space.be1ski.vibits.feature.journal.domain.JournalView

sealed interface FeedAction : Action {
  sealed interface Loading : FeedAction {
    /** From the button on a failure and from the pull of the feed. */
    data object Retry : Loading

    data class ChangePostFilter(
      val filter: PostFilter,
    ) : Loading

    data class ViewChanged(
      val view: JournalView,
    ) : Loading
  }

  sealed interface Crud : FeedAction {
    /** [thought] as the question showed it, [owner] that of the view it was shown with: a tap can come after the next view. */
    data class DeleteThought(
      val thought: Thought,
      val owner: String?,
    ) : Crud

    data class ThoughtSaved(
      val attemptId: Int,
    ) : Crud

    data class ThoughtDeleted(
      val thoughtId: String,
      val owner: String?,
    ) : Crud

    /** Without [attemptId] no dialog waits for the end of the write. [owner] is that of the view the change was made on. */
    data class OperationFailed(
      val failure: WriteFailure,
      val attemptId: Int?,
      val owner: String?,
    ) : Crud
  }

  sealed interface CreateDialog : FeedAction {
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

  sealed interface EditDialog : FeedAction {
    /** [owner] as in [Crud.DeleteThought]. */
    data class ShowEditDialog(
      val thought: Thought,
      val owner: String?,
    ) : EditDialog

    data class UpdateEditContent(
      val content: String,
    ) : EditDialog

    /** Closed without a decision (tap outside, Back): a changed text stays as a draft. */
    data object CloseEditDialog : EditDialog

    /** Cancel: the text is discarded. */
    data object DismissEditDialog : EditDialog

    data object ConfirmEditDialog : EditDialog
  }

  /** The dialog of the held changes. An answer that its entry does not have changes nothing. */
  sealed interface Held : FeedAction {
    data object Open : Held

    data object Close : Held

    data class KeepMine(
      val id: String,
    ) : Held

    data class SendAgain(
      val id: String,
    ) : Held

    data class Edit(
      val id: String,
    ) : Held

    data class Discard(
      val id: String,
    ) : Held

    data object DiscardAll : Held
  }

  sealed interface Sync : FeedAction {
    /** The app came back to the front: another device can have changed something meanwhile. */
    data object AppResumed : Sync

    data object StatusClicked : Sync

    data object DismissSyncLogDialog : Sync
  }
}
