package space.be1ski.vibits.feature.feed.presentation.state

import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.owns
import space.be1ski.vibits.feature.journal.domain.unreadView

/**
 * What the screens show under [mode]. While the mode changes, this state can for a moment still have the view of the journal
 * that was left; nothing of it is shown then.
 */
fun FeedState.shownIn(mode: AppMode): FeedState =
  if (mode.owns(owner)) this else withOwner(null).copy(view = unreadView, showSyncLogDialog = false)

internal fun FeedState.withView(view: JournalView): FeedState {
  val revision = if (view.journal == journal) journalRevision else journalRevision + 1
  val hasPassEnded = view.passEndedAt != null && view.passEndedAt != this.view.passEndedAt
  val current = if (view.owner == owner) this else withOwner(view.owner)
  val unsentIds = view.unsent.map { it.command.id }
  return current.copy(
    view = view,
    journalRevision = revision,
    lastReadRevision = if (hasPassEnded) revision else lastReadRevision,
    editDrafts = current.editDrafts.filterValues { it.heldCommand == null || it.heldCommand in unsentIds || !view.loaded },
    showHeldDialog = current.showHeldDialog && view.unsent.any { it.error != null },
  )
}

/** Opens [edit], or the draft that was left of it. Changes nothing while another edit is open. */
internal fun FeedState.withEditDialog(edit: EditDraft): FeedState =
  if (showEditDialog) {
    this
  } else {
    copy(
      editDialog = editDrafts[edit.key] ?: edit,
      editDialogOpeningId = editDialogOpeningId + 1,
      editDrafts = editDrafts - edit.key,
    )
  }

internal fun FeedState.withEditDialogClosed(): FeedState = copy(editDialog = null, editDialogAttemptId = null, editDialogFailed = false)

/** All edits with their owner, null when there are none or nobody owns them. */
internal fun FeedState.ownedEdits(): OwnedEdits? {
  val editsOwner = owner
  return when {
    editsOwner == null -> waitingEdits
    editDialog == null && editDrafts.isEmpty() -> null
    else -> OwnedEdits(editsOwner, editDialog, editDrafts)
  }
}

/** Closes what was opened on the data of the owner before. Edits wait while nobody is named, and are dropped under another owner. */
private fun FeedState.withOwner(owner: String?): FeedState {
  val edits = ownedEdits()
  val own = edits?.takeIf { it.owner == owner }
  return copy(
    writeFailure = null,
    editDialog = own?.open,
    editDialogAttemptId = null,
    editDialogFailed = false,
    editDrafts = own?.closed.orEmpty(),
    waitingEdits = edits.takeIf { owner == null },
    showHeldDialog = false,
    // The log tells of the server, whose account it is does not matter
    showSyncLogDialog = showSyncLogDialog && AppMode.ONLINE.owns(owner),
  )
}
