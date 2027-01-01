package space.be1ski.vibits.feature.feed.presentation.reducer

import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.feature.feed.presentation.LIST_CHANGED
import space.be1ski.vibits.feature.feed.presentation.THOUGHT_CHANGED
import space.be1ski.vibits.feature.feed.presentation.THOUGHT_DELETED
import space.be1ski.vibits.feature.feed.presentation.TOO_LONG
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffect
import space.be1ski.vibits.feature.feed.presentation.entry
import space.be1ski.vibits.feature.feed.presentation.heldDeletion
import space.be1ski.vibits.feature.feed.presentation.heldEdit
import space.be1ski.vibits.feature.feed.presentation.heldListDeletion
import space.be1ski.vibits.feature.feed.presentation.heldMarks
import space.be1ski.vibits.feature.feed.presentation.state.EditDraft
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.state.WriteFailure
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.Test

class FeedHeldReducerTest {
  private val milk = thought("Buy milk", "2027-01-05T08:00:00Z", id = "milk")
  private val mine = Thought("milk", "Oat milk", moment("2027-01-05T08:00:00Z"), hiddenContent = false)
  private val tooLong = heldEdit.entry(TOO_LONG)
  private val conflict = heldEdit.entry(THOUGHT_CHANGED)
  private val listConflict = heldListDeletion.entry(LIST_CHANGED)
  private val otherListConflict = heldListDeletion.copy(id = "other list deletion").entry(LIST_CHANGED)
  private val waiting = heldMarks.entry(error = null)

  private fun viewOf(
    vararg unsent: Unsent,
    state: SyncState = SyncState.Idle,
  ): JournalView =
    unreadView.copy(
      journal = journal(thoughts = listOf(milk)),
      owner = "account",
      unsent = unsent.toList(),
      state = state,
      loaded = true,
    )

  private fun stateOf(vararg unsent: Unsent): FeedState = FeedState(view = viewOf(*unsent), showHeldDialog = true)

  // region The dialog

  @Test
  fun `when something is held then the dialog opens and closes`() {
    val closed = stateOf(conflict).copy(showHeldDialog = false)
    feedReducer.test(closed) {
      send(FeedAction.Held.Open)
      assertState(closed.copy(showHeldDialog = true))
      send(FeedAction.Held.Close)
      assertState(closed)
      assertNoEffects()
    }
  }

  @Test
  fun `when nothing is held then the dialog does not open`() =
    feedReducer.test(FeedState(view = viewOf(waiting))) {
      send(FeedAction.Held.Open)

      assertState { !showHeldDialog }
    }

  @Test
  fun `when one of two held changes leaves the queue then the dialog stays open with the other`() =
    feedReducer.test(stateOf(conflict, listConflict)) {
      send(FeedAction.Loading.ViewChanged(viewOf(listConflict)))

      assertState { showHeldDialog && held == listOf(listConflict) }
    }

  // endregion

  // region Keep mine, send again, discard

  @Test
  fun `when mine is kept then the edit or the deletion is written over what is there now`() {
    val failed = stateOf(conflict, heldDeletion.entry(THOUGHT_CHANGED)).copy(writeFailure = WriteFailure.SAVE)
    feedReducer.test(failed) {
      send(FeedAction.Held.KeepMine("edit"))
      assertState(failed.copy(writeFailure = null))
      assertCommands(FeedEffect.KeepMine("edit", "account"))
      send(FeedAction.Held.KeepMine("deletion"))
      assertCommands(FeedEffect.KeepMine("deletion", "account"))
    }
  }

  @Test
  fun `when a refused change is sent again then it goes out unchanged`() =
    feedReducer.test(stateOf(tooLong)) {
      send(FeedAction.Held.SendAgain("edit"))

      assertCommands(FeedEffect.SendAgain("edit"))
    }

  @Test
  fun `when a held change is discarded then only that one goes`() =
    feedReducer.test(stateOf(conflict, tooLong.copy(command = heldEdit.copy(id = "other")))) {
      send(FeedAction.Held.Discard("edit"))

      assertCommands(FeedEffect.Discard(listOf("edit")))
    }

  @Test
  fun `when an entry does not have an answer then the answer does nothing`() {
    val deleted = stateOf(heldEdit.entry(THOUGHT_DELETED))
    listOf(
      deleted to FeedAction.Held.KeepMine("edit"),
      deleted to FeedAction.Held.Edit("edit"),
      deleted to FeedAction.Held.SendAgain("edit"),
      stateOf(tooLong) to FeedAction.Held.KeepMine("edit"),
      stateOf(waiting) to FeedAction.Held.SendAgain("marks"),
      stateOf(waiting) to FeedAction.Held.Discard("marks"),
      stateOf(tooLong) to FeedAction.Held.Discard("gone"),
      FeedState(view = viewOf(listConflict, state = SyncState.Running)) to FeedAction.Held.Discard("list deletion"),
    ).forEach { (state, action) ->
      feedReducer.test(state) {
        send(action)

        assertState(state)
        assertNoEffects()
      }
    }
  }

  @Test
  fun `when a list conflict is discarded in an idle state then it goes`() =
    feedReducer.test(stateOf(listConflict)) {
      send(FeedAction.Held.Discard("list deletion"))

      assertCommands(FeedEffect.Discard(listOf("list deletion")))
    }

