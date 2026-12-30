package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.domain.model.DayMarks
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds

class SyncOperationApplierTest {
  private val stored = memo("memos/1", "old")
  private val storedToo = memo("memos/2", "old too")
  private val server = FakeMemosServer(stored, storedToo)
  private val queue = FakeSyncQueueRepository()
  private val cache = FakeMemoCache(server.memos.toList())
  private val withoutRetries = RetryConfig(maxRetries = 0)
  private val withRetries = RetryConfig(maxRetries = 3, initialDelay = 1.milliseconds, maxDelay = 10.milliseconds)
  private val create = SyncOperation(id = "op-create", type = SyncOperationType.CREATE, memoName = "memos/new", content = "new")
  private val update =
    SyncOperation(id = "op-update", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "edited", baseContent = "old")
  private val delete = SyncOperation(id = "op-delete", type = SyncOperationType.DELETE, memoName = "memos/2", baseContent = "old too")
  private val marks =
    SyncOperation(
      id = "op-marks",
      type = SyncOperationType.MARKS,
      memoName = "memos/day",
      content = DayMarks(DAY, mapOf("#habits/a" to true)).toContent(),
    )

  private suspend fun apply(
    vararg operations: SyncOperation,
    retryConfig: RetryConfig = withoutRetries,
    cache: MemoCache = this.cache,
    queue: SyncQueueRepository = this.queue,
    reloadServerMemos: suspend () -> List<Memo> = { server.memos.toList() },
  ): PassResult {
    operations.forEach { queue.addOperation(it) }
    val localStore = SyncLocalStore(cache, queue, LocalWrites(FakeLocalTransaction), generation = 0)
    return SyncOperationApplier(server, Credentials("https://memos.example.com", "test-token"), localStore, reloadServerMemos, retryConfig)
      .applyOperations(operations.toList(), server.memos.toList())
  }

  private fun statuses() = queue.operations.map { it.status }

  // ========== Requests ==========

  @Test
  fun `when an operation lacks what its type needs then it is SYNCED without a request and the cache stays`() =
    runTest {
      listOf(
        create.copy(content = null),
        create.copy(memoName = null),
        update.copy(content = null),
        update.copy(memoName = null),
        delete.copy(memoName = null),
        marks.copy(content = "unreadable"),
      ).forEach { operation ->
        queue.operations.clear()

        assertNull(apply(operation).failure, "$operation")

        assertEquals(emptyList(), server.triedWrites, "$operation")
        assertEquals(listOf(stored, storedToo), cache.readMemos(), "$operation")
        assertEquals(listOf(SyncOperationStatus.SYNCED), statuses(), "$operation")
      }
    }

  @Test
  fun `when marks cannot be read then the log names the operation`() =
    runTest {
      apply(marks.copy(id = "op-unreadable-marks", content = "unreadable"))

      val entry = Log.logs.first { "op-unreadable-marks" in it.message }
      assertEquals("Dropped marks that cannot be read: op-unreadable-marks", entry.message)
    }

  @Test
  fun `when an operation is sent then its status is IN_PROGRESS`() =
    runTest {
      val statusesDuringRequest = mutableListOf<SyncOperationStatus>()
      server.writeFailure = {
        statusesDuringRequest += statuses()
        null
      }

      apply(update)

      assertEquals(listOf(SyncOperationStatus.IN_PROGRESS), statusesDuringRequest)
      assertEquals(listOf(SyncOperationStatus.SYNCED), statuses())
    }

  @Test
  fun `when the server accepted the operation but it cannot be stored then it is not sent twice`() =
    runTest {
      val brokenCache =
        object : MemoCache by FakeMemoCache() {
          override suspend fun upsertMemo(memo: Memo): Unit = throw IllegalStateException("disk full")
        }

      val result = apply(create, retryConfig = withRetries, cache = brokenCache)

      assertEquals("disk full", result.failure?.message)
      assertEquals(listOf("CREATE new"), server.triedWrites)
      assertEquals(listOf(SyncOperationStatus.IN_PROGRESS), statuses())
    }

  // ========== Retries ==========

  @Test
  fun `when a retry succeeds then the operation is SYNCED`() =
    runTest {
      listOf(1, 3).forEach { failures ->
        queue.operations.clear()
        server.triedWrites.clear()
        server.memos.removeAll { it.name == "memos/new" }
        server.writeFailure = { if (server.triedWrites.size <= failures) RuntimeException("offline") else null }

        assertNull(apply(create, retryConfig = withRetries).failure)

        assertEquals(failures + 1, server.triedWrites.size)
        assertEquals(listOf(SyncOperationStatus.SYNCED), statuses())
      }
    }

  @Test
  fun `when every try fails then the failure is in the result, the operation is PENDING and the next one is not sent`() =
    runTest {
      listOf(withoutRetries to 1, withRetries to 4).forEach { (retryConfig, tries) ->
        queue.operations.clear()
        server.triedWrites.clear()
        server.writeFailure = { RuntimeException("offline") }

        val result = apply(create, update, retryConfig = retryConfig)

        assertEquals("offline", result.failure?.message)
        assertEquals(emptyList(), result.conflicts)
        assertEquals(List(tries) { "CREATE new" }, server.triedWrites)
        assertEquals(listOf(SyncOperationStatus.PENDING, SyncOperationStatus.PENDING), statuses())
      }
    }

  @Test
  fun `when the first operation cannot be judged then the result has no conflicts`() =
    runTest {
      val unreadableQueue =
        object : SyncQueueRepository by FakeSyncQueueRepository() {
          override suspend fun getAllOperations(): List<SyncOperation> = throw IllegalStateException("disk I/O error")
        }

      val result = apply(create, queue = unreadableQueue)

      assertNull(result.conflicts)
      assertEquals("disk I/O error", result.failure?.message)
    }

