package space.be1ski.vibits.feature.sync.domain.model

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DayMarksTest {
  private val dayMarks = DayMarks(LocalDate(2026, 12, 30), mapOf("#habits/a" to true, "#habits/\"зарядка\"" to false))
  private val stored = """{"date":"2026-12-30","marks":{"#habits/a":true,"#habits/\"зарядка\"":false}}"""

  @Test
  fun `when marks are stored then the text is the one that stays readable in later versions`() {
    assertEquals(stored, dayMarks.toContent())
  }

  @Test
  fun `when a MARKS operation has that text then its marks are read back`() {
    assertEquals(dayMarks, operation(SyncOperationType.MARKS, stored).dayMarks())
  }

  @Test
  fun `when the text of a MARKS operation cannot be read then it has no marks`() {
    listOf(
      null,
      "",
      "#habits/daily 2026-12-30\n\n#habits/a\n",
      """{"date":"2026-12-30"}""",
      """{"date":"2026-13-30","marks":{"#habits/a":true}}""",
      """{"date":"2026-12-30","marks":{"#habits/a":"maybe"}}""",
    ).forEach { content ->
      assertNull(operation(SyncOperationType.MARKS, content).dayMarks(), content)
    }
  }

  @Test
  fun `when a text change has the text of marks then it has no marks`() {
    listOf(SyncOperationType.CREATE, SyncOperationType.UPDATE, SyncOperationType.DELETE).forEach { type ->
      assertNull(operation(type, stored).dayMarks(), type.name)
    }
  }

  @Test
  fun `when an operation names days in its marks or its base or its new text then these are its days`() {
    val ofMarks = LocalDate(2026, 12, 30)
    val ofBase = LocalDate(2026, 12, 29)
    val ofText = LocalDate(2026, 12, 28)
    val base = "#habits/daily 2026-12-29\n"
    val text = "#habits/daily 2026-12-28\n"

    assertEquals(setOf(ofMarks), operation(SyncOperationType.MARKS, stored).days())
    assertEquals(setOf(ofBase), operation(SyncOperationType.DELETE, null).copy(baseContent = base).days())
    assertEquals(setOf(ofBase, ofText), operation(SyncOperationType.UPDATE, text).copy(baseContent = base).days())
    assertEquals(setOf(ofText), operation(SyncOperationType.CREATE, text).days())
    assertEquals(emptySet(), operation(SyncOperationType.UPDATE, "note").copy(baseContent = "note").days())
  }

  private fun operation(
    type: SyncOperationType,
    content: String?,
  ) = SyncOperation(id = "op", type = type, memoName = "memos/day", content = content)
}
