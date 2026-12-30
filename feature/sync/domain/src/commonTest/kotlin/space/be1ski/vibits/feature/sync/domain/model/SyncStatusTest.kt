package space.be1ski.vibits.feature.sync.domain.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SyncStatusTest {
  private val refused = listOf(SyncOperation(id = "op", type = SyncOperationType.CREATE, status = SyncOperationStatus.TOO_LONG))

  @Test
  fun `when pendingCount is 0 then hasPendingOperations is false`() {
    val status = SyncStatus(pendingCount = 0)
    assertFalse(status.hasPendingOperations)
  }

  @Test
  fun `when pendingCount is greater than 0 then hasPendingOperations is true`() {
    val status = SyncStatus(pendingCount = 1)
    assertTrue(status.hasPendingOperations)
  }

  @Test
  fun `when nothing is refused then hasRefusedChanges is false`() {
    val status = SyncStatus(refused = emptyList())
    assertFalse(status.hasRefusedChanges)
  }

  @Test
  fun `when a change is refused then hasRefusedChanges is true`() {
    val status = SyncStatus(refused = refused)
    assertTrue(status.hasRefusedChanges)
  }

  @Test
  fun `when no pending and no refused then needsSync is false`() {
    val status = SyncStatus(pendingCount = 0, refused = emptyList())
    assertFalse(status.needsSync)
  }

  @Test
  fun `when has pending then needsSync is true`() {
    val status = SyncStatus(pendingCount = 1, refused = emptyList())
    assertTrue(status.needsSync)
  }

  @Test
  fun `when has refused then needsSync is true`() {
    val status = SyncStatus(pendingCount = 0, refused = refused)
    assertTrue(status.needsSync)
  }

  @Test
  fun `when has both pending and refused then needsSync is true`() {
    val status = SyncStatus(pendingCount = 2, refused = refused)
    assertTrue(status.needsSync)
  }
}