  // ========== Rejections ==========

  @Test
  fun `when server rejects the operation then status becomes FAILED`() =
    runTest {
      listOf(400, 403, 404, 413).forEach { assertStatusAfterHttpError(SyncOperationStatus.FAILED, update, it) }
      listOf(400, 403, 409, 413).forEach { assertStatusAfterHttpError(SyncOperationStatus.FAILED, create, it) }
      listOf(400, 403, 404, 413).forEach { assertStatusAfterHttpError(SyncOperationStatus.FAILED, delete, it) }
      listOf(400, 403, 409, 413).forEach { assertStatusAfterHttpError(SyncOperationStatus.FAILED, marks, it) }
    }

  @Test
  fun `when server cannot take the operation now then status becomes PENDING`() =
    runTest {
      listOf(create, update, delete, marks).forEach { operation ->
        listOf(302, 401, 408, 429, 500, 503).forEach { assertStatusAfterHttpError(SyncOperationStatus.PENDING, operation, it) }
      }
    }

  private suspend fun assertStatusAfterHttpError(
    expected: SyncOperationStatus,
    operation: SyncOperation,
    statusCode: Int,
  ) {
    queue.operations.clear()
    server.writeFailure = { MemosHttpException(statusCode) }

    val failure = assertIs<MemosHttpException>(apply(operation).failure, "$operation, HTTP $statusCode")

    assertEquals(statusCode, failure.statusCode)
    assertEquals(listOf(expected), statuses(), "$operation, HTTP $statusCode")
  }

  @Test
  fun `when marks are rejected then the day stays in the cache as the user sees it`() =
    runTest {
      val day = dailyMemo("b")
      val otherDay = marks.copy(id = "op-other-day", content = DayMarks(NEXT_DAY, mapOf("#habits/a" to true)).toContent())
      server.memos += day
      cache.upsertMemo(day)
      server.writeFailure = { MemosHttpException(400) }

      apply(marks)
      apply(otherDay)

      assertEquals(listOf(SyncOperationStatus.FAILED, SyncOperationStatus.FAILED), statuses())
      val texts = cache.readMemos().textsByName()
      assertEquals(dailyText("ba"), texts["memos/daily"])
      assertEquals(dailyText("a", NEXT_DAY), texts["memos/day"])
    }

  @Test
  fun `when marks that empty the day are rejected then its memo leaves the cache`() =
    runTest {
      val day = dailyMemo("a")
      server.memos += day
      cache.upsertMemo(day)
      server.writeFailure = { MemosHttpException(400) }

      apply(marks.copy(content = DayMarks(DAY, mapOf("#habits/a" to false)).toContent()))

      assertEquals(listOf("DELETE memos/daily"), server.triedWrites)
      assertEquals(listOf(SyncOperationStatus.FAILED), statuses())
      assertEquals(setOf("memos/1", "memos/2"), cache.readMemos().map { it.name }.toSet())
    }

  @Test
  fun `when the name of marks is taken and the server refuses the new list then they are PENDING, not rejected`() =
    runTest {
      server.archived += memo("memos/day", "archived")

      val result = apply(marks, reloadServerMemos = { throw MemosHttpException(403) })

      assertEquals(403, assertIs<MemosHttpException>(result.failure).statusCode)
      assertEquals(listOf(marks), queue.operations.toList())
    }

  @Test
  fun `when the server rejects the operation and the cache cannot be read then the failure of the request is in the result`() =
    runTest {
      val unreadableCache =
        object : MemoCache by FakeMemoCache() {
          override suspend fun readMemos(): List<Memo> = throw IllegalStateException("disk I/O error")
        }
      server.writeFailure = { MemosHttpException(400) }

      val failure = assertIs<MemosHttpException>(apply(update, cache = unreadableCache).failure)

      assertEquals(400, failure.statusCode)
      assertEquals(listOf("disk I/O error"), failure.suppressedExceptions.map { it.message })
    }

  @Test
  fun `when the request fails and the operation cannot be put back then the failure of the request is in the result`() =
    runTest {
      server.writeFailure = { MemosHttpException(503) }

      val failure =
        assertIs<MemosHttpException>(apply(update, queue = QueueWithoutWayBack(IllegalStateException("disk I/O error"))).failure)

      assertEquals(503, failure.statusCode)
      assertEquals(listOf("disk I/O error"), failure.suppressedExceptions.map { it.message })
    }

  // ========== Cancellation ==========

  @Test
  fun `when the sync is cancelled while the operation is put back then CancellationException propagates`() =
    runTest {
      server.writeFailure = { MemosHttpException(503) }

      assertFailsWith<CancellationException> { apply(update, queue = QueueWithoutWayBack(CancellationException("cancelled"))) }
    }

  @Test
  fun `when the request is cancelled then CancellationException propagates without a retry and without FAILED status`() =
    runTest {
      server.writeFailure = { CancellationException("cancelled") }

      assertFailsWith<CancellationException> { apply(create, retryConfig = withRetries) }

      assertEquals(listOf("CREATE new"), server.triedWrites)
      assertEquals(listOf(SyncOperationStatus.IN_PROGRESS), statuses())
    }

  private class QueueWithoutWayBack(
    private val failure: Exception,
  ) : SyncQueueRepository by FakeSyncQueueRepository() {
    override suspend fun updateStatus(
      id: String,
      status: SyncOperationStatus,
    ) {
      if (status == SyncOperationStatus.PENDING) throw failure
    }
  }
}
