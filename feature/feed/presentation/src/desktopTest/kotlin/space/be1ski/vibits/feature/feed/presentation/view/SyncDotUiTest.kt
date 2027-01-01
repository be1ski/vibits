package space.be1ski.vibits.feature.feed.presentation.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.performClick
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.feed.presentation.TOO_LONG
import space.be1ski.vibits.feature.feed.presentation.entry
import space.be1ski.vibits.feature.feed.presentation.heldEdit
import space.be1ski.vibits.feature.feed.presentation.heldMarks
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SyncDotUiTest {
  private val surroundings = Surroundings()
  private val waitingEdit = heldEdit.entry(error = null)
  private val waitingMarks = heldMarks.entry(error = null)
  private val refusedEdit = heldEdit.entry(TOO_LONG)
  private var state by mutableStateOf(FeedState())

  @BeforeTest
  fun setSurroundings() = surroundings.set(language = "en")

  @AfterTest
  fun restoreSurroundings() = surroundings.restore()

  @Test
  fun `when a pass takes the changes then the dot counts what waits before it, after it and after a refusal`() =
    runCompactUiTest {
      setThemedContent { SyncDot(state, onClick = {}) }

      assertName("2 pending changes", SyncState.Idle, waitingEdit, waitingMarks)
      assertName("Syncing...", SyncState.Running, waitingEdit, waitingMarks)
      assertName("1 pending change", SyncState.Idle, waitingMarks)
      assertName("Synced", SyncState.Idle)
      assertName("Sync failed, Changes not accepted: 1, 1 pending change", SyncState.Idle, refusedEdit, waitingMarks)
      assertName("Sync failed, Changes not accepted: 1", SyncState.Idle, refusedEdit)
      assertName("Sync failed, Changes not accepted: 2", SyncState.Idle, refusedEdit, heldMarks.entry(TOO_LONG))
      assertName("1 pending change", SyncState.Idle, waitingMarks)
    }

  @Test
  fun `when a pass ends with a failure then the dot is named failed, until the next one runs`() =
    runCompactUiTest {
      setThemedContent { SyncDot(state, onClick = {}) }

      listOf(SyncState.NoConnection, SyncState.Key, SyncState.Storage("busy"), SyncState.OtherData, SyncState.Unreadable).forEach {
        assertName("Sync failed, 1 pending change", it, waitingEdit)
        assertName("Sync failed", it)
      }
      assertName("Syncing...", SyncState.Running, refusedEdit)
    }

  @Test
  fun `when the dot is shown then it is a button and hands on a click`() =
    runCompactUiTest {
      var clicks = 0
      setThemedContent { SyncDot(state, onClick = { clicks++ }) }

      onNode(hasClickAction()).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).performClick()

      assertEquals(1, clicks)
    }

  private fun ComposeUiTest.assertName(
    expected: String,
    sync: SyncState,
    vararg unsent: Unsent,
  ) {
    state = FeedState(view = unreadView.copy(owner = "account", unsent = unsent.toList(), state = sync, loaded = true))
    mainClock.advanceTimeByFrame()
    onNode(hasClickAction()).assertContentDescriptionEquals(expected)
  }
}
