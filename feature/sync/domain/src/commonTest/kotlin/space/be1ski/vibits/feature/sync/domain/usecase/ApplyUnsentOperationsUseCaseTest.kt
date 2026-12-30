package space.be1ski.vibits.feature.sync.domain.usecase

import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class ApplyUnsentOperationsUseCaseTest {
  private val june = Instant.parse("2026-06-01T08:00:00Z")
  private val july = Instant.parse("2026-07-01T08:00:00Z")
  private val august = Instant.parse("2026-08-01T08:00:00Z")
  private val september = Instant.parse("2026-09-01T08:00:00Z")
  private val stored = Memo(name = "memos/1", content = "Stored", createTime = june, updateTime = june)
  private val neighbour = Memo(name = "memos/2", content = "Neighbour", createTime = june, updateTime = june)

  @Test
  fun `when a CREATE is unsent then its memo is added with the time of the operation`() {
    val view = ApplyUnsentOperationsUseCase(listOf(neighbour), listOf(create("memos/new", "New", july)))

    assertEquals(
      setOf(neighbour, Memo(name = "memos/new", content = "New", createTime = july, updateTime = july)),
      view.toSet(),
    )
  }

  @Test
  fun `when an UPDATE is unsent then the memo has its text and update time and keeps the create time`() {
    val view = ApplyUnsentOperationsUseCase(listOf(stored, neighbour), listOf(update("Edited", july)))

    assertEquals(setOf(stored.copy(content = "Edited", updateTime = july), neighbour), view.toSet())
  }

  @Test
  fun `when the updated memo has no create time then it gets the time of the operation`() {
    val view = ApplyUnsentOperationsUseCase(listOf(stored.copy(createTime = null)), listOf(update("Edited", july)))

    assertEquals(listOf(Memo(name = "memos/1", content = "Edited", createTime = july, updateTime = july)), view)
  }

  @Test
  fun `when a memo has two UPDATEs then the last in the queue wins although its clock is older`() {
    val view = ApplyUnsentOperationsUseCase(listOf(stored), listOf(update("First", september), update("Last", july)))

    assertEquals(listOf(stored.copy(content = "Last", updateTime = july)), view)
  }

  @Test
  fun `when a new memo has an UPDATE after its CREATE then it has the last text and the create time of the CREATE`() {
    val view =
      ApplyUnsentOperationsUseCase(
        emptyList(),
        listOf(create("memos/new", "First", july), update("Last", august, name = "memos/new")),
      )

    assertEquals(listOf(Memo(name = "memos/new", content = "Last", createTime = july, updateTime = august)), view)
  }

  @Test
  fun `when a DELETE is unsent then its memo is removed`() {
    assertEquals(listOf(neighbour), ApplyUnsentOperationsUseCase(listOf(stored, neighbour), listOf(delete(july))))
  }

  @Test
  fun `when the deleted memo is not in the list then nothing changes`() {
    assertEquals(listOf(neighbour), ApplyUnsentOperationsUseCase(listOf(neighbour), listOf(delete(july))))
  }

  @Test
  fun `when an UPDATE is followed by a DELETE then the memo is removed`() {
    assertEquals(emptyList(), ApplyUnsentOperationsUseCase(listOf(stored), listOf(update("Edited", july), delete(august))))
  }

  @Test
  fun `when a DELETE is followed by an UPDATE then the memo has the new text and its old create time`() {
    val view = ApplyUnsentOperationsUseCase(listOf(stored), listOf(delete(july), update("Edited", august)))

    assertEquals(listOf(stored.copy(content = "Edited", updateTime = august)), view)
  }

  @Test
  fun `when a DELETE stands between two UPDATEs of an unknown memo then the create time is that of the first`() {
    val view =
      ApplyUnsentOperationsUseCase(emptyList(), listOf(update("First", july), delete(august), update("Last", september)))

    assertEquals(listOf(Memo(name = "memos/1", content = "Last", createTime = july, updateTime = september)), view)
  }

  @Test
  fun `when operations are IN_PROGRESS then they count as unsent`() {
    val view =
      ApplyUnsentOperationsUseCase(
        listOf(stored, neighbour),
        listOf(
          update("Edited", july).copy(status = SyncOperationStatus.IN_PROGRESS),
          delete(july, name = "memos/2").copy(status = SyncOperationStatus.IN_PROGRESS),
        ),
      )

    assertEquals(listOf(stored.copy(content = "Edited", updateTime = july)), view)
  }

  @Test
  fun `when operations are FAILED or SYNCED then only the unsent one counts`() {
    val view =
      ApplyUnsentOperationsUseCase(
        listOf(stored, neighbour),
        listOf(
          update("Pending", july),
          update("Rejected", august).copy(status = SyncOperationStatus.FAILED),
          update("Sent", september).copy(status = SyncOperationStatus.SYNCED),
          delete(july, name = "memos/2").copy(status = SyncOperationStatus.FAILED),
        ),
      )

    assertEquals(setOf(stored.copy(content = "Pending", updateTime = july), neighbour), view.toSet())
  }

  @Test
  fun `when an operation has no name or an UPDATE has no text then the operation before it counts`() {
    val view =
      ApplyUnsentOperationsUseCase(
        listOf(stored),
        listOf(
          update("Edited", july),
          operation(SyncOperationType.UPDATE, name = "memos/1", content = null, createdAt = august),
          operation(SyncOperationType.CREATE, name = null, content = "Nameless", createdAt = august),
          operation(SyncOperationType.DELETE, name = null, content = null, createdAt = august),
        ),
      )

    assertEquals(listOf(stored.copy(content = "Edited", updateTime = july)), view)
  }

  @Test
  fun `when a name is in the list twice then only the last memo is left`() {
    val view = ApplyUnsentOperationsUseCase(listOf(stored, neighbour, stored.copy(content = "Shifted page")), emptyList())

    assertEquals(setOf(neighbour, stored.copy(content = "Shifted page")), view.toSet())
    assertEquals(2, view.size)
  }

  private fun create(
    name: String,
    content: String,
    createdAt: Instant,
  ) = operation(SyncOperationType.CREATE, name, content, createdAt)

  private fun update(
    content: String,
    createdAt: Instant,
    name: String = "memos/1",
  ) = operation(SyncOperationType.UPDATE, name, content, createdAt)

  private fun delete(
    createdAt: Instant,
    name: String = "memos/1",
  ) = operation(SyncOperationType.DELETE, name, null, createdAt)

  private fun operation(
    type: SyncOperationType,
    name: String?,
    content: String?,
    createdAt: Instant,
  ) = SyncOperation(id = "op", type = type, memoName = name, content = content, createdAt = createdAt)
}
