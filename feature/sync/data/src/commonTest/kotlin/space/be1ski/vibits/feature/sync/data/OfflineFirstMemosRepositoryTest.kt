package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class OfflineFirstMemosRepositoryTest {
  private val june = Instant.parse("2026-06-01T08:00:00Z")
  private val july = Instant.parse("2026-07-01T08:00:00Z")
  private val stored = Memo(name = "memos/1", content = "Stored", createTime = june, updateTime = june)
  private val queue = FakeSyncQueueRepository()

  private fun repository(
    cache: MemoCache = FakeMemoCache(),
    queue: SyncQueueRepository = this.queue,
  ) = OfflineFirstMemosRepository(cache, queue, LocalWrites(FakeLocalTransaction))

  // ========== Local changes ==========

  @Test
  fun `when createMemoLocally then only queues a CREATE and the view shows the memo`() =
    runTest {
      val cache = FakeMemoCache()
      val repository = repository(cache)

      val memo = repository.createMemoLocally("Test content")

      assertTrue(memo.name.startsWith("local_"))
      assertEquals("Test content", memo.content)
      assertNotNull(memo.createTime)
      assertNotNull(memo.updateTime)
      val operation = queue.operations.single()
      assertEquals(SyncOperationType.CREATE, operation.type)
      assertEquals(memo.name, operation.memoName)
      assertEquals("Test content", operation.content)
      assertEquals(emptyList(), cache.readMemos())
      assertEquals(listOf(memo), repository.getCachedMemos())
    }

  @Test
  fun `when updateMemoLocally then only queues an UPDATE and the view shows the new text`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val repository = repository(cache)

      val memo = repository.updateMemoLocally("memos/1", "Updated content")

      assertEquals("memos/1", memo.name)
      assertEquals("Updated content", memo.content)
      assertEquals(june, memo.createTime)
      val operation = queue.operations.single()
      assertEquals(SyncOperationType.UPDATE, operation.type)
      assertEquals("memos/1", operation.memoName)
      assertEquals("Updated content", operation.content)
      assertEquals(operation.createdAt, memo.updateTime)
      assertEquals(listOf(stored), cache.readMemos())
      assertEquals(listOf(memo), repository.getCachedMemos())
    }

  @Test
  fun `when deleteMemoLocally with server memo then only queues a DELETE and the view has no memo`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val repository = repository(cache)

      repository.deleteMemoLocally("memos/1")

      val operation = queue.operations.single()
      assertEquals(SyncOperationType.DELETE, operation.type)
      assertEquals("memos/1", operation.memoName)
      assertEquals(listOf(stored), cache.readMemos())
      assertEquals(emptyList(), repository.getCachedMemos())
    }

  @Test
  fun `when deleteMemoLocally with temp memo then deletes its cached row without queuing`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored, Memo(name = "local_123456_78901", content = "Content")))

      repository(cache).deleteMemoLocally("local_123456_78901")

      assertEquals(listOf(stored), cache.readMemos())
      assertEquals(emptyList(), queue.operations.toList())
    }

  @Test
  fun `when deleteMemoLocally with temp memo then removes pending CREATE operation`() =
    runTest {
      val repository = repository()
      val memo = repository.createMemoLocally("Content")

      repository.deleteMemoLocally(memo.name)

      assertEquals(emptyList(), queue.operations.toList())
      assertEquals(emptyList(), repository.getCachedMemos())
    }

  @Test
  fun `when deleteMemoLocally with temp memo then keeps pending operations of other memos`() =
    runTest {
      val repository = repository()
      val otherCreate = operation("op-1", SyncOperationType.CREATE, "local_other", "Other new memo")
      val otherUpdate = operation("op-2", SyncOperationType.UPDATE, "memos/other", "Other edit")
      queue.operations.addAll(listOf(otherCreate, otherUpdate))
      val memo = repository.createMemoLocally("Content")

      repository.deleteMemoLocally(memo.name)

      assertEquals(listOf(otherCreate, otherUpdate), queue.operations.toList())
    }

  @Test
  fun `when updateMemoLocally with temp memo then coalesces into pending CREATE`() =
    runTest {
      val repository = repository()
      val memo = repository.createMemoLocally("Original content")

      val updated = repository.updateMemoLocally(memo.name, "Updated content")

      val operation = queue.operations.single()
      assertEquals(SyncOperationType.CREATE, operation.type)
      assertEquals("Updated content", operation.content)
      assertEquals("Updated content", updated.content)
      assertEquals(listOf(updated), repository.getCachedMemos())
    }

  @Test
  fun `when updateMemoLocally with temp memo then finds correct CREATE among multiple operations`() =
    runTest {
      val repository = repository()
      queue.operations +=
        listOf(
          operation("other-1", SyncOperationType.UPDATE, "memos/other", "other"),
          operation("other-2", SyncOperationType.CREATE, "local_different_name", "different"),
        )
      val memo = repository.createMemoLocally("Original content")

      repository.updateMemoLocally(memo.name, "Updated content")

      assertEquals(listOf("other", "different", "Updated content"), queue.operations.map { it.content })
    }

  @Test
  fun `when updateMemoLocally with non-existing memo then uses current time for createTime`() =
    runTest {
      val memo = repository().updateMemoLocally("memos/new", "Content")

      assertNotNull(memo.createTime)
      assertEquals(memo.createTime, memo.updateTime)
      assertEquals(SyncOperationType.UPDATE, queue.operations.single().type)
    }

  @Test
  fun `when updateMemoLocally with existing memo among others then finds correct one`() =
    runTest {
      val cache = FakeMemoCache(listOf(Memo("memos/other1", "Other 1"), stored, Memo("memos/other2", "Other 2")))

      val memo = repository(cache).updateMemoLocally("memos/1", "Updated")

      assertEquals(june, memo.createTime)
      assertEquals("Updated", memo.content)
    }

  @Test
  fun `when updateMemoLocally with temp memo while its CREATE is sent then queues an UPDATE`() =
    runTest {
      val repository = repository()
      val memo = repository.createMemoLocally("Original content")
      queue.updateStatus(queue.operations.single().id, SyncOperationStatus.IN_PROGRESS)

      val updated = repository.updateMemoLocally(memo.name, "Updated content")

      assertEquals(
        listOf(SyncOperationType.CREATE to "Original content", SyncOperationType.UPDATE to "Updated content"),
        queue.operations.map { it.type to it.content },
      )
      assertEquals(memo.name, queue.operations.last().memoName)
      assertEquals(listOf(updated), repository.getCachedMemos())
    }

  @Test
  fun `when the CREATE of a temp memo refuses the new text then it is queued as an UPDATE`() =
    runTest {
      val refusingQueue =
        object : SyncQueueRepository by queue {
          override suspend fun updateContent(
            id: String,
            content: String,
          ): Boolean = false
        }
      val repository = repository(queue = refusingQueue)
      val memo = repository.createMemoLocally("Original content")

      val updated = repository.updateMemoLocally(memo.name, "Updated content")

      assertEquals(
        listOf(SyncOperationType.CREATE to "Original content", SyncOperationType.UPDATE to "Updated content"),
        queue.operations.map { it.type to it.content },
      )
      assertEquals("Updated content", updated.content)
    }

  @Test
  fun `when an edit is coalesced into the pending CREATE then removes the outdated UPDATE of that memo only`() =
    runTest {
      val repository = repository()
      queue.operations +=
        listOf(
          operation("other", SyncOperationType.UPDATE, "memos/other", "Other"),
          operation("create", SyncOperationType.CREATE, "local_1", "First text"),
          operation("outdated", SyncOperationType.UPDATE, "local_1", "Second text"),
        )

      val updated = repository.updateMemoLocally("local_1", "Third text")

      assertEquals(
        listOf(SyncOperationType.UPDATE to "Other", SyncOperationType.CREATE to "Third text"),
        queue.operations.map { it.type to it.content },
      )
      assertEquals("Third text", updated.content)
    }

  @Test
  fun `when updateMemoLocally with temp memo and no CREATE in queue then enqueues UPDATE`() =
    runTest {
      val repository = repository(FakeMemoCache(listOf(Memo(name = "local_123456_78901", content = "Original"))))

      repository.updateMemoLocally("local_123456_78901", "Updated content")

      val operation = queue.operations.single()
      assertEquals(SyncOperationType.UPDATE, operation.type)
      assertEquals("local_123456_78901", operation.memoName)
      assertEquals(listOf("Updated content"), repository.getCachedMemos().map { it.content })
    }

  @Test
  fun `when neither the cache nor the queue keeps anything then an update still returns the new text`() =
    runTest {
      val memo = repository(CacheWithoutStorage, QueueWithoutStorage).updateMemoLocally("memos/1", "Edited")

      assertEquals("memos/1", memo.name)
      assertEquals("Edited", memo.content)
    }

  @Test
  fun `when a memo with a queued DELETE is updated then it has its old create time as in the view`() =
    runTest {
      val repository = repository(FakeMemoCache(listOf(stored)))
      repository.deleteMemoLocally("memos/1")

      val memo = repository.updateMemoLocally("memos/1", "Edited")

      assertEquals(june, memo.createTime)
      assertEquals(listOf(memo), repository.getCachedMemos())
    }

  // ========== Reading ==========

  @Test
  fun `when queue is empty then there are no unsent changes`() =
    runTest {
      assertFalse(hasUnsentChangesWith())
    }

  @Test
  fun `when every operation is synced then there are no unsent changes`() =
    runTest {
      assertFalse(hasUnsentChangesWith(SyncOperationStatus.SYNCED, SyncOperationStatus.SYNCED))
    }

  @Test
  fun `when an operation is pending then there are unsent changes`() =
    runTest {
      assertTrue(hasUnsentChangesWith(SyncOperationStatus.SYNCED, SyncOperationStatus.PENDING))
    }

  @Test
  fun `when an operation is in progress then there are unsent changes`() =
    runTest {
      assertTrue(hasUnsentChangesWith(SyncOperationStatus.SYNCED, SyncOperationStatus.IN_PROGRESS))
    }

  @Test
  fun `when an operation is rejected then there are unsent changes`() =
    runTest {
      assertTrue(hasUnsentChangesWith(SyncOperationStatus.SYNCED, SyncOperationStatus.FAILED))
    }

  private suspend fun hasUnsentChangesWith(vararg statuses: SyncOperationStatus): Boolean {
    statuses.forEachIndexed { index, status ->
      queue.operations += SyncOperation(id = "op-$index", type = SyncOperationType.UPDATE, status = status)
    }
    return repository().hasUnsentChanges()
  }

  @Test
  @OptIn(ExperimentalCoroutinesApi::class)
  fun `when a local delete is not queued yet then the check waits for it and finds an unsent change`() =
    runTest {
      val deleteGate = CompletableDeferred<Unit>()
      val repository = repository(queue = GatedQueue(queue, deleteGate))

      launch { repository.deleteMemoLocally("memos/1") }
      runCurrent()
      val check = async { repository.hasUnsentChanges() }
      runCurrent()
      assertFalse(check.isCompleted)
      deleteGate.complete(Unit)

      assertTrue(check.await())
    }

  @Test
  fun `when clearOnlineData then empties the cache and the queue whatever the operation status`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      SyncOperationStatus.entries.forEach { status ->
        queue.operations += SyncOperation(id = "op-$status", type = SyncOperationType.UPDATE, memoName = "memos/1", status = status)
      }

      repository(cache).clearOnlineData(afterwards = {})

      assertEquals(emptyList(), cache.readMemos())
      assertEquals(emptyList(), queue.operations.toList())
    }

  private fun operation(
    id: String,
    type: SyncOperationType,
    name: String,
    content: String?,
  ) = SyncOperation(id = id, type = type, memoName = name, content = content, createdAt = july)

  private object QueueWithoutStorage : SyncQueueRepository by FakeSyncQueueRepository() {
    override suspend fun addOperation(operation: SyncOperation) = Unit
  }
}
