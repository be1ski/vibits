package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.memos.domain.repository.MemosPage
import space.be1ski.vibits.feature.memos.domain.repository.MemosRemoteSource
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

class SyncOperationApplierTest {
  private val credentials = Credentials(baseUrl = "https://memos.example.com", token = "test-token")

  private fun createApplier(
    remoteSource: FakeMemosRemoteSource = FakeMemosRemoteSource(),
    cache: MemoCache = FakeMemoCache(),
  ): Triple<SyncOperationApplier, FakeSyncQueueRepository, FakeMemosRemoteSource> =
    createApplierWithRetry(RetryConfig(maxRetries = 0), remoteSource, cache)

  private fun createApplierWithRetry(
    retryConfig: RetryConfig,
    remoteSource: FakeMemosRemoteSource = FakeMemosRemoteSource(),
    cache: MemoCache = FakeMemoCache(),
  ): Triple<SyncOperationApplier, FakeSyncQueueRepository, FakeMemosRemoteSource> {
    val fakeQueue = FakeSyncQueueRepository()
    val localStore = SyncLocalStore(cache, fakeQueue, LocalWrites(FakeLocalTransaction), generation = 0)
    val applier = SyncOperationApplier(remoteSource, credentials, fakeQueue, localStore, retryConfig)
    return Triple(applier, fakeQueue, remoteSource)
  }

  // ========== CREATE Operation Tests ==========

  @Test
  fun `when applyOperations with CREATE then calls createMemo`() =
    runTest {
      val (applier, fakeQueue, remoteSource) = createApplier()
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.CREATE,
          memoName = "local_123_456",
          content = "new content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      applier.applyOperations(listOf(operation))

      assertEquals(1, remoteSource.createCalls)
    }

  @Test
  fun `when CREATE operation succeeds then status becomes SYNCED`() =
    runTest {
      val (applier, fakeQueue, _) = createApplier()
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.CREATE,
          memoName = "local_123_456",
          content = "new content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      applier.applyOperations(listOf(operation))

      assertEquals(SyncOperationStatus.SYNCED, fakeQueue.operations.single().status)
    }

  @Test
  fun `when CREATE operation has null content then skips and marks as SYNCED`() =
    runTest {
      val (applier, fakeQueue, remoteSource) = createApplier()
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.CREATE,
          memoName = "local_123_456",
          content = null,
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      applier.applyOperations(listOf(operation))

      assertEquals(0, remoteSource.createCalls)
      assertEquals(SyncOperationStatus.SYNCED, fakeQueue.operations.single().status)
    }

  @Test
  fun `when CREATE operation has no name then it is sent and the server memo is stored`() =
    runTest {
      val cache = FakeMemoCache()
      val (applier, fakeQueue, _) = createApplier(cache = cache)
      val operation = SyncOperation(id = "op-1", type = SyncOperationType.CREATE, memoName = null, content = "new content")
      fakeQueue.operations.add(operation)

      applier.applyOperations(listOf(operation))

      assertEquals(listOf(Memo(name = "memos/created-1", content = "new content")), cache.readMemos())
      assertEquals(SyncOperationStatus.SYNCED, fakeQueue.operations.single().status)
    }

  // ========== UPDATE Operation Tests ==========

  @Test
  fun `when applyOperations with UPDATE then calls updateMemo`() =
    runTest {
      val (applier, fakeQueue, remoteSource) = createApplier()
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.UPDATE,
          memoName = "memos/1",
          content = "updated content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      applier.applyOperations(listOf(operation))

      assertEquals(1, remoteSource.updateCalls)
    }

  @Test
  fun `when UPDATE operation succeeds then status becomes SYNCED`() =
    runTest {
      val (applier, fakeQueue, _) = createApplier()
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.UPDATE,
          memoName = "memos/1",
          content = "updated content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      applier.applyOperations(listOf(operation))

      assertEquals(SyncOperationStatus.SYNCED, fakeQueue.operations.single().status)
    }

  @Test
  fun `when UPDATE operation has null name then skips and marks as SYNCED`() =
    runTest {
      val (applier, fakeQueue, remoteSource) = createApplier()
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.UPDATE,
          memoName = null,
          content = "updated content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      applier.applyOperations(listOf(operation))

      assertEquals(0, remoteSource.updateCalls)
      assertEquals(SyncOperationStatus.SYNCED, fakeQueue.operations.single().status)
    }

  @Test
  fun `when UPDATE operation has null content then skips and marks as SYNCED`() =
    runTest {
      val (applier, fakeQueue, remoteSource) = createApplier()
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.UPDATE,
          memoName = "memos/1",
          content = null,
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      applier.applyOperations(listOf(operation))

      assertEquals(0, remoteSource.updateCalls)
      assertEquals(SyncOperationStatus.SYNCED, fakeQueue.operations.single().status)
    }

