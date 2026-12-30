package space.be1ski.vibits.feature.sync.domain.usecase

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.DailyMemoChange
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.sync.domain.model.DayMarks
import space.be1ski.vibits.feature.sync.domain.model.Judgement
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val NAME = "memos/1"
private val WRITTEN_AT = Instant.parse("2026-12-30T10:00:00Z")

class JudgeOperationUseCaseTest {
  private val day = LocalDate(2026, 12, 30)
  private val nextDay = LocalDate(2026, 12, 31)

  // ========== CREATE ==========

  private val create = operation(SyncOperationType.CREATE, "text")

  @Test
  fun `when the server has the name of a CREATE then it is done, whatever its text is`() {
    assertEquals(Judgement.Done, judge(create, server = listOf(memo("text"))))
    assertEquals(Judgement.Done, judge(create, server = listOf(memo("another text"))))
    assertEquals(Judgement.Done, judge(create, wasTried = true, server = listOf(memo("text"))))
  }

  @Test
  fun `when a new memo ends deleted then its CREATE is done unless a try may have arrived`() {
    val edited = listOf(update("text", "edited"), delete("edited"))

    assertEquals(Judgement.Done, judge(create, later = listOf(delete("text"))))
    assertEquals(Judgement.Done, judge(create, later = edited))
    assertEquals(Judgement.Send(DailyMemoChange.Create("text")), judge(create, wasTried = true, later = edited))
  }

  @Test
  fun `when a new memo does not end deleted then its CREATE is sent`() {
    val sent = Judgement.Send(DailyMemoChange.Create("text"))

    assertEquals(sent, judge(create))
    assertEquals(sent, judge(create, later = listOf(delete("text"), update("text", "edited"))))
    assertEquals(sent, judge(create, later = listOf(delete("text").copy(memoName = "memos/2"))))
    assertEquals(sent, judge(create, server = listOf(memo("text").copy(name = "memos/2"))))
  }

  @Test
  fun `when a new day ends deleted then its CREATE is sent only if marks of a day that it names stand before that DELETE`() {
    val day = create.copy(content = daily("a"))
    val sent = Judgement.Send(DailyMemoChange.Create(daily("a")))
    val marks = marks("#habits/b" to true)
    val delete = delete(daily("ab"))
    val moved = listOf(update(daily("ab"), daily("ab", nextDay)), delete(daily("ab", nextDay)))

    assertEquals(sent, judge(day, later = listOf(marks, delete)))
    assertEquals(sent, judge(day, later = listOf(marks) + moved))
    assertEquals(Judgement.Send(DailyMemoChange.Create("text")), judge(create, later = listOf(update("text", daily("a")), marks, delete)))
    assertEquals(sent, judge(day, later = listOf(delete, update(daily("a"), daily("ab")), marks, delete)))

    assertEquals(Judgement.Done, judge(day, later = listOf(delete, marks)))
    assertEquals(Judgement.Done, judge(day, later = listOf(delete(daily("b")).copy(memoName = "memos/2"), delete)))
    assertEquals(Judgement.Done, judge(day.copy(content = daily("a", nextDay)), later = listOf(marks, delete(daily("a", nextDay)))))
    assertEquals(Judgement.Done, judge(create, later = listOf(marks, delete("text"))))
  }

  // ========== UPDATE ==========

  @Test
  fun `when the server has the new text then an UPDATE is done`() {
    assertEquals(Judgement.Done, judge(update("old", "new"), server = listOf(memo("new"))))
  }

  @Test
  fun `when the server has the base then an UPDATE is sent`() {
    val sent = Judgement.Send(DailyMemoChange.Update(NAME, "new"))

    assertEquals(sent, judge(update("old", "new"), server = listOf(memo("old"))))
    assertEquals(sent, judge(update("old", "new"), later = listOf(delete("new")), server = listOf(memo("old"))))
  }

  @Test
  fun `when the server has a third text then an UPDATE is a conflict, also when the memo ends deleted`() {
    assertEquals(Judgement.Conflict, judge(update("old", "new"), server = listOf(memo("theirs"))))
    assertEquals(Judgement.Conflict, judge(update("old", "new"), later = listOf(delete("new")), server = listOf(memo("theirs"))))
  }

  @Test
  fun `when the server lacks the memo then an UPDATE is done if the memo ends deleted, otherwise a conflict`() {
    val restored = listOf(delete("new"), update("new", "newer"))

    assertEquals(Judgement.Done, judge(update("old", "new"), later = listOf(update("new", "newer"), delete("newer"))))
    assertEquals(Judgement.Conflict, judge(update("old", "new")))
    assertEquals(Judgement.Conflict, judge(update("old", "new"), later = restored))
  }

  // ========== DELETE ==========

  @Test
  fun `when the memo is edited after a DELETE then the DELETE is withdrawn, whatever the server has`() {
    val later = listOf(update("old", "new"), delete("new"))

    listOf(emptyList(), listOf(memo("old")), listOf(memo("theirs"))).forEach { server ->
      assertEquals(Judgement.Withdrawn, judge(delete("old"), later = later, server = server))
    }
  }

  @Test
  fun `when the server lacks the memo then a DELETE is done`() {
    assertEquals(Judgement.Done, judge(delete("old")))
    assertEquals(Judgement.Done, judge(delete("old"), later = listOf(update("old", "new").copy(memoName = "memos/2"))))
    assertEquals(Judgement.Done, judge(delete(daily("a")), server = listOf(memo(daily("a")).copy(name = "memos/2"))))
  }

