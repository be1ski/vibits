package space.be1ski.vibits.feature.feed.presentation.state

import space.be1ski.vibits.feature.feed.presentation.LIST_CHANGED
import space.be1ski.vibits.feature.feed.presentation.LIST_DELETED
import space.be1ski.vibits.feature.feed.presentation.RESERVED_TEXT
import space.be1ski.vibits.feature.feed.presentation.THOUGHT_CHANGED
import space.be1ski.vibits.feature.feed.presentation.THOUGHT_DELETED
import space.be1ski.vibits.feature.feed.presentation.TOO_LONG
import space.be1ski.vibits.feature.feed.presentation.entry
import space.be1ski.vibits.feature.feed.presentation.heldDeletion
import space.be1ski.vibits.feature.feed.presentation.heldEdit
import space.be1ski.vibits.feature.feed.presentation.heldListDeletion
import space.be1ski.vibits.feature.feed.presentation.heldMarks
import space.be1ski.vibits.feature.feed.presentation.state.HeldAnswer.DISCARD
import space.be1ski.vibits.feature.feed.presentation.state.HeldAnswer.EDIT
import space.be1ski.vibits.feature.feed.presentation.state.HeldAnswer.KEEP_MINE
import space.be1ski.vibits.feature.feed.presentation.state.HeldAnswer.SEND_AGAIN
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HeldAnswerTest {
  private val listConflict = heldListDeletion.entry(LIST_CHANGED)
  private val refusal = heldMarks.entry(TOO_LONG)
  private val idle = stateWith(SyncState.Idle)
  private val otherStates =
    listOf(
      SyncState.Running,
      SyncState.NoConnection,
      SyncState.Key,
      SyncState.Storage("busy"),
      SyncState.OtherData,
      SyncState.Unreadable,
    ).map { stateWith(it) }

  private fun stateWith(
    sync: SyncState,
    vararg unsent: Unsent,
  ) = FeedState(view = unreadView.copy(owner = "account", unsent = unsent.toList(), state = sync, loaded = true))

  @Test
  fun `when a change is held then its buttons follow from the reason and the kind of change`() {
    val reserved = RESERVED_TEXT
    val hidden = """{"code": "hidden_content", "message": "Files"}"""
    val unknownCode = """{"code": "later_version", "message": "New"}"""
    listOf(
      heldEdit.entry(THOUGHT_CHANGED) to listOf(KEEP_MINE, DISCARD),
      heldDeletion.entry(THOUGHT_CHANGED) to listOf(KEEP_MINE, DISCARD),
      heldEdit.entry(THOUGHT_DELETED) to listOf(DISCARD),
      heldListDeletion.entry(LIST_CHANGED) to listOf(DISCARD),
      heldListDeletion.entry(LIST_DELETED) to listOf(DISCARD),
      heldEdit.entry(TOO_LONG) to listOf(EDIT, SEND_AGAIN, DISCARD),
      heldEdit.entry(reserved) to listOf(EDIT, SEND_AGAIN, DISCARD),
      heldEdit.entry("""{"code": "too_long"}""") to listOf(EDIT, SEND_AGAIN, DISCARD),
      heldMarks.entry(TOO_LONG) to listOf(SEND_AGAIN, DISCARD),
      heldDeletion.entry(reserved) to listOf(SEND_AGAIN, DISCARD),
      heldDeletion.entry(hidden) to listOf(SEND_AGAIN, DISCARD),
      heldEdit.entry(unknownCode) to listOf(SEND_AGAIN, DISCARD),
    ).forEach { (entry, answers) -> assertEquals(answers, entry.heldAnswers(), "$entry") }
  }

  @Test
  fun `when a change waits then it has no buttons`() {
    assertEquals(emptyList(), heldEdit.entry(error = null).heldAnswers())
  }

  @Test
  fun `when a list was changed elsewhere then its change can be discarded only while the state is idle`() {
    assertTrue(idle.canDiscard(listConflict))
    otherStates.forEach { assertFalse(it.canDiscard(listConflict), "${it.view.state}") }
  }

  @Test
  fun `when a change is held for another reason then it can be discarded in every state`() {
    listOf(refusal, heldEdit.entry(THOUGHT_CHANGED), heldEdit.entry(THOUGHT_DELETED)).forEach { entry ->
      (otherStates + idle).forEach { assertTrue(it.canDiscard(entry), "$entry ${it.view.state}") }
    }
  }

  @Test
  fun `when a list conflict is among the held changes then all can be discarded only while the state is idle`() {
    assertTrue(stateWith(SyncState.Idle, refusal, listConflict).canDiscardAll())
    assertFalse(stateWith(SyncState.Running, refusal, listConflict).canDiscardAll())
    assertTrue(stateWith(SyncState.Running, refusal).canDiscardAll())
  }
}
