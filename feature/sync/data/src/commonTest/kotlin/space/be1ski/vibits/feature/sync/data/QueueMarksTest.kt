package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.domain.model.DayMarks
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.dayMarks
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class QueueMarksTest {
  private val june = Instant.parse("2026-06-01T08:00:00Z")
  private val july = Instant.parse("2026-07-01T08:00:00Z")
  private val date = LocalDate(2026, 12, 30)
  private val a = "#habits/a"
  private val b = "#habits/b"
  private val stored = Memo(name = "memos/day", content = day("$a\n"), createTime = june, updateTime = june)
  private val cache = FakeMemoCache(listOf(stored))
  private val queue = FakeSyncQueueRepository()
  private val repository = OfflineFirstMemosRepository(cache, queue, LocalWrites(FakeLocalTransaction))

  // ========== The operation and what the screen gets ==========

  @Test
  fun `when the day has a memo then only one MARKS with a name of its own is queued and the memo is updated in the view`() =
    runTest {
      val results = queueMarks(date, mapOf(b to true))

      val operation = queue.operations.single()
      assertEquals(SyncOperationType.MARKS, operation.type)
      assertEquals(DayMarks(date, mapOf(b to true)), operation.dayMarks())
      assertTrue(NEW_MEMO_NAME.matches(operation.memoName.orEmpty()), operation.memoName)
      assertNull(operation.baseContent)
      assertEquals(listOf(stored), cache.readMemos())
      val updated = stored.copy(content = day("$a\n$b\n"), updateTime = operation.createdAt)
      assertEquals(listOf<SaveDailyMemoResult>(SaveDailyMemoResult.Updated(updated)), results)
      assertEquals(listOf(updated), repository.getCachedMemos())
    }

  @Test
  fun `when the day has no memo then the memo of the view has the name of the operation`() =
    runTest {
      val results = queueMarks(LocalDate(2026, 12, 31), mapOf(a to true))

      val operation = queue.operations.single()
      val created =
        Memo(
          name = operation.memoName.orEmpty(),
          content = "#habits/daily 2026-12-31\n\n$a\n",
          createTime = operation.createdAt,
          updateTime = operation.createdAt,
        )
      assertEquals(listOf<SaveDailyMemoResult>(SaveDailyMemoResult.Created(created)), results)
      assertEquals(listOf(stored, created), repository.getCachedMemos())
    }

  @Test
  fun `when the last mark is cleared then the memo of the day is deleted in the view`() =
    runTest {
      assertEquals(listOf<SaveDailyMemoResult>(SaveDailyMemoResult.Deleted("memos/day")), queueMarks(date, mapOf(a to false)))

      assertEquals(emptyList(), repository.getCachedMemos())
    }

  @Test
  fun `when the view has the marks already then nothing is queued and the result is empty`() =
    runTest {
      val newDay = LocalDate(2026, 12, 31)
      listOf(
        date to mapOf(a to true),
        date to mapOf(b to false),
        date to mapOf(a to true, b to false),
        newDay to mapOf(a to false),
        newDay to mapOf("#habits/" to true),
      ).forEach { (day, marks) ->
        assertEquals(emptyList(), repository.queueMarks(day, marks, isDeleteConfirmed = false), "$day $marks")
        assertEquals(emptyList(), queue.operations.toList(), "$day $marks")
      }
    }

  @Test
  fun `when the view has only some of the marks already then only the others are queued`() =
    runTest {
      assertEquals(listOf<SaveDailyMemoResult>(SaveDailyMemoResult.Deleted("memos/day")), queueMarks(date, mapOf(a to false, b to false)))

      assertEquals(listOf<DayMarks?>(DayMarks(date, mapOf(a to false))), queue.operations.map { it.dayMarks() })
    }

  @Test
  fun `when neither the cache nor the queue keeps anything then the result still has the marks`() =
    runTest {
      val web = OfflineFirstMemosRepository(CacheWithoutStorage, QueueWithoutStorage, LocalWrites(FakeLocalTransaction))

      val results = web.queueMarks(date, mapOf(a to true), isDeleteConfirmed = true)

      assertEquals(day("$a\n"), assertIs<SaveDailyMemoResult.Created>(results.single()).memo.content)
    }

  // ========== The question before a delete ==========

  @Test
  fun `when a memo of the day would go then nothing is queued before the user has agreed`() =
    runTest {
      val question = listOf<SaveDailyMemoResult>(SaveDailyMemoResult.DeleteNotConfirmed)
      val waiting = marks("op-1", mapOf(b to true))
      listOf(
        emptyList<SyncOperation>() to mapOf(a to false),
        listOf(waiting) to mapOf(a to false, b to false),
        listOf(marks("op-1", mapOf(a to false, b to true))) to mapOf(b to false),
      ).forEach { (operations, cleared) ->
        queue.operations.clear()
        queue.operations += operations
        val shown = repository.getCachedMemos()

        assertEquals(question, repository.queueMarks(date, cleared, isDeleteConfirmed = false))
        assertEquals(operations, queue.operations.toList())
        assertEquals(shown, repository.getCachedMemos())

        assertEquals(listOf<SaveDailyMemoResult>(SaveDailyMemoResult.Deleted("memos/day")), queueMarks(date, cleared))
        assertEquals(1, queue.operations.size)
      }
    }

  @Test
  fun `when no memo of the day would go then there is no question`() =
    runTest {
      val withText = stored.copy(content = day("$a\nknee hurts\n"))
      val second = stored.copy(name = "memos/second", createTime = july)
      listOf(listOf(withText), listOf(stored, second)).forEach { memos ->
        queue.operations.clear()
        val repository = OfflineFirstMemosRepository(FakeMemoCache(memos), queue, LocalWrites(FakeLocalTransaction))

        val results = repository.queueMarks(date, mapOf(a to false), isDeleteConfirmed = false)

        assertEquals(repository.getCachedMemos().map { SaveDailyMemoResult.Updated(it) }, results)
        assertEquals(1, queue.operations.size)
      }
    }

  // ========== Marks that wait take the new ones in ==========

  @Test
  fun `when marks of the day wait then they take the new ones in and keep their ID, name, time and place`() =
    runTest {
      val waiting = marks("op-1", mapOf(a to false, b to true))
      val otherMemo = operation("op-2", SyncOperationType.UPDATE, "memos/note", "edited", base = "note")
      val otherDay = marks("op-3", mapOf(a to true), LocalDate(2026, 12, 29))
      val otherDayText = operation("op-4", SyncOperationType.DELETE, "memos/29", content = null, base = "#habits/daily 2026-12-29\n\n$a\n")
      queue.operations += listOf(waiting, otherMemo, otherDay, otherDayText)

      val results = queueMarks(date, mapOf(a to true, "#habits/c" to true))

      val merged = waiting.copy(content = DayMarks(date, mapOf(a to true, b to true, "#habits/c" to true)).toContent())
      assertEquals(listOf(merged, otherMemo, otherDay, otherDayText), queue.operations.toList())
      val updated = stored.copy(content = day("$a\n$b\n#habits/c\n"), updateTime = july)
      assertEquals(listOf<SaveDailyMemoResult>(SaveDailyMemoResult.Updated(updated)), results)
    }

  @Test
  fun `when a mark is set and cleared before a sync then the one operation says off`() =
    runTest {
      queueMarks(date, mapOf(b to true))
      val results = queueMarks(date, mapOf(b to false))

      assertEquals(listOf<DayMarks?>(DayMarks(date, mapOf(b to false))), queue.operations.map { it.dayMarks() })
      assertEquals(day("$a\n"), assertIs<SaveDailyMemoResult.Updated>(results.single()).memo.content)
      assertEquals(listOf(stored), repository.getCachedMemos())
    }

  @Test
  fun `when the first mark of a new day is set and cleared then the card goes and the operation stays`() =
    runTest {
      val newDay = LocalDate(2026, 12, 31)
      queueMarks(newDay, mapOf(a to true))

      val results = queueMarks(newDay, mapOf(a to false))

      val operation = queue.operations.single()
      assertEquals(listOf<SaveDailyMemoResult>(SaveDailyMemoResult.Deleted(operation.memoName.orEmpty())), results)
      assertEquals(DayMarks(newDay, mapOf(a to false)), operation.dayMarks())
      assertEquals(listOf(stored), repository.getCachedMemos())
    }

  // ========== Marks that wait do not take the new ones in ==========

  @Test
  fun `when the last unsent operation of the day is not waiting marks then a new operation is queued behind it`() =
    runTest {
      val waiting = marks("op-1", mapOf(b to true))
      val note = "note"
      val dayText = day("edited\n")
      mapOf(
        "marks being sent" to listOf(waiting.copy(status = SyncOperationStatus.IN_PROGRESS)),
        "rejected marks" to listOf(waiting.copy(status = SyncOperationStatus.FAILED)),
        "sent marks" to listOf(waiting.copy(status = SyncOperationStatus.SYNCED)),
        "marks being sent behind waiting ones" to listOf(waiting, waiting.copy(id = "op-2", status = SyncOperationStatus.IN_PROGRESS)),
        "an edit of the day" to listOf(waiting, operation("op-2", SyncOperationType.UPDATE, "memos/day", dayText, stored.content)),
        "an edit being sent" to
          listOf(
            waiting,
            operation("op-2", SyncOperationType.UPDATE, "memos/day", dayText, stored.content)
              .copy(status = SyncOperationStatus.IN_PROGRESS),
          ),
        "an edit that makes a note the memo of the day" to
          listOf(waiting, operation("op-2", SyncOperationType.UPDATE, "memos/note", dayText, note)),
        "an edit that makes the memo of the day a note" to
          listOf(waiting, operation("op-2", SyncOperationType.UPDATE, "memos/day", note, stored.content)),
        "an edit of an older app version" to
          listOf(
            waiting,
            operation("op-2", SyncOperationType.UPDATE, "memos/day", dayText, base = null),
          ),
        "a delete of the day" to
          listOf(waiting, operation("op-2", SyncOperationType.DELETE, "memos/day", content = null, base = stored.content)),
        "a new memo of the day" to listOf(waiting, operation("op-2", SyncOperationType.CREATE, "memos/new", dayText, base = null)),
        "no operation" to emptyList(),
      ).forEach { (description, operations) ->
        queue.operations.clear()
        queue.operations += operations

        queueMarks(date, mapOf("#habits/c" to true))

        assertEquals(operations, queue.operations.dropLast(1), description)
        assertEquals(DayMarks(date, mapOf("#habits/c" to true)), queue.operations.last().dayMarks(), description)
      }
    }

  @Test
  fun `when a load moved a memo to the day while its editor was open then new marks go behind the save or delete of that editor`() =
    runTest {
      val waiting = marks("op-1", mapOf(b to true))
      val opened = "#habits/daily 2026-12-29\n\n$a\n"
      listOf(
        operation("op-2", SyncOperationType.UPDATE, "memos/day", "$opened$b\n", base = opened),
        operation("op-2", SyncOperationType.DELETE, "memos/day", content = null, base = opened),
      ).forEach { change ->
        queue.operations.clear()
        queue.operations += listOf(waiting, change)

        val results = queueMarks(date, mapOf("#habits/c" to true))

        assertEquals(listOf(waiting, change), queue.operations.dropLast(1), "${change.type}")
        assertEquals(DayMarks(date, mapOf("#habits/c" to true)), queue.operations.last().dayMarks(), "${change.type}")
        assertEquals(day("#habits/c\n"), assertIs<SaveDailyMemoResult.Created>(results.single()).memo.content, "${change.type}")
      }
    }

  @Test
  fun `when marks wait before and behind an edit of the day then the last ones take the new ones in`() =
    runTest {
      val first = marks("op-1", mapOf(b to true))
      val edit = operation("op-2", SyncOperationType.UPDATE, "memos/day", day("edited\n"), stored.content)
      val second = marks("op-3", mapOf(b to true))
      queue.operations += listOf(first, edit, second)

      queueMarks(date, mapOf(b to false))

      assertEquals(listOf(first, edit, second.copy(content = DayMarks(date, mapOf(b to false)).toContent())), queue.operations.toList())
    }

  private suspend fun queueMarks(
    date: LocalDate,
    marks: Map<String, Boolean>,
  ) = repository.queueMarks(date, marks, isDeleteConfirmed = true)

  private fun marks(
    id: String,
    marks: Map<String, Boolean>,
    date: LocalDate = this.date,
  ) = operation(id, SyncOperationType.MARKS, "memos/$id", DayMarks(date, marks).toContent(), base = null)

  private fun operation(
    id: String,
    type: SyncOperationType,
    name: String,
    content: String?,
    base: String?,
  ) = SyncOperation(id = id, type = type, memoName = name, content = content, baseContent = base, createdAt = july)

  private fun day(body: String) = "#habits/daily 2026-12-30\n\n$body"
}
