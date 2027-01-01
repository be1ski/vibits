package space.be1ski.vibits.feature.feed.presentation.reducer

import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.core.elm.test.ReducerTestScope
import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffect
import space.be1ski.vibits.feature.feed.presentation.state.EditDraft
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.state.WriteFailure
import space.be1ski.vibits.feature.feed.presentation.state.restoreDrafts
import space.be1ski.vibits.feature.feed.presentation.state.saveDrafts
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.Test
import kotlin.test.assertNotNull

private typealias FeedTestScope = ReducerTestScope<FeedAction, FeedState, FeedEffect, Nothing>

class FeedDraftReducerTest {
  private val milk = thought(text = "Buy milk", writtenAt = "2027-01-05T08:00:00Z", id = "1")
  private val mom = thought(text = "Call mom", writtenAt = "2027-01-05T09:00:00Z", id = "2")
  private val bothThoughts =
    FeedState(
      view =
        unreadView.copy(
          journal = journal(thoughts = listOf(milk, mom)),
          owner = "account",
          loaded = true,
        ),
    )

  // region New thought

  @Test
  fun `when the create dialog closes without a decision then reopening shows the text without the old failure`() =
    feedReducer.test(bothThoughts.copy(showCreateDialog = true, createDialogContent = "Buy milk", createDialogFailed = true)) {
      send(FeedAction.CreateDialog.CloseCreateDialog)
      assertState(bothThoughts.copy(createDialogContent = "Buy milk"))
      assertNoEffects()

      send(FeedAction.CreateDialog.ShowCreateDialog)
      assertState(bothThoughts.copy(showCreateDialog = true, createDialogOpeningId = 1, createDialogContent = "Buy milk"))
      assertNoEffects()
    }

  @Test
  fun `when the create dialog is cancelled then reopening shows an empty text`() =
    feedReducer.test(bothThoughts.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.DismissCreateDialog)
      send(FeedAction.CreateDialog.ShowCreateDialog)