  @Test
  fun `when the server has the memo then a DELETE is sent for the base and a conflict for another text`() {
    assertEquals(Judgement.Send(DailyMemoChange.Delete(NAME)), judge(delete("old"), server = listOf(memo("old"))))
    assertEquals(Judgement.Conflict, judge(delete("old"), server = listOf(memo("theirs"))))
  }

  // ========== Operations of older versions, without a base ==========

  @Test
  fun `when a change without a base meets a newer memo then it is a conflict`() {
    val newer = memo("theirs").copy(updateTime = WRITTEN_AT + 1.seconds)

    assertEquals(Judgement.Conflict, judge(update(null, "new"), server = listOf(newer)))
    assertEquals(Judgement.Conflict, judge(delete(null), server = listOf(newer)))
  }

  @Test
  fun `when a change without a base meets a memo that is not newer then it is sent`() {
    listOf(WRITTEN_AT, WRITTEN_AT - 1.seconds, null).forEach { updateTime ->
      val server = listOf(memo("theirs").copy(updateTime = updateTime))
      assertEquals(Judgement.Send(DailyMemoChange.Update(NAME, "new")), judge(update(null, "new"), server = server))
      assertEquals(Judgement.Send(DailyMemoChange.Delete(NAME)), judge(delete(null), server = server))
    }
  }

  @Test
  fun `when a change without a base meets its own text or no memo then the other lines decide`() {
    val newer = memo("new").copy(updateTime = WRITTEN_AT + 1.seconds)

    assertEquals(Judgement.Done, judge(update(null, "new"), server = listOf(newer)))
    assertEquals(Judgement.Conflict, judge(update(null, "new")))
    assertEquals(Judgement.Done, judge(update(null, "new"), later = listOf(delete(null))))
    assertEquals(Judgement.Done, judge(delete(null)))
    assertEquals(Judgement.Withdrawn, judge(delete(null), later = listOf(update(null, "new")), server = listOf(newer)))
  }

  // ========== MARKS ==========

  @Test
  fun `when the server has the marks already then MARKS are done`() {
    assertEquals(Judgement.Done, judge(marks("#habits/a" to true, "#habits/b" to false), server = listOf(memo(daily("a")))))
    assertEquals(Judgement.Done, judge(marks("#habits/a" to false)))
  }

  @Test
  fun `when the day of the server has other marks then MARKS are a change of its memo under the name it has there`() {
    val server = listOf(memo(daily("a")))

    assertEquals(Judgement.Send(DailyMemoChange.Update(NAME, daily("ab"))), judge(marks("#habits/b" to true), server = server))
    assertEquals(Judgement.Send(DailyMemoChange.Delete(NAME)), judge(marks("#habits/a" to false), server = server))
  }

  @Test
  fun `when the server has no memo of the date then MARKS make one`() {
    assertEquals(
      Judgement.Send(DailyMemoChange.Create(daily("a"))),
      judge(marks("#habits/a" to true), server = listOf(memo(daily("b", nextDay)))),
    )
  }

  @Test
  fun `when the memo of the marks is deleted later then MARKS are sent all the same`() {
    val marks = marks("#habits/a" to true)
    val otherMemo = listOf(memo(daily("b")).copy(name = "memos/2"))

    listOf(delete(daily("a")).copy(memoName = marks.memoName), delete(daily("a"))).forEach { later ->
      assertEquals(Judgement.Send(DailyMemoChange.Create(daily("a"))), judge(marks, later = listOf(later)))
      assertEquals(
        Judgement.Send(DailyMemoChange.Update("memos/2", daily("ba"))),
        judge(marks, later = listOf(later), server = otherMemo),
      )
    }
  }

  // ========== Operations that lack what their type needs ==========

  @Test
  fun `when an operation lacks its name, its text or readable marks then it is done`() {
    val server = listOf(memo("old"))
    val incomplete =
      SyncOperationType.entries.map { operation(it, "text").copy(memoName = null) } +
        listOf(create.copy(content = null), update("old", "new").copy(content = null), operation(SyncOperationType.MARKS, "not marks"))

    incomplete.forEach { assertEquals(Judgement.Done, judge(it, server = server), it.toString()) }
  }

  private fun judge(
    operation: SyncOperation,
    wasTried: Boolean = false,
    later: List<SyncOperation> = emptyList(),
    server: List<Memo> = emptyList(),
  ): Judgement = JudgeOperationUseCase(operation, wasTried, later, server)

  private fun update(
    base: String?,
    content: String,
  ) = operation(SyncOperationType.UPDATE, content).copy(baseContent = base)

  private fun delete(base: String?) = operation(SyncOperationType.DELETE, null).copy(baseContent = base)

  private fun marks(vararg marks: Pair<String, Boolean>) =
    operation(SyncOperationType.MARKS, DayMarks(day, marks.toMap()).toContent()).copy(memoName = "memos/reserve")

  private fun operation(
    type: SyncOperationType,
    content: String?,
  ) = SyncOperation(id = "op-$type", type = type, memoName = NAME, content = content, createdAt = WRITTEN_AT)

  private fun memo(content: String) = Memo(name = NAME, content = content, createTime = WRITTEN_AT, updateTime = WRITTEN_AT)

  private fun daily(
    marks: String,
    date: LocalDate = day,
  ) = "#habits/daily $date\n\n" + marks.toList().joinToString("") { "#habits/$it\n" }
}