  @Test
  fun `when UPDATE operation has temp name then skips update`() =
    runTest {
      val (applier, fakeQueue, remoteSource) = createApplier()
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.UPDATE,
          memoName = "local_123456_789",
          content = "updated content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      applier.applyOperations(listOf(operation))

      assertEquals(0, remoteSource.updateCalls)
      assertEquals(SyncOperationStatus.SYNCED, fakeQueue.operations.single().status)
    }

  @Test
  fun `when an operation is skipped then the cache stays as it is`() =
    runTest {
      listOf(
        SyncOperation(id = "op-1", type = SyncOperationType.CREATE, memoName = "local_1", content = null),
        SyncOperation(id = "op-1", type = SyncOperationType.UPDATE, memoName = "local_1", content = "updated content"),
        SyncOperation(id = "op-1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = null),
      ).forEach { operation ->
        val cachedMemos = listOf(Memo(name = "local_1", content = "temporary"), Memo(name = "memos/1", content = "stored"))
        val cache = FakeMemoCache(cachedMemos)
        val (applier, fakeQueue, _) = createApplier(cache = cache)
        fakeQueue.operations.add(operation)

        applier.applyOperations(listOf(operation))

        assertEquals(cachedMemos, cache.readMemos(), "$operation")
        assertEquals(SyncOperationStatus.SYNCED, fakeQueue.operations.single().status, "$operation")
      }
    }

  // ========== DELETE Operation Tests ==========

  @Test
  fun `when applyOperations with DELETE then calls deleteMemo`() =
    runTest {
      val (applier, fakeQueue, remoteSource) = createApplier()
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.DELETE,
          memoName = "memos/1",
          content = null,
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      applier.applyOperations(listOf(operation))

      assertEquals(1, remoteSource.deleteCalls)
    }

  @Test
  fun `when DELETE operation succeeds then status becomes SYNCED`() =
    runTest {
      val (applier, fakeQueue, _) = createApplier()
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.DELETE,
          memoName = "memos/1",
          content = null,
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      applier.applyOperations(listOf(operation))

      assertEquals(SyncOperationStatus.SYNCED, fakeQueue.operations.single().status)
    }

  @Test
  fun `when DELETE operation has null name then skips and marks as SYNCED`() =
    runTest {
      val (applier, fakeQueue, remoteSource) = createApplier()
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.DELETE,
          memoName = null,
          content = null,
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      applier.applyOperations(listOf(operation))

      assertEquals(0, remoteSource.deleteCalls)
      assertEquals(SyncOperationStatus.SYNCED, fakeQueue.operations.single().status)
    }

  // ========== Error Handling Tests ==========

  @Test
  fun `when operation fails then status becomes PENDING and exception is rethrown`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(shouldFail = true)
      val (applier, fakeQueue, _) = createApplier(remoteSource)
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.CREATE,
          memoName = "local_123_456",
          content = "content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      var exceptionThrown = false
      try {
        applier.applyOperations(listOf(operation))
      } catch (e: Exception) {
        exceptionThrown = true
      }

      assertTrue(exceptionThrown)
      assertEquals(SyncOperationStatus.PENDING, fakeQueue.operations.single().status)
    }

  @Test
  fun `when applyOperations with multiple operations then processes all in order`() =
    runTest {
      val (applier, fakeQueue, remoteSource) = createApplier()
      val operations =
        listOf(
          SyncOperation(
            id = "op-1",
            type = SyncOperationType.CREATE,
            memoName = "local_1",
            content = "content 1",
            createdAt = Clock.System.now(),
            status = SyncOperationStatus.PENDING,
          ),
          SyncOperation(
            id = "op-2",
            type = SyncOperationType.UPDATE,
            memoName = "memos/1",
            content = "content 2",
            createdAt = Clock.System.now(),
            status = SyncOperationStatus.PENDING,
          ),
          SyncOperation(
            id = "op-3",
            type = SyncOperationType.DELETE,
            memoName = "memos/2",
            content = null,
            createdAt = Clock.System.now(),
            status = SyncOperationStatus.PENDING,
          ),
        )
      operations.forEach { fakeQueue.operations.add(it) }

      applier.applyOperations(operations)

      assertEquals(1, remoteSource.createCalls)
      assertEquals(1, remoteSource.updateCalls)
      assertEquals(1, remoteSource.deleteCalls)
    }

  @Test
  fun `when an operation is sent then its status is IN_PROGRESS`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource()
      val (applier, fakeQueue, _) = createApplier(remoteSource)
      val operation = SyncOperation(id = "op-1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "content")
      fakeQueue.operations.add(operation)
      var statusDuringRequest: SyncOperationStatus? = null
      remoteSource.beforeRequest = { statusDuringRequest = fakeQueue.operations.single().status }

      applier.applyOperations(listOf(operation))

      assertEquals(SyncOperationStatus.IN_PROGRESS, statusDuringRequest)
      assertEquals(SyncOperationStatus.SYNCED, fakeQueue.operations.single().status)
    }

