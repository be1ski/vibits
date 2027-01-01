package space.be1ski.vibits.feature.feed.presentation.state

import space.be1ski.vibits.core.platform.logging.LogLevel
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.reducer.feedReducer
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DraftsTest {
  private val thought = thought(text = "old text", writtenAt = "2026-12-01T10:00:00Z", id = "1")
  private val otherThought = thought(text = "other text", writtenAt = "2026-12-02T10:00:00Z", id = "2")
  private val text = "say \"hi\"\nline two 🙂"

  @BeforeTest
  @AfterTest
  fun clearLog() {
    Log.clear()
  }

  @Test
  fun `when the drafts come back to the owner of their thoughts then all texts are there`() {
    listOf("account", "offline").forEach { owner ->
      val view = viewOf(owner)
      val saved = assertNotNull(FeedState(view = view).withAllDrafts().saveDrafts())

      val restored = FeedState().restoreDrafts(saved).withView(view)

      assertEquals(FeedState().withView(view).withAllDrafts(), restored, owner)
    }
  }

  @Test
  fun `when the drafts come back to another owner then only the text of the new thought is there and nothing is logged`() {
    listOf(
      "account" to "other account",
      "account" to "offline",
      "offline" to "account",
    ).forEach { (old, new) ->
      val saved = assertNotNull(FeedState(view = viewOf(old)).withAllDrafts().saveDrafts())

      val restored = FeedState().restoreDrafts(saved).withView(viewOf(new))

      val expected =
        FeedState()
          .withView(viewOf(new))
          .copy(showCreateDialog = true, createDialogContent = text)
      assertEquals(expected, restored, "$old to $new")
      assertNull(restored.waitingEdits, "$old to $new")
    }
    assertEquals(emptyList(), Log.logs)
  }

  @Test
  fun `when no view has named an owner yet then the edits wait for it`() {
    val state = FeedState(view = viewOf("account")).withAllDrafts()
    val waiting =
      OwnedEdits(
        owner = "account",
        open = state.editDialog,
        closed = state.editDrafts,
      )

    val restored = FeedState().restoreDrafts(assertNotNull(state.saveDrafts()))

    listOf(restored, restored.withView(unreadView)).forEach { unnamed ->
      assertEquals(waiting, unnamed.waitingEdits)
      assertFalse(unnamed.showEditDialog)
      assertTrue(unnamed.showCreateDialog)
      assertEquals(text, unnamed.createDialogContent)
    }
  }

  @Test
  fun `when the app is killed again before a view has named the owner then the edits are saved once more`() {
    val saved = assertNotNull(FeedState(view = viewOf("account")).withAllDrafts().saveDrafts())

    assertEquals(saved, FeedState().restoreDrafts(saved).saveDrafts())
  }

  @Test
  fun `when the new thought editor was closed with a text then the text comes back and the editor stays closed`() {
    val state = FeedState(createDialogContent = "later")

    assertEquals(state, FeedState().restoreDrafts(assertNotNull(state.saveDrafts())))
  }

  @Test
  fun `when an empty editor is open then it comes back open`() {
    val state = FeedState(showCreateDialog = true)

    assertEquals(state, FeedState().restoreDrafts(assertNotNull(state.saveDrafts())))
  }

  @Test
  fun `when there is no draft and no open editor then nothing is saved`() {
    assertNull(FeedState(view = viewOf("account")).saveDrafts())
  }

  @Test
  fun `when the texts are saved during a write then the editors come back editable`() {
    val view = viewOf("account")
    val saving =
      FeedState(
        view = view,
        lastWriteAttemptId = 4,
        showCreateDialog = true,
        createDialogContent = "new text",
        createDialogAttemptId = 3,
        createDialogFailed = true,
        editDialog = EditDraft(thought, "edited text", heldCommand = null),
        editDialogAttemptId = 4,
        editDialogFailed = true,
      )

    val restored = FeedState().restoreDrafts(assertNotNull(saving.saveDrafts())).withView(view)

    assertFalse(restored.createDialogSaving)
    assertFalse(restored.editDialogSaving)
    assertFalse(restored.createDialogFailed)
    assertFalse(restored.editDialogFailed)
    assertTrue(restored.showCreateDialog)
    assertEquals("new text", restored.createDialogContent)
    assertTrue(restored.showEditDialog)
    assertEquals("edited text", restored.editDialogContent)
  }

  @Test
  fun `when the state holds a list then the saved string does not hold it`() {
    val listed = thought(text = "listed", writtenAt = "2026-12-03T10:00:00Z", id = "9")
    val state =
      FeedState(
        view = viewOf("account").copy(journal = journal(thoughts = listOf(listed))),
        showCreateDialog = true,
      )

    val saved = assertNotNull(state.saveDrafts())

    assertFalse("listed" in saved)
  }

  @Test
  fun `when the drafts are longer than the limit then nothing is saved and the log does not quote them`() {
    assertNull(FeedState(createDialogContent = "secret".repeat(20_000)).saveDrafts())

    assertSingleWarningWithoutSecret()
  }

  @Test
  fun `when the JSON is exactly 100000 characters long then it is saved`() {
    val overhead = assertNotNull(FeedState(createDialogContent = "a").saveDrafts()).length - 1
    val longestText = "a".repeat(100_000 - overhead)

    assertEquals(100_000, FeedState(createDialogContent = longestText).saveDrafts()?.length)
    assertNull(FeedState(createDialogContent = longestText + "a").saveDrafts())
  }

  @Test
  fun `when the saved string cannot be read then the state is empty and the log does not quote it`() {
    val openEdit =
      FeedState(
        view = viewOf("account"),
        editDialog = EditDraft(thought, "edited text", heldCommand = null),
      )
    val wrongDate = assertNotNull(openEdit.saveDrafts()).replace("2026-12-01T10:00:00Z", "secret")
    assertTrue("secret" in wrongDate)
    val releasedApp =
      """{"serverUrl":null,"user":null,"newMemoOpen":true,"newMemoText":"secret","openEdit":null,"closedEdits":[]}"""

    listOf("not json secret", "{}", wrongDate, releasedApp).forEach { broken ->
      Log.clear()

      assertEquals(FeedState(), FeedState().restoreDrafts(broken))
      assertSingleWarningWithoutSecret()
    }
  }

  private fun viewOf(owner: String): JournalView =
    unreadView.copy(
      journal = journal(thoughts = listOf(thought, otherThought)),
      owner = owner,
      loaded = true,
    )

  private fun FeedState.withView(view: JournalView) = feedReducer(FeedAction.Loading.ViewChanged(view), this).state

  private fun FeedState.withAllDrafts() =
    copy(
      showCreateDialog = true,
      createDialogContent = text,
      editDialog = EditDraft(thought, "$text edited", heldCommand = null),
      editDrafts = mapOf("2" to EditDraft(otherThought, "$text closed", heldCommand = null)),
    )

  private fun assertSingleWarningWithoutSecret() {
    val entry = Log.logs.single()
    assertEquals(LogLevel.WARN, entry.level)
    assertFalse("secret" in entry.message)
  }
}
