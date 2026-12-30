package space.be1ski.vibits.feature.sync.domain.usecase

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.sync.domain.model.DayMarks
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import kotlin.test.Test
import kotlin.test.assertEquals

private const val NAME = "memos/1"

class ContinuedRefusalsTest {
  private val monday = LocalDate(2026, 12, 28)
  private val tuesday = LocalDate(2026, 12, 29)
  private val wednesday = LocalDate(2026, 12, 30)
  private val create = refused("create", SyncOperationType.CREATE, "first", base = null)
  private val edit = refused("edit", SyncOperationType.UPDATE, "second", base = "first")
  private val correction = change("correction", SyncOperationType.UPDATE, "third", base = "second")

  @Test
  fun `when a change was made on a refused text then its list has the refused operation and those that one was made on`() {
    assertEquals(listOf(edit), listOf(edit, correction).before(correction))
    assertEquals(listOf(create, edit), listOf(create, edit, correction).before(correction))
    assertEquals(listOf(create), listOf(create, correction.copy(baseContent = "first")).before(correction.copy(baseContent = "first")))
  }

  @Test
  fun `when the refused text is too long or the change is a DELETE then the list is the same`() {
    val delete = change("delete", SyncOperationType.DELETE, content = null, base = "second")
    val tooLong = edit.copy(status = SyncOperationStatus.TOO_LONG)

    assertEquals(listOf(create, tooLong), listOf(create, tooLong, delete).before(delete))
  }

  @Test
  fun `when a change was made on another text or on a text that only waits then its list is empty`() {
    val onAnotherText = correction.copy(baseContent = "another text")
    assertEquals(emptyList(), listOf(create, edit, onAnotherText).before(onAnotherText))
    assertEquals(emptyList(), listOf(edit.copy(status = SyncOperationStatus.PENDING), correction).before(correction))
    assertEquals(emptyList(), listOf(edit.copy(memoName = "memos/2"), correction).before(correction))
    assertEquals(emptyList(), listOf(correction, edit).before(correction))
  }

  @Test
  fun `when a change is not among the unsent ones any more then its list is empty`() {
    assertEquals(emptyList(), listOf(create, edit).before(correction))
  }

  @Test
  fun `when an operation has no base then its list is empty`() {
    val delete = refused("delete", SyncOperationType.DELETE, content = null, base = "first")
    val note = change("note", SyncOperationType.CREATE, "text", base = null)
    val marks = marks("marks", monday)

    assertEquals(emptyList(), listOf(delete, note).before(note))
    assertEquals(emptyList(), listOf(delete, marks).before(marks))
  }

  @Test
  fun `when another change of the memo stands in between then the list is empty`() {
    listOf(
      change("other", SyncOperationType.UPDATE, "other text", base = "first"),
      change("other", SyncOperationType.DELETE, content = null, base = "second"),
      refused("other", SyncOperationType.DELETE, content = null, base = "second"),
    ).forEach { other ->
      assertEquals(emptyList(), listOf(edit, other, correction).before(correction), "$other")
      assertEquals(emptyList(), listOf(create, other, edit, correction).before(correction), "$other")
    }
  }

  @Test
  fun `when an operation that concerns a day of a refused edit stands in between then the list is empty`() {
    val move = refused("move", SyncOperationType.UPDATE, daily(tuesday), base = daily(monday))
    val sameDay = refused("same day", SyncOperationType.UPDATE, daily(tuesday) + "2", base = daily(tuesday))
    val moved = change("moved", SyncOperationType.UPDATE, daily(tuesday) + "3", base = daily(tuesday) + "2")
    val movedDirectly = moved.copy(baseContent = daily(tuesday))
    listOf(
      marks("other", monday),
      marks("other", tuesday),
      change("other", SyncOperationType.CREATE, daily(monday), base = null).copy(memoName = "memos/2"),
      change("other", SyncOperationType.UPDATE, "note", base = daily(tuesday)).copy(memoName = "memos/2"),
      change("other", SyncOperationType.DELETE, content = null, base = daily(monday)).copy(memoName = "memos/2"),
    ).forEach { other ->
      assertEquals(emptyList(), listOf(move, other, movedDirectly).before(movedDirectly), "$other")
      assertEquals(emptyList(), listOf(move, other, sameDay, moved).before(moved), "$other")
      assertEquals(emptyList(), listOf(move, sameDay, other, moved).before(moved), "$other")
    }
  }

  @Test
  fun `when nothing that concerns the refused edits stands in between then the list counts`() {
    val move = refused("move", SyncOperationType.UPDATE, daily(tuesday), base = daily(monday))
    val moved = change("moved", SyncOperationType.UPDATE, daily(wednesday), base = daily(tuesday))
    val others =
      listOf(
        marks("marks", wednesday),
        change("note", SyncOperationType.UPDATE, "note", base = "old note").copy(memoName = "memos/2"),
        refused("refused", SyncOperationType.CREATE, "note", base = null).copy(memoName = "memos/3"),
      )

    assertEquals(listOf(move), (listOf(move) + others + moved).before(moved))
    assertEquals(listOf(move), listOf(marks("in front", monday), move, moved, marks("behind", tuesday)).before(moved))
  }

  private fun List<SyncOperation>.before(change: SyncOperation) = continuedRefusals(change, this)

  private fun refused(
    id: String,
    type: SyncOperationType,
    content: String?,
    base: String?,
  ) = change(id, type, content, base).copy(status = SyncOperationStatus.FAILED)

  private fun marks(
    id: String,
    date: LocalDate,
  ) = change(id, SyncOperationType.MARKS, DayMarks(date, mapOf("#habits/a" to true)).toContent(), base = null).copy(memoName = "memos/$id")

  private fun change(
    id: String,
    type: SyncOperationType,
    content: String?,
    base: String?,
  ) = SyncOperation(id = id, type = type, memoName = NAME, content = content, baseContent = base)

  private fun daily(date: LocalDate) = "#habits/daily $date\n\n"
}
