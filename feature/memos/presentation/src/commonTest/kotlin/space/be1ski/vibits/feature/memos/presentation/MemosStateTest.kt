package space.be1ski.vibits.feature.memos.presentation

import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MemosStateTest {
  private val loadFailure = ServerFailure(503, ServerFailure.Retry.LOAD)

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
    assertTrue(MemosState(serverFailure = loadFailure).hasSyncError)
  }

  @Test
  fun `when the queue has failed operations then the sync dot shows an error`() {
    assertTrue(MemosState(syncStatus = SyncStatus(refused = listOf(refusedCreate))).hasSyncError)
  }

  @Test
  fun `when nothing failed then the sync dot shows no error`() {
    assertFalse(MemosState(syncStatus = SyncStatus(pendingCount = 2)).hasSyncError)
  }

  @Test
  fun `when a server failure keeps memos from an earlier load then they are marked as the last loaded data`() {
    val state = MemosState(memos = listOf(Memo(name = "memos/1", content = "x")), initialDataLoaded = true, serverFailure = loadFailure)

    assertTrue(state.showsLastLoadedData)
  }

  @Test
  fun `when an earlier load returned no memos then a server failure still marks the last loaded data`() {
    assertTrue(MemosState(initialDataLoaded = true, serverFailure = loadFailure).showsLastLoadedData)
  }

  @Test
  fun `when a server failure comes before any successful load then nothing is marked`() {
    assertFalse(MemosState(serverFailure = loadFailure).showsLastLoadedData)
  }

  @Test
  fun `when memos are shown without a failure then nothing is marked`() {
    assertFalse(MemosState(memos = listOf(Memo(name = "memos/1", content = "x")), initialDataLoaded = true).showsLastLoadedData)
  }

  @Test
  fun `when a server load runs then a request is in flight`() {
    assertTrue(MemosState(remoteLoadsInFlight = 1).hasRequestInFlight)
  }

  @Test
  fun `when a sync runs then a request is in flight`() {
    assertTrue(MemosState(isSyncing = true).hasRequestInFlight)
  }

  @Test
  fun `when no load or sync runs then no request is in flight`() {
    assertFalse(MemosState().hasRequestInFlight)
  }

  @Test
  fun `when the first load failed and nothing runs then the first-load failure is shown`() {
    assertEquals(loadFailure, MemosState(serverFailure = loadFailure).firstLoadFailure)
  }

  @Test
  fun `when the first load has not failed then no first-load failure is shown`() {
    assertNull(MemosState().firstLoadFailure)
  }

  @Test
  fun `when the retried first load runs then the first-load failure stays`() {
    assertEquals(loadFailure, MemosState(serverFailure = loadFailure, remoteLoadsInFlight = 1).firstLoadFailure)
  }

  @Test
  fun `when the retried first-load sync runs then the first-load failure stays`() {
    assertEquals(loadFailure, MemosState(serverFailure = loadFailure, isSyncing = true).firstLoadFailure)
  }

  @Test
  fun `when a load failed after data was loaded then no first-load failure is shown`() {
    assertNull(MemosState(initialDataLoaded = true, serverFailure = loadFailure).firstLoadFailure)
  }
}