  // endregion

  // region Discard all

  @Test
  fun `when all are discarded in an idle state then both list conflicts go and what waits stays`() =
    feedReducer.test(stateOf(listConflict, waiting, otherListConflict)) {
      send(FeedAction.Held.DiscardAll)

      assertCommands(FeedEffect.Discard(listOf("list deletion", "other list deletion")))
    }

  @Test
  fun `when a list conflict is among them and a pass runs then discarding all does nothing`() =
    feedReducer.test(FeedState(view = viewOf(tooLong, listConflict, state = SyncState.Running), showHeldDialog = true)) {
      send(FeedAction.Held.DiscardAll)

      assertNoEffects()
    }

  @Test
  fun `when no list conflict is among them then all are discarded while a pass runs`() =
    feedReducer.test(FeedState(view = viewOf(conflict, state = SyncState.Running), showHeldDialog = true)) {
      send(FeedAction.Held.DiscardAll)

      assertCommands(FeedEffect.Discard(listOf("edit")))
    }

  @Test
  fun `when the dialog has closed then a late discarding of all leaves what was held since`() =
    feedReducer.test(stateOf(conflict)) {
      send(FeedAction.Loading.ViewChanged(viewOf()))
      send(FeedAction.Loading.ViewChanged(viewOf(tooLong)))
      send(FeedAction.Held.DiscardAll)

      assertNoEffects()
    }

  // endregion

  // region Edit

  @Test
  fun `when a held text is edited then the editor opens with mine and saving replaces the entry`() =
    feedReducer.test(stateOf(tooLong)) {
      send(FeedAction.Held.Edit("edit"))
      assertState(stateOf(tooLong).copy(editDialog = EditDraft(mine, "Oat milk", heldCommand = "edit"), editDialogOpeningId = 1))

      send(FeedAction.EditDialog.UpdateEditContent(" Milk "))
      send(FeedAction.EditDialog.ConfirmEditDialog)
      assertCommands(FeedEffect.UpdateHeldThought("edit", "Milk", "account", attemptId = 1))
      send(FeedAction.Crud.ThoughtSaved(1))
      assertState { !showEditDialog && showHeldDialog }
    }

  @Test
  fun `when the editor of a held text closes then the entry stays and keeps the draft`() =
    feedReducer.test(stateOf(tooLong)) {
      send(FeedAction.Held.Edit("edit"))
      send(FeedAction.EditDialog.UpdateEditContent("Milk"))
      send(FeedAction.EditDialog.CloseEditDialog)
      assertNoEffects()
      assertState { held == listOf(tooLong) && editDrafts == mapOf("edit" to EditDraft(mine, "Milk", heldCommand = "edit")) }

      send(FeedAction.Held.Edit("edit"))
      assertState { editDialogContent == "Milk" }
    }

  @Test
  fun `when a held text is saved unchanged then the editor closes and the entry stays`() =
    feedReducer.test(stateOf(tooLong)) {
      send(FeedAction.Held.Edit("edit"))
      send(FeedAction.EditDialog.ConfirmEditDialog)

      assertState { !showEditDialog && held == listOf(tooLong) }
      assertNoEffects()
    }

  @Test
  fun `when a held text has a draft then the thought in the feed opens with its own text`() {
    val drafts = mapOf("edit" to EditDraft(mine, "Milk", heldCommand = "edit"))
    feedReducer.test(stateOf(tooLong).copy(editDrafts = drafts)) {
      send(FeedAction.EditDialog.ShowEditDialog(milk, "account"))

      assertState { editDialogContent == "Buy milk" && editDrafts == drafts }
    }
  }

  @Test
  fun `when a held change leaves the queue then its draft goes and the others stay`() {
    val own = EditDraft(milk, "Goat milk", heldCommand = null)
    val drafts = mapOf("milk" to own, "edit" to EditDraft(mine, "Milk", heldCommand = "edit"))
    feedReducer.test(stateOf(tooLong).copy(editDrafts = drafts)) {
      send(FeedAction.Loading.ViewChanged(viewOf(tooLong, state = SyncState.Running)))
      assertState { editDrafts == drafts }

      send(FeedAction.Loading.ViewChanged(viewOf()))
      assertState { editDrafts == mapOf("milk" to own) }
    }
  }

  @Test
  fun `when the queue is not loaded yet then the draft of a held text stays`() {
    val drafts = mapOf("edit" to EditDraft(mine, "Milk", heldCommand = "edit"))
    feedReducer.test(stateOf(tooLong).copy(editDrafts = drafts)) {
      send(FeedAction.Loading.ViewChanged(viewOf().copy(loaded = false)))

      assertState { editDrafts == drafts }
    }
  }

  @Test
  fun `when a held change leaves the queue while its text is edited then the editor stays with the text`() =
    feedReducer.test(stateOf(tooLong)) {
      send(FeedAction.Held.Edit("edit"))
      send(FeedAction.EditDialog.UpdateEditContent("Milk"))
      send(FeedAction.Loading.ViewChanged(viewOf()))

      assertState { editDialogContent == "Milk" && !showHeldDialog }
    }

  // endregion
}
