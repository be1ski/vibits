package space.be1ski.vibits.feature.sync.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals

class UnsentInEffectTest {
  private val delete = operation("delete", SyncOperationType.DELETE)
  private val update = operation("update", SyncOperationType.UPDATE)

  @Test
  fun `when the memo of a DELETE has a later UPDATE then that DELETE is left out`() {
    val marks = operation("marks", SyncOperationType.MARKS)
    val deletedAgain = operation("again", SyncOperationType.DELETE)

    assertEquals(listOf(update), listOf(delete, update).unsentInEffect())
    assertEquals(listOf(marks, update, deletedAgain), listOf(delete, marks, update, deletedAgain).unsentInEffect())
  }

  @Test
  fun `when nothing takes a DELETE back then the unsent operations are as they were`() {
    listOf(
      listOf(update, delete),
      listOf(delete, update.copy(memoName = "memos/2")),
      listOf(delete, operation("marks", SyncOperationType.MARKS), operation("create", SyncOperationType.CREATE)),
      listOf(update, operation("later", SyncOperationType.UPDATE)),
    ).forEach { assertEquals(it, it.unsentInEffect()) }
  }

  @Test
  fun `when the later UPDATE was sent or rejected then it takes nothing back`() {
    listOf(SyncOperationStatus.SYNCED, SyncOperationStatus.FAILED).forEach { status ->
      assertEquals(listOf(delete), listOf(delete, update.copy(status = status)).unsentInEffect(), status.name)
    }
    val inProgress = update.copy(status = SyncOperationStatus.IN_PROGRESS)
    assertEquals(listOf(inProgress), listOf(delete, inProgress).unsentInEffect())
  }

  private fun operation(
    id: String,
    type: SyncOperationType,
  ) = SyncOperation(id = id, type = type, memoName = "memos/1", content = "text")
}
