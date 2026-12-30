package space.be1ski.vibits.feature.sync.domain.usecase

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.sync.domain.model.DayMarks
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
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
  fun `when the updated memo has no create time then it still has none`() {
    val view = ApplyUnsentOperationsUseCase(listOf(stored.copy(createTime = null)), listOf(update("Edited", july)))

    assertEquals(listOf(Memo(name = "memos/1", content = "Edited", createTime = null, updateTime = july)), view)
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
  fun `when operations were sent or are leftovers then only the unsent one counts`() {
    val view =
      ApplyUnsentOperationsUseCase(
        listOf(stored, neighbour),
        listOf(
          update("Pending", july),
          update("Leftover", august).copy(status = SyncOperationStatus.FAILED),
          update("Sent", september).copy(status = SyncOperationStatus.SYNCED),
          delete(july, name = "memos/2").copy(status = SyncOperationStatus.TOO_LONG),
        ),
      )

    assertEquals(setOf(stored.copy(content = "Pending", updateTime = july), neighbour), view.toSet())
  }

  @Test
  fun `when operations are refused then they count in queue order like the others`() {
    val view =
      ApplyUnsentOperationsUseCase(
        listOf(stored, neighbour, day),
        listOf(
          update("Refused", july).copy(baseContent = "Stored", status = SyncOperationStatus.FAILED),
          create("memos/new", "Too long", july).copy(status = SyncOperationStatus.TOO_LONG),
          delete(july, name = "memos/2").copy(baseContent = "Neighbour", status = SyncOperationStatus.FAILED),
          marks(july, "#habits/b" to true).copy(status = SyncOperationStatus.FAILED),
          update("Corrected", august).copy(baseContent = "Refused"),
        ),
      )

    assertEquals(
      setOf(
        stored.copy(content = "Corrected", updateTime = august),
        Memo(name = "memos/new", content = "Too long", createTime = july, updateTime = july),
        day.copy(content = "${day.content}#habits/b\n", updateTime = july),
      ),
      view.toSet(),
    )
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

  // ========== Marks ==========

  private val day = Memo(name = "memos/day", content = "#habits/daily 2026-12-30\n\n#habits/a\n", createTime = june, updateTime = june)

  @Test
  fun `when marks are unsent and the day has a memo of another name then that memo has them`() {
    val view = ApplyUnsentOperationsUseCase(listOf(day, neighbour), listOf(marks(july, "#habits/b" to true, "#habits/a" to false)))

    assertEquals(listOf(day.copy(content = "#habits/daily 2026-12-30\n\n#habits/b\n", updateTime = july), neighbour), view)
  }

  @Test
  fun `when marks are unsent and the day has no memo then there is one with the name and the time of the operation`() {
    val view = ApplyUnsentOperationsUseCase(listOf(neighbour), listOf(marks(july, "#habits/a" to true, name = "memos/marks")))

    val created = Memo(name = "memos/marks", content = "#habits/daily 2026-12-30\n\n#habits/a\n", createTime = july, updateTime = july)
    assertEquals(listOf(neighbour, created), view)
  }

  @Test
  fun `when unsent marks clear the last mark then the memo of the day goes`() {
    assertEquals(listOf(neighbour), ApplyUnsentOperationsUseCase(listOf(day, neighbour), listOf(marks(july, "#habits/a" to false))))
  }

  @Test
  fun `when marks stand before and after an UPDATE of the text then only the later ones are added to its text`() {
    val operations =
      listOf(
        marks(july, "#habits/b" to true),
        update("#habits/daily 2026-12-30\n\nedited\n", august, name = "memos/day"),
        marks(september, "#habits/c" to true),
      )

    val view = ApplyUnsentOperationsUseCase(listOf(day), operations)

    assertEquals(listOf(day.copy(content = "#habits/daily 2026-12-30\n\nedited\n#habits/c\n", updateTime = september)), view)
  }

  @Test
  fun `when marks stand before and after a DELETE of the day then a new memo has only the later ones`() {
    val operations =
      listOf(
        marks(july, "#habits/b" to true, name = "memos/first"),
        delete(august, name = "memos/day"),
        marks(september, "#habits/c" to true, name = "memos/second"),
      )

    val view = ApplyUnsentOperationsUseCase(listOf(day), operations)

    val created =
      Memo(name = "memos/second", content = "#habits/daily 2026-12-30\n\n#habits/c\n", createTime = september, updateTime = september)
    assertEquals(listOf(created), view)
  }

  @Test
  fun `when a DELETE is taken back by an edit of its memo then marks between them stay with that memo`() {
    val older = day.copy(name = "memos/deleted", createTime = june - 1.hours)
    val operations =
      listOf(
        delete(july, name = older.name),
        marks(august, "#habits/c" to true),
        update("Edited", september, name = older.name),
      )

    val view = ApplyUnsentOperationsUseCase(listOf(older, day), operations)

    assertEquals(setOf(older.copy(content = "Edited", updateTime = september), day), view.toSet())
  }

  @Test
  fun `when marks created the day and its text is edited then the memo keeps the time of the marks`() {
    val operations =
      listOf(
        marks(july, "#habits/a" to true, name = "memos/marks"),
        update("#habits/daily 2026-12-30\n\nedited\n", august, name = "memos/marks"),
      )

    val view = ApplyUnsentOperationsUseCase(emptyList(), operations)

    val edited = Memo(name = "memos/marks", content = "#habits/daily 2026-12-30\n\nedited\n", createTime = july, updateTime = august)
    assertEquals(listOf(edited), view)
  }

  @Test
  fun `when marks cannot be read, have no name or were sent then they change nothing`() {
    val operations =
      listOf(
        operation(SyncOperationType.MARKS, name = "memos/marks", content = "not marks", createdAt = july),
        operation(SyncOperationType.MARKS, name = "memos/marks", content = null, createdAt = july),
        marks(july, "#habits/b" to true, name = null),
        marks(july, "#habits/b" to true).copy(status = SyncOperationStatus.SYNCED),
      )

    assertEquals(listOf(day), ApplyUnsentOperationsUseCase(listOf(day), operations))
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

  private fun marks(
    createdAt: Instant,
    vararg marks: Pair<HabitTag, IsSelected>,
    name: String? = "memos/marks",
  ) = operation(SyncOperationType.MARKS, name, DayMarks(LocalDate(2026, 12, 30), marks.toMap()).toContent(), createdAt)

  private fun operation(
    type: SyncOperationType,
    name: String?,
    content: String?,
    createdAt: Instant,
  ) = SyncOperation(id = "op", type = type, memoName = name, content = content, createdAt = createdAt)
}
