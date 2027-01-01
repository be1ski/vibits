package space.be1ski.vibits.feature.feed.presentation.reducer

import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffect
import space.be1ski.vibits.feature.feed.presentation.state.EditDraft
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.state.WriteFailure
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FeedDialogReducerTest {
  private val testThought = thought(text = "Test content", writtenAt = "2027-01-05T08:00:00Z", id = "1")

  private val loaded =
    FeedState(
      view =
        unreadView.copy(
          journal = journal(thoughts = listOf(testThought)),
          owner = "account",
          loaded = true,
        ),
    )

  @Test
  fun `when ShowCreateDialog then opens dialog with empty content`() =
    feedReducer.test(loaded) {
      send(FeedAction.CreateDialog.ShowCreateDialog)

      assertState { showCreateDialog && createDialogContent == "" }
      assertNoEffects()
    }

  @Test
  fun `when UpdateCreateContent then updates create dialog content`() =
    feedReducer.test(loaded.copy(showCreateDialog = true)) {
      send(FeedAction.CreateDialog.UpdateCreateContent("New content"))

      assertState { createDialogContent == "New content" }
      assertNoEffects()
    }

  @Test
  fun `when DismissCreateDialog then closes dialog and clears content and failure`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "Some content", createDialogFailed = true)) {
      send(FeedAction.CreateDialog.DismissCreateDialog)

      assertState { !showCreateDialog && createDialogContent == "" && !createDialogFailed }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmCreateDialog with content then keeps dialog open while saving and emits CreateThought`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "  New thought  ")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)

      assertState { showCreateDialog && createDialogContent == "  New thought  " && createDialogSaving }
      assertCommands(FeedEffect.CreateThought("New thought", "account", 1))
    }

  @Test
  fun `when the thought is created then the create dialog closes and clears the text`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.Crud.ThoughtSaved(1))

      assertState { !showCreateDialog && createDialogContent == "" && !createDialogSaving }
    }

  @Test
  fun `when creating a thought fails then the dialog stays open with the typed text and the failure`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 1, "account"))

      assertState { showCreateDialog && createDialogContent == "Buy milk" && !createDialogSaving && createDialogFailed }
      assertNoEffects()
    }

  @Test
  fun `when creating a thought fails then the error stays in the dialog only`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 1, "account"))

      assertEquals(null, state.writeFailure)
    }

  @Test
  fun `when retrying after a failed create then emits CreateThought with a new attempt and clears the failure`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 1, "account"))
      send(FeedAction.CreateDialog.ConfirmCreateDialog)

      assertState { showCreateDialog && createDialogSaving && !createDialogFailed }
      assertCommands(FeedEffect.CreateThought("Buy milk", "account", 2))
    }

  @Test
  fun `when a retried create succeeds then no error is left`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 1, "account"))
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.Crud.ThoughtSaved(2))

      assertState { !showCreateDialog && !createDialogFailed && writeFailure == null }
    }

  @Test
  fun `when ConfirmCreateDialog while saving then does not create a second thought`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.CreateDialog.ConfirmCreateDialog)

      assertEquals(listOf<FeedEffect>(FeedEffect.CreateThought("Buy milk", "account", 1)), allEmittedCommands)
    }

  @Test
  fun `when text arrives after ConfirmCreateDialog then the dialog keeps the confirmed text`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.CreateDialog.UpdateCreateContent("Buy milk and eggs"))

      assertState { createDialogContent == "Buy milk" && createDialogSaving }
      assertNoEffects()
      assertEquals(listOf<FeedEffect>(FeedEffect.CreateThought("Buy milk", "account", 1)), allEmittedCommands)
    }

  @Test
  fun `when text arrives after ConfirmCreateDialog and the thought is created then the dialog closes`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.CreateDialog.UpdateCreateContent("Buy milk and eggs"))

      assertState { createDialogContent == "Buy milk" }

      send(FeedAction.Crud.ThoughtSaved(1))
      assertState { !showCreateDialog && createDialogContent == "" && !createDialogSaving }
    }

  @Test
  fun `when text arrives after ConfirmCreateDialog and the create fails then the confirmed text stays editable`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.CreateDialog.UpdateCreateContent("Buy milk and eggs"))
      send(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 1, "account"))

      assertState { showCreateDialog && createDialogContent == "Buy milk" && createDialogFailed }

      send(FeedAction.CreateDialog.UpdateCreateContent("Buy milk and bread"))
      assertState { createDialogContent == "Buy milk and bread" }
    }

  @Test
  fun `when a delete fails before the create dialog confirms then the dialog shows no failure`() =
    feedReducer.test(loaded) {
      send(FeedAction.Crud.DeleteThought(testThought, "account"))
      send(FeedAction.CreateDialog.ShowCreateDialog)
      send(FeedAction.CreateDialog.UpdateCreateContent("Buy milk"))
      send(FeedAction.Crud.OperationFailed(WriteFailure.DELETE, null, "account"))

      assertState { showCreateDialog && createDialogContent == "Buy milk" && !createDialogFailed }
      assertEquals(WriteFailure.DELETE, state.writeFailure)

      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      assertCommands(FeedEffect.CreateThought("Buy milk", "account", 1))
    }

  @Test
  fun `when a delete fails while the create dialog is saving then the dialog keeps saving`() =
    feedReducer.test(loaded) {
      send(FeedAction.Crud.DeleteThought(testThought, "account"))
      send(FeedAction.CreateDialog.ShowCreateDialog)
      send(FeedAction.CreateDialog.UpdateCreateContent("Buy milk"))
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.Crud.OperationFailed(WriteFailure.DELETE, null, "account"))

      assertState { showCreateDialog && createDialogContent == "Buy milk" && createDialogSaving && !createDialogFailed }
      assertEquals(WriteFailure.DELETE, state.writeFailure)

      send(FeedAction.Crud.ThoughtSaved(1))
      assertState { !showCreateDialog && createDialogContent == "" }
    }

  @Test
  fun `when an earlier create finishes before the reopened dialog confirms then the reopened dialog keeps its text`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.CreateDialog.DismissCreateDialog)
      send(FeedAction.CreateDialog.ShowCreateDialog)
      send(FeedAction.CreateDialog.UpdateCreateContent("Call mom"))
      send(FeedAction.Crud.ThoughtSaved(1))

      assertState { showCreateDialog && createDialogContent == "Call mom" && !createDialogSaving }

      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      assertCommands(FeedEffect.CreateThought("Call mom", "account", 2))
    }

  @Test
  fun `when an earlier create finishes while the reopened dialog is saving then the reopened dialog stays open`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.CreateDialog.DismissCreateDialog)
      send(FeedAction.CreateDialog.ShowCreateDialog)
      send(FeedAction.CreateDialog.UpdateCreateContent("Call mom"))
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.Crud.ThoughtSaved(1))

      assertState { showCreateDialog && createDialogContent == "Call mom" && createDialogSaving }

      send(FeedAction.Crud.ThoughtSaved(2))
      assertState { !showCreateDialog && createDialogContent == "" }
    }

  @Test
  fun `when an earlier create fails while the reopened dialog is saving then the error goes to the screen`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.CreateDialog.DismissCreateDialog)
      send(FeedAction.CreateDialog.ShowCreateDialog)
      send(FeedAction.CreateDialog.UpdateCreateContent("Call mom"))
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 1, "account"))

      assertState { showCreateDialog && createDialogContent == "Call mom" && createDialogSaving && !createDialogFailed }
      assertEquals(WriteFailure.SAVE, state.writeFailure)
    }

  @Test
  fun `when a create fails while the edit dialog is saving then only the create dialog shows the failure`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "Buy milk")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)
      send(FeedAction.EditDialog.ShowEditDialog(testThought, "account"))
      send(FeedAction.EditDialog.UpdateEditContent("Edited"))
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 1, "account"))

      assertState { createDialogFailed && !createDialogSaving && editDialogSaving && !editDialogFailed }
    }

  @Test
  fun `when ConfirmCreateDialog with blank content then does nothing`() =
    feedReducer.test(loaded.copy(showCreateDialog = true, createDialogContent = "   ")) {
      send(FeedAction.CreateDialog.ConfirmCreateDialog)

      assertState { showCreateDialog && createDialogContent == "   " }
      assertNoEffects()
    }

  @Test
  fun `when ShowEditDialog then opens dialog with thought content`() =
    feedReducer.test(loaded) {
      send(FeedAction.EditDialog.ShowEditDialog(testThought, "account"))

      assertState { showEditDialog && editDialogContent == testThought.text && editDialogThought == testThought }
      assertNoEffects()
    }

  @Test
  fun `when UpdateEditContent then updates edit dialog content`() =
    feedReducer.test(loaded.copy(editDialog = EditDraft(testThought, testThought.text, heldCommand = null))) {
      send(FeedAction.EditDialog.UpdateEditContent("Updated content"))

      assertState { editDialogContent == "Updated content" }
      assertNoEffects()
    }

  @Test
  fun `when DismissEditDialog then closes dialog and clears state`() =
    feedReducer.test(
      loaded.copy(editDialog = EditDraft(testThought, "Content", heldCommand = null), editDialogFailed = true),
    ) {
      send(FeedAction.EditDialog.DismissEditDialog)

      assertState { !showEditDialog && editDialogContent == "" && editDialogThought == null && !editDialogFailed }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditDialog with content then keeps dialog open while saving and emits UpdateThought`() =
    feedReducer.test(
      loaded.copy(editDialog = EditDraft(testThought, "  Updated  ", heldCommand = null), editDialogFailed = true),
    ) {
      send(FeedAction.EditDialog.ConfirmEditDialog)

      assertState {
        showEditDialog && editDialogContent == "  Updated  " && editDialogThought == testThought && editDialogSaving &&
          !editDialogFailed
      }
      assertCommands(FeedEffect.UpdateThought(testThought, "Updated", "account", 1))
    }

  @Test
  fun `when ConfirmEditDialog with blank content then does nothing`() {
    val blankDraft = loaded.copy(editDialog = EditDraft(testThought, "   ", heldCommand = null))
    feedReducer.test(blankDraft) {
      send(FeedAction.EditDialog.ConfirmEditDialog)

      assertState(blankDraft)
      assertNoEffects()
    }
  }

  @Test
  fun `when the opened text is saved unchanged then the dialog closes and nothing is written`() {
    val openedToConfirmed = listOf("note" to "note", "note\n" to "note\n", "note" to " note\n", "" to "")
    openedToConfirmed.forEach { (opened, confirmed) ->
      feedReducer.test(loaded) {
        send(FeedAction.EditDialog.ShowEditDialog(testThought.copy(text = opened), "account"))
        send(FeedAction.EditDialog.UpdateEditContent(confirmed))
        send(FeedAction.EditDialog.ConfirmEditDialog)

        assertState(loaded.copy(editDialogOpeningId = 1))
        assertNoEffects()
      }
    }
  }

  @Test
  fun `when only the line break at the end of the opened text is removed then the change is saved`() =
    feedReducer.test(loaded) {
      send(FeedAction.EditDialog.ShowEditDialog(testThought.copy(text = "note\n"), "account"))
      send(FeedAction.EditDialog.UpdateEditContent("note"))
      send(FeedAction.EditDialog.ConfirmEditDialog)

      assertCommands(FeedEffect.UpdateThought(testThought.copy(text = "note\n"), "note", "account", 1))
    }

  @Test
  fun `when the thought is updated then the edit dialog closes and clears its state`() =
    feedReducer.test(
      loaded.copy(editDialog = EditDraft(testThought, "Edited", heldCommand = null)),
    ) {
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.Crud.ThoughtSaved(1))

      assertState { !showEditDialog && editDialogContent == "" && editDialogThought == null && !editDialogSaving }
    }

  @Test
  fun `when editing a thought fails then the dialog stays open with the edited text and the failure`() =
    feedReducer.test(loaded.copy(editDialog = EditDraft(testThought, "Edited", heldCommand = null))) {
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 1, "account"))

      assertState {
        showEditDialog && editDialogContent == "Edited" && editDialogThought == testThought && !editDialogSaving &&
          editDialogFailed
      }
      assertNoEffects()
    }

  @Test
  fun `when editing a thought fails then the error stays in the dialog only`() =
    feedReducer.test(loaded.copy(editDialog = EditDraft(testThought, "Edited", heldCommand = null))) {
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 1, "account"))

      assertEquals(null, state.writeFailure)
    }

  @Test
  fun `when a retried edit succeeds then no error is left`() =
    feedReducer.test(
      loaded.copy(editDialog = EditDraft(testThought, "Edited", heldCommand = null)),
    ) {
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 1, "account"))
      send(FeedAction.EditDialog.ConfirmEditDialog)
      assertCommands(FeedEffect.UpdateThought(testThought, "Edited", "account", 2))
      send(FeedAction.Crud.ThoughtSaved(2))

      assertState { !showEditDialog && !editDialogFailed && writeFailure == null }
    }

  @Test
  fun `when ConfirmEditDialog while saving then does not send a second update`() =
    feedReducer.test(loaded.copy(editDialog = EditDraft(testThought, "Edited", heldCommand = null))) {
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.EditDialog.ConfirmEditDialog)

      assertEquals(listOf<FeedEffect>(FeedEffect.UpdateThought(testThought, "Edited", "account", 1)), allEmittedCommands)
    }

  @Test
  fun `when text arrives after ConfirmEditDialog then the dialog keeps the confirmed text`() =
    feedReducer.test(loaded.copy(editDialog = EditDraft(testThought, "Edited", heldCommand = null))) {
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.EditDialog.UpdateEditContent("Edited again"))

      assertState { editDialogContent == "Edited" && editDialogSaving }
      assertNoEffects()
      assertEquals(listOf<FeedEffect>(FeedEffect.UpdateThought(testThought, "Edited", "account", 1)), allEmittedCommands)
    }

  @Test
  fun `when text arrives after ConfirmEditDialog and the thought is updated then the dialog closes`() =
    feedReducer.test(
      loaded.copy(editDialog = EditDraft(testThought, "Edited", heldCommand = null)),
    ) {
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.EditDialog.UpdateEditContent("Edited again"))

      assertState { editDialogContent == "Edited" }

      send(FeedAction.Crud.ThoughtSaved(1))
      assertState { !showEditDialog && editDialogContent == "" && !editDialogSaving }
    }

  @Test
  fun `when text arrives after ConfirmEditDialog and the edit fails then the confirmed text stays editable`() =
    feedReducer.test(loaded.copy(editDialog = EditDraft(testThought, "Edited", heldCommand = null))) {
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.EditDialog.UpdateEditContent("Edited again"))
      send(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 1, "account"))

      assertState { showEditDialog && editDialogContent == "Edited" && editDialogFailed }

      send(FeedAction.EditDialog.UpdateEditContent("Edited once more"))
      assertState { editDialogContent == "Edited once more" }
    }

  @Test
  fun `when a delete fails before the edit dialog confirms then the dialog shows no failure`() =
    feedReducer.test(loaded) {
      send(FeedAction.Crud.DeleteThought(testThought.copy(id = "2"), "account"))
      send(FeedAction.EditDialog.ShowEditDialog(testThought, "account"))
      send(FeedAction.EditDialog.UpdateEditContent("Edited"))
      send(FeedAction.Crud.OperationFailed(WriteFailure.DELETE, null, "account"))

      assertState { showEditDialog && editDialogContent == "Edited" && !editDialogFailed }
      assertEquals(WriteFailure.DELETE, state.writeFailure)

      send(FeedAction.EditDialog.ConfirmEditDialog)
      assertCommands(FeedEffect.UpdateThought(testThought, "Edited", "account", 1))
    }

  @Test
  fun `when a delete fails while the edit dialog is saving then the dialog keeps saving`() =
    feedReducer.test(loaded) {
      send(FeedAction.Crud.DeleteThought(testThought.copy(id = "2"), "account"))
      send(FeedAction.EditDialog.ShowEditDialog(testThought, "account"))
      send(FeedAction.EditDialog.UpdateEditContent("Edited"))
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.Crud.OperationFailed(WriteFailure.DELETE, null, "account"))

      assertState { showEditDialog && editDialogContent == "Edited" && editDialogSaving && !editDialogFailed }
      assertEquals(WriteFailure.DELETE, state.writeFailure)

      send(FeedAction.Crud.ThoughtSaved(1))
      assertState { !showEditDialog && editDialogContent == "" }
    }

  @Test
  fun `when an earlier edit finishes before the reopened dialog confirms then the reopened dialog keeps its text`() =
    feedReducer.test(
      loaded.copy(editDialog = EditDraft(testThought, "Edited", heldCommand = null)),
    ) {
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.EditDialog.DismissEditDialog)
      send(FeedAction.EditDialog.ShowEditDialog(testThought, "account"))
      send(FeedAction.EditDialog.UpdateEditContent("Edited again"))
      send(FeedAction.Crud.ThoughtSaved(1))

      assertState { showEditDialog && editDialogContent == "Edited again" && !editDialogSaving }

      send(FeedAction.EditDialog.ConfirmEditDialog)
      assertCommands(FeedEffect.UpdateThought(testThought, "Edited again", "account", 2))
    }

  @Test
  fun `when an earlier edit finishes while the reopened dialog is saving then the reopened dialog stays open`() =
    feedReducer.test(
      loaded.copy(editDialog = EditDraft(testThought, "Edited", heldCommand = null)),
    ) {
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.EditDialog.DismissEditDialog)
      send(FeedAction.EditDialog.ShowEditDialog(testThought, "account"))
      send(FeedAction.EditDialog.UpdateEditContent("Edited again"))
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.Crud.ThoughtSaved(1))

      assertState { showEditDialog && editDialogContent == "Edited again" && editDialogSaving }

      send(FeedAction.Crud.ThoughtSaved(2))
      assertState { !showEditDialog && editDialogContent == "" }
    }

  @Test
  fun `when an earlier edit fails while the reopened dialog is saving then the error goes to the screen`() =
    feedReducer.test(loaded.copy(editDialog = EditDraft(testThought, "Edited", heldCommand = null))) {
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.EditDialog.DismissEditDialog)
      send(FeedAction.EditDialog.ShowEditDialog(testThought, "account"))
      send(FeedAction.EditDialog.UpdateEditContent("Edited again"))
      send(FeedAction.EditDialog.ConfirmEditDialog)
      send(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 1, "account"))

      assertState { showEditDialog && editDialogContent == "Edited again" && editDialogSaving && !editDialogFailed }
      assertEquals(WriteFailure.SAVE, state.writeFailure)
    }

  @Test
  fun `when the next write starts then the failure of the last one is cleared`() {
    val failed =
      loaded.copy(
        writeFailure = WriteFailure.DELETE,
        showCreateDialog = true,
        createDialogContent = "Buy milk",
        editDialog = EditDraft(testThought, "Edited", heldCommand = null),
      )
    listOf(
      FeedAction.Crud.DeleteThought(testThought, "account"),
      FeedAction.CreateDialog.ConfirmCreateDialog,
      FeedAction.EditDialog.ConfirmEditDialog,
    ).forEach { write ->
      feedReducer.test(failed) {
        send(write)

        assertCommandCount(1)
        assertNull(state.writeFailure, "after $write")
      }
    }
  }

  @Test
  fun `when a dialog without a text is confirmed then no write starts and the failure stays`() {
    val failed =
      loaded.copy(
        writeFailure = WriteFailure.DELETE,
        showCreateDialog = true,
        editDialog = EditDraft(testThought, "", heldCommand = null),
      )
    listOf(FeedAction.CreateDialog.ConfirmCreateDialog, FeedAction.EditDialog.ConfirmEditDialog).forEach { confirm ->
      feedReducer.test(failed) {
        send(confirm)

        assertNoEffects()
        assertEquals(WriteFailure.DELETE, state.writeFailure, "after $confirm")
      }
    }
  }
}