  @Test
  fun `when the server accepted the operation but it cannot be stored then it is not sent twice`() =
    runTest {
      val brokenCache =
        object : MemoCache by FakeMemoCache() {
          override suspend fun upsertMemo(memo: Memo): Unit = throw IllegalStateException("disk full")
        }
      val retryConfig = RetryConfig(maxRetries = 3, initialDelay = 1.milliseconds, maxDelay = 10.milliseconds)
      val (applier, fakeQueue, remoteSource) = createApplierWithRetry(retryConfig, cache = brokenCache)
      val operation = SyncOperation(id = "op-1", type = SyncOperationType.CREATE, memoName = "local_1", content = "content")
      fakeQueue.operations.add(operation)

      val failure = assertFailsWith<IllegalStateException> { applier.applyOperations(listOf(operation)) }

      assertEquals("disk full", failure.message)
      assertEquals(1, remoteSource.createCalls)
      assertEquals(SyncOperationStatus.IN_PROGRESS, fakeQueue.operations.single().status)
    }

  // ========== Retry Tests ==========

  @Test
  fun `when operation fails and retries succeed then status becomes SYNCED`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(failUntilCall = 2)
      val retryConfig = RetryConfig(maxRetries = 2, initialDelay = 1.milliseconds, maxDelay = 10.milliseconds)
      val (applier, fakeQueue, _) = createApplierWithRetry(retryConfig, remoteSource)
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.CREATE,
          memoName = "local_123_456",
          content = "content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      applier.applyOperations(listOf(operation))

