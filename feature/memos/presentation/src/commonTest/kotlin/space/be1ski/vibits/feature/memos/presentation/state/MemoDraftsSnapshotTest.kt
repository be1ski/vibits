package space.be1ski.vibits.feature.memos.presentation.state

import space.be1ski.vibits.core.platform.logging.LogLevel
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class MemoDraftsSnapshotTest {
  private val memo =
    Memo(
      name = "memos/1",
      content = "old text",
      createTime = Instant.parse("2026-12-01T10:00:00Z"),
      updateTime = Instant.parse("2026-12-02T10:00:00.123Z"),
    )
  private val otherMemo = Memo(name = "memos/2", content = "other text")
  private val text = "say \"hi\"\nline two 🙂"

  @BeforeTest
  @AfterTest
  fun clearLog() {
    Log.clear()
  }

  @Test
  fun `when both editors are open and an edit draft is closed then all texts come back`() {
    val state =
      MemosState(
        showCreateDialog = true,
        createDialogContent = text,
        showEditDialog = true,
        editDialogMemo = memo,
        editDialogContent = "$text edited",
        editDrafts = mapOf("memos/2" to EditDraft(otherMemo, "$text closed")),
      )

    assertEquals(state, restoreDrafts(assertNotNull(state.saveDrafts())))
  }

  @Test
  fun `when the new memo editor was closed with a text then the text comes back and the editor stays closed`() {
    val state = MemosState(createDialogContent = "later")

    assertEquals(state, restoreDrafts(assertNotNull(state.saveDrafts())))
  }

  @Test
  fun `when an empty editor is open then it comes back open`() {
    val state = MemosState(showCreateDialog = true)

    assertEquals(state, restoreDrafts(assertNotNull(state.saveDrafts())))
  }

  @Test
  fun `when there is no draft and no open editor then nothing is saved`() {
    assertNull(MemosState(memos = listOf(memo)).saveDrafts())
  }

  @Test
  fun `when the texts are saved during a write then the editors come back editable`() {
    val saving =
      MemosState(
        isLoading = true,
        lastWriteAttemptId = 4,
        showCreateDialog = true,
        createDialogContent = "new text",
        createDialogAttemptId = 3,
        createDialogFailed = true,
        showEditDialog = true,
        editDialogMemo = memo,
        editDialogContent = "edited text",
        editDialogAttemptId = 4,
        editDialogFailed = true,
      )

    val restored = restoreDrafts(assertNotNull(saving.saveDrafts()))

    assertFalse(restored.createDialogSaving)
    assertFalse(restored.editDialogSaving)
    assertFalse(restored.createDialogFailed)
    assertFalse(restored.editDialogFailed)
    assertFalse(restored.isLoading)
    assertTrue(restored.showCreateDialog)
    assertEquals("new text", restored.createDialogContent)
    assertTrue(restored.showEditDialog)
    assertEquals("edited text", restored.editDialogContent)
  }

  @Test
  fun `when the state holds an account and a list then the saved string holds neither`() {
    val state =
      MemosState(
        baseUrl = "https://memos.example",
        token = "token-1",
        memos = listOf(Memo(name = "memos/9", content = "listed")),
        showCreateDialog = true,
      )

    val saved = assertNotNull(state.saveDrafts())

    assertFalse("memos.example" in saved)
    assertFalse("token-1" in saved)
    assertFalse("listed" in saved)
  }

  @Test
  fun `when the drafts are longer than the limit then nothing is saved and the log does not quote them`() {
    assertNull(MemosState(createDialogContent = "secret".repeat(20_000)).saveDrafts())

    assertSingleWarningWithoutSecret()
  }

  @Test
  fun `when the JSON is exactly 100000 characters long then it is saved`() {
    val overhead = assertNotNull(MemosState(createDialogContent = "a").saveDrafts()).length - 1
    val longestText = "a".repeat(100_000 - overhead)

    assertEquals(100_000, MemosState(createDialogContent = longestText).saveDrafts()?.length)
    assertNull(MemosState(createDialogContent = longestText + "a").saveDrafts())
  }

  @Test
  fun `when the saved string cannot be read then the state is empty and the log does not quote it`() {
    val openEdit = MemosState(showEditDialog = true, editDialogMemo = memo, editDialogContent = "edited text")
    val wrongDate = assertNotNull(openEdit.saveDrafts()).replace("2026-12-01T10:00:00Z", "secret")
    assertTrue("secret" in wrongDate)

    listOf("not json secret", "{}", wrongDate).forEach { broken ->
      Log.clear()

      assertEquals(MemosState(), restoreDrafts(broken))
      assertSingleWarningWithoutSecret()
    }
  }

  private fun assertSingleWarningWithoutSecret() {
    val entry = Log.logs.single()
    assertEquals(LogLevel.WARN, entry.level)
    assertFalse("secret" in entry.message)
  }
}
