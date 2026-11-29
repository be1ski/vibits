package space.be1ski.vibits.feature.memos.presentation

import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MemosStateTest {
  @Test
  fun `when baseUrl and token are blank then hasCredentials is false`() {
    val state = MemosState(baseUrl = "", token = "")

    assertFalse(state.hasCredentials)
  }

  @Test
  fun `when baseUrl is blank and token is not then hasCredentials is false`() {
    val state = MemosState(baseUrl = "", token = "token123")

    assertFalse(state.hasCredentials)
  }

  @Test
  fun `when baseUrl is not blank and token is blank then hasCredentials is false`() {
    val state = MemosState(baseUrl = "https://api.com", token = "")

    assertFalse(state.hasCredentials)
  }

  @Test
  fun `when baseUrl and token are not blank then hasCredentials is true`() {
    val state = MemosState(baseUrl = "https://api.com", token = "token123")

    assertTrue(state.hasCredentials)
  }

  @Test
  fun `when offline mode then needsCredentials is false regardless of credentials`() {
    val stateWithoutCreds = MemosState(baseUrl = "", token = "", isOfflineMode = true)
    val stateWithCreds = MemosState(baseUrl = "https://api.com", token = "token", isOfflineMode = true)

    assertFalse(stateWithoutCreds.needsCredentials)
    assertFalse(stateWithCreds.needsCredentials)
  }

  @Test
  fun `when online mode without credentials then needsCredentials is true`() {
    val state = MemosState(baseUrl = "", token = "", isOfflineMode = false)

    assertTrue(state.needsCredentials)
  }

  @Test
  fun `when online mode with credentials then needsCredentials is false`() {
    val state = MemosState(baseUrl = "https://api.com", token = "token123", isOfflineMode = false)

    assertFalse(state.needsCredentials)
  }

  @Test
  fun `when the last server load failed with an empty queue then the sync dot shows an error`() {
    assertTrue(MemosState(serverFailure = ServerFailure(503)).hasSyncError)
  }

  @Test
  fun `when the queue has failed operations then the sync dot shows an error`() {
    assertTrue(MemosState(syncStatus = SyncStatus(failedCount = 1)).hasSyncError)
  }

  @Test
  fun `when nothing failed then the sync dot shows no error`() {
    assertFalse(MemosState(syncStatus = SyncStatus(pendingCount = 2)).hasSyncError)
  }

  @Test
  fun `when a server failure keeps earlier memos on screen then they are marked as the last loaded data`() {
    assertTrue(MemosState(memos = listOf(Memo(name = "memos/1", content = "x")), serverFailure = ServerFailure(503)).showsLastLoadedData)
  }

  @Test
  fun `when a server failure has no memos to keep then nothing is marked`() {
    assertFalse(MemosState(serverFailure = ServerFailure(503)).showsLastLoadedData)
  }

  @Test
  fun `when memos are shown without a failure then nothing is marked`() {
    assertFalse(MemosState(memos = listOf(Memo(name = "memos/1", content = "x"))).showsLastLoadedData)
  }
}