      assertEquals(2, remoteSource.createCalls)
      assertEquals(SyncOperationStatus.SYNCED, fakeQueue.operations.single().status)
    }

  @Test
  fun `when operation fails all retries then status becomes PENDING`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(shouldFail = true)
      val retryConfig = RetryConfig(maxRetries = 2, initialDelay = 1.milliseconds, maxDelay = 10.milliseconds)
      val (applier, fakeQueue, _) = createApplierWithRetry(retryConfig, remoteSource)
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.CREATE,
          memoName = "local_123_456",
          content = "content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      var exceptionThrown = false
      try {
        applier.applyOperations(listOf(operation))
      } catch (e: Exception) {
        exceptionThrown = true
      }

      assertTrue(exceptionThrown)
      assertEquals(3, remoteSource.createCalls) // Initial + 2 retries
      assertEquals(SyncOperationStatus.PENDING, fakeQueue.operations.single().status)
    }

  @Test
  fun `when operation succeeds on third retry then makes expected number of calls`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(failUntilCall = 3)
      val retryConfig = RetryConfig(maxRetries = 3, initialDelay = 1.milliseconds, maxDelay = 10.milliseconds)
      val (applier, fakeQueue, _) = createApplierWithRetry(retryConfig, remoteSource)
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.CREATE,
          memoName = "local_123_456",
          content = "content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      applier.applyOperations(listOf(operation))

      assertEquals(3, remoteSource.createCalls)
      assertEquals(SyncOperationStatus.SYNCED, fakeQueue.operations.single().status)
    }

  @Test
  fun `when retry config has zero retries then fails immediately without retry`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(shouldFail = true)
      val retryConfig = RetryConfig(maxRetries = 0, initialDelay = 1.milliseconds, maxDelay = 10.milliseconds)
      val (applier, fakeQueue, _) = createApplierWithRetry(retryConfig, remoteSource)
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.CREATE,
          memoName = "local_123_456",
          content = "content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      var exceptionThrown = false
      try {
        applier.applyOperations(listOf(operation))
      } catch (e: Exception) {
        exceptionThrown = true
      }

      assertTrue(exceptionThrown)
      assertEquals(1, remoteSource.createCalls)
      assertEquals(SyncOperationStatus.PENDING, fakeQueue.operations.single().status)
    }

  @Test
  fun `when server rejects the operation then status becomes FAILED`() =
    runTest {
      listOf(400, 403, 404, 413).forEach { statusCode ->
        assertEquals(SyncOperationStatus.FAILED, statusAfterHttpError(statusCode), "HTTP $statusCode")
      }
    }

  @Test
  fun `when server cannot take the operation now then status becomes PENDING`() =
    runTest {
      listOf(302, 401, 408, 429, 500, 503).forEach { statusCode ->
        assertEquals(SyncOperationStatus.PENDING, statusAfterHttpError(statusCode), "HTTP $statusCode")
      }
    }

  private suspend fun statusAfterHttpError(statusCode: Int): SyncOperationStatus? {
    val (applier, fakeQueue, _) = createApplier(FakeMemosRemoteSource(exceptionToThrow = MemosHttpException(statusCode)))
    val operation = SyncOperation(id = "op-1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "content")
    fakeQueue.operations.add(operation)

    assertFailsWith<MemosHttpException> { applier.applyOperations(listOf(operation)) }

    return fakeQueue.operations.single().status
  }

  @Test
  fun `when the server rejects the operation and the cache cannot be read then the failure of the request is thrown`() =
    runTest {
      val unreadableCache =
        object : MemoCache by FakeMemoCache() {
          override suspend fun readMemos(): List<Memo> = throw IllegalStateException("disk I/O error")
        }

      val failure = assertFailsWith<MemosHttpException> { applyUpdateAnswered(400, unreadableCache, FakeSyncQueueRepository()) }

      assertEquals(400, failure.statusCode)
      assertEquals(listOf("disk I/O error"), failure.suppressedExceptions.map { it.message })
    }

  @Test
  fun `when the request fails and the operation cannot be put back then the failure of the request is thrown`() =
    runTest {
      val failure =
        assertFailsWith<MemosHttpException> {
          applyUpdateAnswered(503, FakeMemoCache(), QueueWithoutWayBack(IllegalStateException("disk I/O error")))
        }

      assertEquals(503, failure.statusCode)
      assertEquals(listOf("disk I/O error"), failure.suppressedExceptions.map { it.message })
    }

  @Test
  fun `when the sync is cancelled while the operation is put back then CancellationException propagates`() =
    runTest {
      assertFailsWith<CancellationException> {
        applyUpdateAnswered(503, FakeMemoCache(), QueueWithoutWayBack(CancellationException("cancelled")))
      }
    }

  private suspend fun applyUpdateAnswered(
    statusCode: Int,
    cache: MemoCache,
    queue: SyncQueueRepository,
  ) {
    val operation = SyncOperation(id = "op-1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "content")
    queue.addOperation(operation)
    SyncOperationApplier(
      memosRemoteSource = FakeMemosRemoteSource(exceptionToThrow = MemosHttpException(statusCode)),
      credentials = credentials,
      syncQueue = queue,
      localStore = SyncLocalStore(cache, queue, LocalWrites(FakeLocalTransaction), generation = 0),
      retryConfig = RetryConfig(maxRetries = 0),
    ).applyOperations(listOf(operation))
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

  // ========== Cancellation Tests ==========

  @Test
  fun `when operation cancelled then CancellationException propagates without FAILED status`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(exceptionToThrow = CancellationException("cancelled"))
      val retryConfig = RetryConfig(maxRetries = 3, initialDelay = 1.milliseconds, maxDelay = 10.milliseconds)
      val (applier, fakeQueue, _) = createApplierWithRetry(retryConfig, remoteSource)
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.CREATE,
          memoName = "local_123_456",
          content = "content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      fakeQueue.operations.add(operation)

      assertFailsWith<CancellationException> {
        applier.applyOperations(listOf(operation))
      }

      // Should not be marked as FAILED — cancellation exits immediately
      assertEquals(SyncOperationStatus.IN_PROGRESS, fakeQueue.operations.single().status)
      // Only one attempt — no retries on cancellation
      assertEquals(1, remoteSource.createCalls)
    }

  // ========== Helper Classes ==========

  private class FakeMemosRemoteSource(
    private val shouldFail: Boolean = false,
    private val failUntilCall: Int = 0,
    private val exceptionToThrow: Exception? = null,
  ) : MemosRemoteSource {
    var createCalls = 0
      private set
    var updateCalls = 0
      private set
    var deleteCalls = 0
      private set
    private var totalCalls = 0
    var beforeRequest: () -> Unit = {}

    private fun checkFail() {
      beforeRequest()
      totalCalls++
      exceptionToThrow?.let { throw it }
      if (shouldFail || totalCalls < failUntilCall) {
        throw RuntimeException("Remote source error")
      }
    }

    override suspend fun listMemos(
      credentials: Credentials,
      pageSize: Int,
      pageToken: String?,
    ): MemosPage = MemosPage(memos = emptyList(), nextPageToken = null)

    override suspend fun createMemo(
      credentials: Credentials,
      content: String,
    ): Memo {
      createCalls++
      checkFail()
      return Memo(name = "memos/created-1", content = content)
    }

    override suspend fun updateMemo(
      credentials: Credentials,
      name: String,
      content: String,
    ): Memo {
      updateCalls++
      checkFail()
      return Memo(name = name, content = content)
    }

    override suspend fun deleteMemo(
      credentials: Credentials,
      name: String,
    ) {
      deleteCalls++
      checkFail()
    }
  }
}
