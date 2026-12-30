package space.be1ski.vibits.feature.sync.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class SyncModelsTest {
  private val refused = operation(SyncOperationType.CREATE, SyncOperationStatus.FAILED)

  // ========== SyncStatus Tests ==========

  @Test
  fun `SyncStatus hasPendingOperations returns true when pendingCount greater than zero`() {
    val status = SyncStatus(pendingCount = 5)
    assertTrue(status.hasPendingOperations)
  }

  @Test
  fun `SyncStatus hasPendingOperations returns false when pendingCount is zero`() {
    val status = SyncStatus(pendingCount = 0, refused = listOf(refused))
    assertFalse(status.hasPendingOperations)
  }

  @Test
  fun `SyncStatus is empty by default`() {
    val status = SyncStatus()
    assertEquals(0, status.pendingCount)
    assertEquals(emptyList(), status.refused)
  }

  // ========== SyncOperation Tests ==========

  @Test
  fun `SyncOperation default status is PENDING`() {
    val operation =
      SyncOperation(
        id = "op1",
        type = SyncOperationType.CREATE,
        memoName = "memos/1",
        content = "content",
      )
    assertEquals(SyncOperationStatus.PENDING, operation.status)
  }

  @Test
  fun `SyncOperation createdAt defaults to current time`() {
    val before =
      kotlin.time.Clock.System
        .now()
    val operation =
      SyncOperation(
        id = "op1",
        type = SyncOperationType.UPDATE,
        memoName = "memos/1",
        content = "content",
      )
    val after =
      kotlin.time.Clock.System
        .now()
    assertTrue(operation.createdAt in before..after)
  }

  @Test
  fun `SyncOperation with custom createdAt preserves time`() {
    val customTime = Instant.fromEpochMilliseconds(1704067200000) // 2024-01-01
    val operation =
      SyncOperation(
        id = "op1",
        type = SyncOperationType.DELETE,
        memoName = "memos/1",
        createdAt = customTime,
      )
    assertEquals(customTime, operation.createdAt)
  }

  @Test
  fun `when the server refused an operation then it is refused and still unsent`() {
    listOf(SyncOperationStatus.FAILED, SyncOperationStatus.TOO_LONG).forEach { status ->
      listOf(
        operation(SyncOperationType.CREATE, status),
        operation(SyncOperationType.MARKS, status),
        operation(SyncOperationType.UPDATE, status).copy(baseContent = ""),
        operation(SyncOperationType.DELETE, status).copy(baseContent = "base"),
      ).forEach { assertEquals(listOf(true, false, true), listOf(it.isRefused, it.isLeftover, it.isUnsent), "$it") }
    }
  }

  @Test
  fun `when an UPDATE or a DELETE without a base is refused then it is a leftover and not unsent`() {
    listOf(SyncOperationStatus.FAILED, SyncOperationStatus.TOO_LONG).forEach { status ->
      listOf(SyncOperationType.UPDATE, SyncOperationType.DELETE).forEach { type ->
        val leftover = operation(type, status)
        assertEquals(listOf(true, true, false), listOf(leftover.isRefused, leftover.isLeftover, leftover.isUnsent), "$leftover")
      }
    }
  }

  @Test
  fun `when an operation is not refused then only its status tells whether it is unsent`() {
    mapOf(
      SyncOperationStatus.PENDING to true,
      SyncOperationStatus.IN_PROGRESS to true,
      SyncOperationStatus.SYNCED to false,
    ).forEach { (status, isUnsent) ->
      SyncOperationType.entries.forEach { type ->
        val operation = operation(type, status)
        assertEquals(listOf(false, false, isUnsent), listOf(operation.isRefused, operation.isLeftover, operation.isUnsent), "$operation")
      }
    }
  }

  private fun operation(
    type: SyncOperationType,
    status: SyncOperationStatus,
  ) = SyncOperation(id = "op", type = type, memoName = "memos/1", content = "text", status = status)
}
