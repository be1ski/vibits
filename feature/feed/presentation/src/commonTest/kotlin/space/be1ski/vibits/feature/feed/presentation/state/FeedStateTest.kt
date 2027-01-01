package space.be1ski.vibits.feature.feed.presentation.state

import kotlinx.serialization.json.JsonObject
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeedStateTest {
  private val waiting = Unsent(DeleteThought("first", "milk", "Buy milk"), moment("2027-01-05T08:00:00Z"), error = null)
  private val held = Unsent(DeleteThought("second", "mom", "Call mom"), moment("2027-01-05T08:00:00Z"), JsonObject(emptyMap()))
  private val failures =
    listOf(
      SyncState.NoConnection,
      SyncState.Key,
      SyncState.Storage("unreachable"),
      SyncState.OtherData,
      SyncState.Unreadable,
    )

  private fun state(
    sync: SyncState,
    loaded: Boolean,
    unsent: List<Unsent> = emptyList(),
  ) = FeedState(view = unreadView.copy(state = sync, loaded = loaded, unsent = unsent))

  @Test
  fun `when nothing was read yet then a pass runs and nothing has failed`() {
    val state = FeedState()

    assertTrue(state.isPassRunning)
    assertFalse(state.initialDataLoaded)
    assertNull(state.firstLoadFailure)
  }

  @Test
  fun `when a pass fails before the first load then it is a failure of the first load`() {
    failures.forEach { sync ->
      val state = state(sync, loaded = false)

      assertEquals(sync, state.failure)
      assertEquals(sync, state.firstLoadFailure)
      assertFalse(state.showsLastLoadedData)
      assertTrue(state.hasSyncError)
      assertFalse(state.isPassRunning)
    }
  }

  @Test
  fun `when a pass fails after data was loaded then the last loaded data is marked`() {
    failures.forEach { sync ->
      val state = state(sync, loaded = true)

      assertEquals(sync, state.failure)
      assertNull(state.firstLoadFailure)
      assertTrue(state.showsLastLoadedData)
    }
  }

  @Test
  fun `when a pass runs or has read everything then nothing has failed`() {
    listOf(SyncState.Idle, SyncState.Running).forEach { sync ->
      val state = state(sync, loaded = true, unsent = listOf(waiting))

      assertNull(state.failure)
      assertFalse(state.showsLastLoadedData)
      assertFalse(state.hasSyncError)
    }
  }

  @Test
  fun `when changes wait and one is held then each is counted once and the held one is an error`() {
    val state = state(SyncState.Idle, loaded = true, unsent = listOf(waiting, held))

    assertEquals(1, state.waiting)
    assertEquals(listOf(held), state.held)
    assertTrue(state.hasSyncError)
  }
}
