package space.be1ski.vibits.feature.memos.presentation.state

import space.be1ski.vibits.core.platform.logging.LogLevel
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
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
  private val alice = ServerUser("users/alice", createTime = Instant.parse("2026-01-01T10:00:00Z"))
  private val bob = alice.copy(name = "users/bob")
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

    assertEquals(state, MemosState().restoreDrafts(assertNotNull(state.saveDrafts())))
  }

  @Test
  fun `when the drafts come back to the place of their memos then the edits are there too`() {
    val server = MemosState(baseUrl = "https://a.example", token = "token-1")
    val local = server.copy(isOfflineMode = true)
    listOf(
      server to server.copy(baseUrl = "https://a.example/", token = "token-2"),
      local to local.copy(baseUrl = "https://b.example"),
    ).forEach { (old, new) ->
      val restored = new.restoreDrafts(assertNotNull(old.withAllDrafts().saveDrafts()))

      assertEquals(new.withAllDrafts(), restored)
    }
  }

  @Test
  fun `when the drafts come back to another place then only the text of the new memo is there and nothing is logged`() {
    val server = MemosState(baseUrl = "https://a.example", token = "token-1")
    val otherServer = MemosState(baseUrl = "https://b.example", token = "token-1")
    val local = server.copy(isOfflineMode = true)
    listOf(server to otherServer, server to local, local to server).forEach { (old, new) ->
      val restored = new.restoreDrafts(assertNotNull(old.withAllDrafts().saveDrafts()))

      assertEquals(new.copy(showCreateDialog = true, createDialogContent = text), restored)
    }
    assertEquals(emptyList(), Log.logs)
  }

  @Test
  fun `when the drafts come back to another user or a new one of the same name then only the text of the new memo is there`() {
    val server = MemosState(baseUrl = "https://a.example", token = "token-1")
    val newAlice = alice.copy(createTime = Instant.parse("2026-06-01T10:00:00Z"))
    listOf(bob, newAlice).forEach { other ->
      val restored = server.restoreDrafts(assertNotNull(server.withAllDrafts().saveDrafts(alice)), other)

      assertEquals(server.copy(showCreateDialog = true, createDialogContent = text), restored, "$other")
    }
  }

  @Test
  fun `when the user is the same or one of the two, or its time of creation, is not known then the edits are there too`() {
    val server = MemosState(baseUrl = "https://a.example", token = "token-1")
    val aliceWithoutTime = alice.copy(createTime = null)
    listOf(
      alice to alice,
      alice to aliceWithoutTime,
      aliceWithoutTime to alice,
      alice to null,
      null to bob,
      null to null,
    ).forEach { (old, new) ->
      val restored = server.restoreDrafts(assertNotNull(server.withAllDrafts().saveDrafts(old)), new)

      assertEquals(server.withAllDrafts(), restored, "$old to $new")
    }
  }

  @Test
  fun `when the stored user changes then the edits of local memos come back`() {
    val local = MemosState(baseUrl = "https://a.example", token = "token-1", isOfflineMode = true)

    val restored = local.restoreDrafts(assertNotNull(local.withAllDrafts().saveDrafts(alice)), bob)

    assertEquals(local.withAllDrafts(), restored)
  }

  private fun MemosState.saveDrafts() = saveDrafts(alice)

  private fun MemosState.restoreDrafts(json: String) = restoreDrafts(json, alice)

  private fun MemosState.withAllDrafts() =
    copy(
      showCreateDialog = true,
      createDialogContent = text,
      showEditDialog = true,
      editDialogMemo = memo,
      editDialogContent = "edited",
      editDrafts = mapOf("memos/2" to EditDraft(otherMemo, "closed")),
    )

  @Test
  fun `when the new memo editor was closed with a text then the text comes back and the editor stays closed`() {
    val state = MemosState(createDialogContent = "later")

    assertEquals(state, MemosState().restoreDrafts(assertNotNull(state.saveDrafts())))
  }

  @Test
  fun `when an empty editor is open then it comes back open`() {
    val state = MemosState(showCreateDialog = true)

    assertEquals(state, MemosState().restoreDrafts(assertNotNull(state.saveDrafts())))
  }

  @Test
  fun `when there is no draft and no open editor then nothing is saved`() {
    assertNull(MemosState(memos = listOf(memo)).saveDrafts())
  }

  @Test
  fun `when the texts are saved during a write then the editors come back editable`() {
    val saving =
      MemosState(
        remoteLoadsInFlight = 1,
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

    val restored = MemosState().restoreDrafts(assertNotNull(saving.saveDrafts()))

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
  fun `when the state holds a token and a list then the saved string holds neither`() {
    val state =
      MemosState(
        baseUrl = "https://memos.example",
        token = "token-1",
        memos = listOf(Memo(name = "memos/9", content = "listed")),
        showCreateDialog = true,
      )

    val saved = assertNotNull(state.saveDrafts())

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
    val userWithoutName =
      """{"serverUrl":null,"user":{"createTime":null},"newMemoOpen":true,"newMemoText":"secret","openEdit":null,"closedEdits":[]}"""
    val editWithoutMemo =
      """{"serverUrl":null,"user":null,"newMemoOpen":true,"newMemoText":"secret","openEdit":{"text":"secret"},"closedEdits":[]}"""
    val memoWithoutName =
      """{"serverUrl":null,"user":null,"newMemoOpen":true,"newMemoText":"","openEdit":{"memo":{"content":"secret"},"text":""},"closedEdits":[]}"""

    listOf("not json secret", "{}", wrongDate, userWithoutName, editWithoutMemo, memoWithoutName).forEach { broken ->
      Log.clear()

      assertEquals(MemosState(), MemosState().restoreDrafts(broken))
      assertSingleWarningWithoutSecret()
    }
  }

  private fun assertSingleWarningWithoutSecret() {
    val entry = Log.logs.single()
    assertEquals(LogLevel.WARN, entry.level)
    assertFalse("secret" in entry.message)
  }
}