      assertState(bothThoughts.copy(showCreateDialog = true, createDialogOpeningId = 1))
    }

  @Test
  fun `when a reopened draft is created then the next new thought is empty`() =
    feedReducer.test(bothThoughts.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.CloseCreateDialog)
      send(FeedAction.CreateDialog.ShowCreateDialog)
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      assertCommands(FeedEffect.CreateThought("Buy milk", "account", 1))
      send(FeedAction.Crud.ThoughtSaved(1))
      send(FeedAction.CreateDialog.ShowCreateDialog)

      assertState { showCreateDialog && createDialogContent == "" }
    }

  @Test
  fun `when the create dialog is open then opening it again changes nothing`() {
    val open = bothThoughts.copy(showCreateDialog = true, createDialogContent = "Buy milk", createDialogFailed = true)
    feedReducer.test(open) {
      send(FeedAction.CreateDialog.ShowCreateDialog)

      assertState(open)
      assertNoEffects()
    }
  }

  @Test
  fun `when the create dialog is saving then closing without a decision does nothing and Cancel closes it`() {
    val saving = bothThoughts.copy(showCreateDialog = true, createDialogContent = "Buy milk", createDialogAttemptId = 1)
    feedReducer.test(saving) {
      send(FeedAction.CreateDialog.CloseCreateDialog)
      assertState(saving)
      assertNoEffects()

      send(FeedAction.CreateDialog.DismissCreateDialog)
      assertState(bothThoughts)
    }
  }

  @Test
  fun `when text arrives after Cancel then the discarded new thought does not come back`() =
    feedReducer.test(bothThoughts.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.DismissCreateDialog)
      send(FeedAction.CreateDialog.UpdateCreateContent("Buy milk"))

      assertState(bothThoughts)
    }

  @Test
  fun `when Create arrives after the dialog closed then the draft is not saved`() =
    feedReducer.test(bothThoughts.copy(createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)

      assertState(bothThoughts.copy(createDialogContent = "Buy milk"))
      assertNoEffects()
    }

  // endregion

  // region Edit

  @Test
  fun `when the edit dialog closes without a decision then reopening the thought shows the text without the old failure`() {
    val failed = bothThoughts.copy(editDialog = EditDraft(milk, "Oat milk", heldCommand = null), editDialogFailed = true)
    feedReducer.test(failed) {
      send(FeedAction.EditDialog.CloseEditDialog)
      assertState(bothThoughts.copy(editDrafts = mapOf("1" to EditDraft(milk, "Oat milk", heldCommand = null))))
      assertNoEffects()

      send(FeedAction.EditDialog.ShowEditDialog(milk, "account"))
      assertState { showEditDialog && editDialogContent == "Oat milk" && editDialogThought == milk && !editDialogFailed }
      assertNoEffects()
    }
  }

  @Test
  fun `when another thought is edited then the first thought keeps its draft`() =
    feedReducer.test(bothThoughts) {
      leaveDraft(milk, "Oat milk")
      send(FeedAction.EditDialog.ShowEditDialog(mom, "account"))
      assertState { editDialogThought == mom && editDialogContent == "Call mom" }
      send(FeedAction.EditDialog.UpdateEditContent("Call dad"))
      send(FeedAction.EditDialog.CloseEditDialog)

      send(FeedAction.EditDialog.ShowEditDialog(milk, "account"))
      assertState { editDialogThought == milk && editDialogContent == "Oat milk" }
      send(FeedAction.EditDialog.CloseEditDialog)

      send(FeedAction.EditDialog.ShowEditDialog(mom, "account"))
      assertState { editDialogThought == mom && editDialogContent == "Call dad" }
    }

  @Test
  fun `when the thought changed since the draft then reopening restores the thought the edit started from`() =
    feedReducer.test(bothThoughts) {
      leaveDraft(milk, "Oat milk")
      send(FeedAction.EditDialog.ShowEditDialog(milk.copy(text = "Buy bread"), "account"))

      assertState { editDialogThought == milk && editDialogContent == "Oat milk" }
    }

  @Test
  fun `when the thought changed since the draft then saving the reopened draft sends the text the edit started from`() =
    feedReducer.test(bothThoughts) {
      leaveDraft(milk, "Oat milk")
      send(FeedAction.EditDialog.ShowEditDialog(milk.copy(text = "Buy bread"), "account"))
      send(FeedAction.EditDialog.ConfirmEditDialog)

      assertCommands(FeedEffect.UpdateThought(milk, "Oat milk", "account", 1))
    }

  @Test
  fun `when the thought changed while the app was dead then saving the restored edit sends the text the edit started from`() {
    val newer = milk.copy(text = "Buy bread")
    val openEdit = bothThoughts.copy(editDialog = EditDraft(milk, "Oat milk", heldCommand = null))
    val closedEdit = bothThoughts.copy(editDrafts = mapOf("1" to EditDraft(milk, "Oat milk", heldCommand = null)))
    val changed = bothThoughts.view.copy(journal = journal(thoughts = listOf(newer, mom)))
    listOf(openEdit, closedEdit).forEach { killed ->
      feedReducer.test(FeedState().restoreDrafts(assertNotNull(killed.saveDrafts()))) {
        send(FeedAction.Loading.ViewChanged(changed))
        send(FeedAction.EditDialog.ShowEditDialog(newer, "account"))
        send(FeedAction.EditDialog.ConfirmEditDialog)

        assertCommands(FeedEffect.UpdateThought(milk, "Oat milk", "account", 1))
      }
    }
  }

  @Test
  fun `when a reopened draft is changed back to the thought and saved then nothing is written and no draft is left`() =
    feedReducer.test(bothThoughts) {
      leaveDraft(milk, "Oat milk")
      send(FeedAction.EditDialog.ShowEditDialog(milk, "account"))
      send(FeedAction.EditDialog.UpdateEditContent("Buy milk"))
      send(FeedAction.EditDialog.ConfirmEditDialog)

      assertState(bothThoughts.copy(editDialogOpeningId = 2))
      assertNoEffects()
    }

  @Test
  fun `when the edit dialog closes with an unchanged text then no draft is left`() =
    feedReducer.test(bothThoughts) {
      leaveDraft(milk, "Buy milk")

      assertState(bothThoughts.copy(editDialogOpeningId = 1))
    }

  @Test
  fun `when a reopened draft is changed back to the thought then no draft is left`() =
    feedReducer.test(bothThoughts) {
      leaveDraft(milk, "Oat milk")
      leaveDraft(milk, "Buy milk")

      assertState(bothThoughts.copy(editDialogOpeningId = 2))
    }

  @Test
  fun `when a reopened draft is cancelled then the thought opens with its own text`() =
    feedReducer.test(bothThoughts) {
      leaveDraft(milk, "Oat milk")
      send(FeedAction.EditDialog.ShowEditDialog(milk, "account"))
      send(FeedAction.EditDialog.DismissEditDialog)
      assertState(bothThoughts.copy(editDialogOpeningId = 2))

      send(FeedAction.EditDialog.ShowEditDialog(milk, "account"))
      assertState { editDialogContent == "Buy milk" }
    }

  @Test
  fun `when a reopened draft is saved then the thought opens with the saved text`() =
    feedReducer.test(bothThoughts) {
      leaveDraft(milk, "Oat milk")
      send(FeedAction.EditDialog.ShowEditDialog(milk, "account"))
      send(FeedAction.EditDialog.ConfirmEditDialog)
      assertCommands(FeedEffect.UpdateThought(milk, "Oat milk", "account", 1))
      val saved = milk.copy(text = "Oat milk")
      send(FeedAction.Crud.ThoughtSaved(1))
      assertState { !showEditDialog && editDrafts.isEmpty() }

      send(FeedAction.EditDialog.ShowEditDialog(saved, "account"))
      assertState { editDialogThought == saved && editDialogContent == "Oat milk" }
    }

  @Test
  fun `when the save of an edit fails then the dialog keeps the text and closing it leaves a draft`() =
    feedReducer.test(bothThoughts) {
      send(FeedAction.EditDialog.ShowEditDialog(milk, "account"))
      send(FeedAction.EditDialog.UpdateEditContent("Oat milk"))
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 1, "account"))
      assertState { showEditDialog && editDialogContent == "Oat milk" && editDialogFailed }

      send(FeedAction.EditDialog.CloseEditDialog)
      assertState { editDrafts == mapOf("1" to EditDraft(milk, "Oat milk", heldCommand = null)) }
    }

  @Test
  fun `when a thought is deleted then only its draft is dropped`() =
    feedReducer.test(bothThoughts) {
      leaveDraft(milk, "Oat milk")
      leaveDraft(mom, "Call dad")
      send(FeedAction.Crud.DeleteThought(milk, "account"))
      send(FeedAction.Crud.ThoughtDeleted("1", "account"))

      assertState { editDrafts == mapOf("2" to EditDraft(mom, "Call dad", heldCommand = null)) }
    }

  @Test
  fun `when a delete fails then the draft stays`() =
    feedReducer.test(bothThoughts) {
      leaveDraft(milk, "Oat milk")
      send(FeedAction.Crud.DeleteThought(milk, "account"))
      send(FeedAction.Crud.OperationFailed(WriteFailure.DELETE, null, "account"))

      assertState { editDrafts == mapOf("1" to EditDraft(milk, "Oat milk", heldCommand = null)) }
    }

  @Test
  fun `when the thought in the open editor is deleted then the editor closes and leaves no draft`() =
    feedReducer.test(bothThoughts) {
      send(FeedAction.EditDialog.ShowEditDialog(milk, "account"))
      send(FeedAction.EditDialog.UpdateEditContent("Oat milk"))
      send(FeedAction.Crud.ThoughtDeleted("1", "account"))
      assertState { !showEditDialog && editDialogThought == null && editDialogContent == "" }

      send(FeedAction.EditDialog.CloseEditDialog)
      assertState { editDrafts.isEmpty() }
    }

  @Test
  fun `when a thought is deleted while another one is edited then the editor stays open with its text`() =
    feedReducer.test(bothThoughts) {
      send(FeedAction.EditDialog.ShowEditDialog(mom, "account"))
      send(FeedAction.EditDialog.UpdateEditContent("Call dad"))
      send(FeedAction.Crud.ThoughtDeleted("1", "account"))

      assertState { showEditDialog && editDialogThought == mom && editDialogContent == "Call dad" }
    }

  @Test
  fun `when the delete of the thought in the open editor fails then the editor stays open with its text`() =
    feedReducer.test(bothThoughts) {
      send(FeedAction.EditDialog.ShowEditDialog(milk, "account"))
      send(FeedAction.EditDialog.UpdateEditContent("Oat milk"))
      send(FeedAction.Crud.OperationFailed(WriteFailure.DELETE, null, "account"))

      assertState { showEditDialog && editDialogThought == milk && editDialogContent == "Oat milk" }
    }

  @Test
  fun `when the edit dialog is open then opening a thought again changes nothing`() {
    val open = bothThoughts.copy(editDialog = EditDraft(milk, "Oat milk", heldCommand = null))
    feedReducer.test(open) {
      send(FeedAction.EditDialog.ShowEditDialog(milk, "account"))
      send(FeedAction.EditDialog.ShowEditDialog(mom, "account"))

      assertState(open)
      assertNoEffects()
    }
  }

  @Test
  fun `when the edit dialog is saving then closing without a decision does nothing and Cancel closes it`() {
    val saving = bothThoughts.copy(editDialog = EditDraft(milk, "Oat milk", heldCommand = null), editDialogAttemptId = 1)
    feedReducer.test(saving) {
      send(FeedAction.EditDialog.CloseEditDialog)
      assertState(saving)
      assertNoEffects()

      send(FeedAction.EditDialog.DismissEditDialog)
      assertState(bothThoughts)
    }
  }

  @Test
  fun `when text arrives after Cancel then the discarded edit does not come back`() =
    feedReducer.test(bothThoughts) {
      send(FeedAction.EditDialog.ShowEditDialog(milk, "account"))
      send(FeedAction.EditDialog.DismissEditDialog)
      send(FeedAction.EditDialog.UpdateEditContent("Oat milk"))
      send(FeedAction.EditDialog.CloseEditDialog)

      assertState(bothThoughts.copy(editDialogOpeningId = 1))
    }

  // endregion

  private fun FeedTestScope.leaveDraft(
    thought: Thought,
    text: String,
  ) {
    send(FeedAction.EditDialog.ShowEditDialog(thought, "account"))
    send(FeedAction.EditDialog.UpdateEditContent(text))
    send(FeedAction.EditDialog.CloseEditDialog)
  }
}
