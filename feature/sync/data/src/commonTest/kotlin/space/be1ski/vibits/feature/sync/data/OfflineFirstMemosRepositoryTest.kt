package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.data.internal.InMemoryMemoCache
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.data.platform.LocalTransaction
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

internal val NEW_MEMO_NAME = Regex("memos/[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")

class OfflineFirstMemosRepositoryTest {
  private val june = Instant.parse("2026-06-01T08:00:00Z")
  private val july = Instant.parse("2026-07-01T08:00:00Z")
  private val stored = Memo(name = "memos/1", content = "Stored", createTime = june, updateTime = june)
  private val queue = FakeSyncQueueRepository()

  private fun repository(
    cache: MemoCache = FakeMemoCache(),
    queue: SyncQueueRepository = this.queue,
    transaction: LocalTransaction = FakeLocalTransaction,
  ) = OfflineFirstMemosRepository(cache, queue, LocalWrites(transaction))

  // ========== Local changes ==========

  @Test
  fun `when createMemoLocally then only queues a CREATE and the view shows the memo`() =
    runTest {
      val cache = FakeMemoCache()
      val repository = repository(cache)

      val memo = repository.createMemoLocally("Test content")

      assertTrue(NEW_MEMO_NAME.matches(memo.name), memo.name)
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

      val memo = repository.updateMemoLocally(Memo("memos/1", "Text in the editor"), "Updated content")

      assertEquals("memos/1", memo.name)
      assertEquals("Updated content", memo.content)
      assertEquals(june, memo.createTime)
      val operation = queue.operations.single()
      assertEquals(SyncOperationType.UPDATE, operation.type)
      assertEquals("memos/1", operation.memoName)
      assertEquals("Updated content", operation.content)
      assertEquals("Text in the editor", operation.baseContent)
      assertEquals(june, memo.updateTime)
      assertEquals(listOf(stored), cache.readMemos())
      assertEquals(listOf(memo), repository.getCachedMemos())
    }

  @Test
  fun `when deleteMemoLocally then only queues a DELETE and the view has no memo`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val repository = repository(cache)

      repository.deleteMemoLocally(Memo("memos/1", "Text on the card"))

      val operation = queue.operations.single()
      assertEquals(SyncOperationType.DELETE, operation.type)
      assertEquals("Text on the card", operation.baseContent)
      assertNull(operation.content)
      assertEquals("memos/1", operation.memoName)
      assertEquals(listOf(stored), cache.readMemos())
      assertEquals(emptyList(), repository.getCachedMemos())
    }

  @Test
  fun `when a new memo is updated and deleted while its CREATE is unsent then both operations are queued after the CREATE`() =
    runTest {
      listOf(SyncOperationStatus.PENDING, SyncOperationStatus.IN_PROGRESS).forEach { status ->
        queue.operations.clear()
        queue.operations += operation("op-other", SyncOperationType.UPDATE, "memos/other", "Other edit")
        val repository = repository()
        val memo = repository.createMemoLocally("First text")
        queue.updateStatus(queue.operations.last().id, status)
        val queuedBefore = queue.operations.toList()

        val updated = repository.updateMemoLocally(memo.copy(content = "First text"), "Second text")

        assertEquals("Second text", updated.content)
        assertEquals(memo.createTime, updated.createTime)
        assertEquals(listOf("Other edit", "Second text"), repository.getCachedMemos().map { it.content })

        repository.deleteMemoLocally(memo.copy(content = "Second text"))

        assertEquals(listOf("Other edit"), repository.getCachedMemos().map { it.content })
        assertEquals(queuedBefore, queue.operations.take(2))
        assertEquals(
          listOf(Triple(SyncOperationType.UPDATE, memo.name, "Second text"), Triple(SyncOperationType.DELETE, memo.name, null)),
          queue.operations.drop(2).map { Triple(it.type, it.memoName, it.content) },
        )
      }
    }

  @Test
  fun `when the card of a rejected memo is deleted then a DELETE is queued and the cache stays`() =
    runTest {
      val cache = FakeMemoCache()
      val repository = repository(cache)
      val memo = repository.createMemoLocally("Rejected")
      queue.updateStatus(queue.operations.single().id, SyncOperationStatus.FAILED)
      cache.upsertMemo(memo)

      repository.deleteMemoLocally(memo.copy(content = "Rejected"))

      assertEquals(listOf(SyncOperationType.CREATE, SyncOperationType.DELETE), queue.operations.map { it.type })
      assertEquals(listOf(memo), cache.readMemos())
      assertEquals(emptyList(), repository.getCachedMemos())
    }

  @Test
  fun `when the marks of a day went to another memo then an edit of the card they had is cached with its date`() =
    runTest {
      val cache = FakeMemoCache()
      val repository = repository(cache)
      repository.queueMarks(DAY, mapOf("#habits/a" to true), isDeleteConfirmed = false)
      val card = repository.getCachedMemos().single()
      cache.upsertMemo(dailyMemo("b"))
      assertEquals(listOf("ab"), repository.getCachedMemos().marks())

      val edited = repository.updateMemoLocally(card, dailyText("a") + "slept well\n")

      assertEquals(card.name to card.createTime, edited.name to edited.createTime)
      assertEquals(listOf(dailyMemo("b"), card), cache.readMemos())
    }

  @Test
  fun `when a new name was rolled back and only marks have the old one then an update of the open memo has the old name`() =
    runTest {
      val localWrites = LocalWrites(FakeLocalTransaction)
      val repository = OfflineFirstMemosRepository(FakeMemoCache(), queue, localWrites)
      repository.queueMarks(DAY, mapOf("#habits/a" to true), isDeleteConfirmed = false)
      val opened = repository.getCachedMemos().single()
      queue.updateStatus(queue.operations.single().id, SyncOperationStatus.IN_PROGRESS)
      repository.queueMarks(DAY, mapOf("#habits/a" to false), isDeleteConfirmed = true)
      assertEquals(emptyList(), repository.getCachedMemos())
      assertFailsWith<IllegalStateException> {
        localWrites {
          localWrites.rememberNewName(opened.name, "memos/new")
          error("disk I/O error, not committed")
        }
      }

      val updated = repository.updateMemoLocally(opened, "Edited")

      assertEquals(opened.name, updated.name)
      assertEquals(SyncOperationType.UPDATE to opened.name, queue.operations.last().let { it.type to it.memoName })
    }

  @Test
  fun `when updateMemoLocally with existing memo among others then finds correct one`() =
    runTest {
      val cache = FakeMemoCache(listOf(Memo("memos/other1", "Other 1"), stored, Memo("memos/other2", "Other 2")))

      val memo = repository(cache).updateMemoLocally(stored, "Updated")

      assertEquals(june, memo.createTime)
      assertEquals("Updated", memo.content)
    }

  @Test
  fun `when a memo with a queued DELETE is updated then it has its old create time as in the view`() =
    runTest {
      val repository = repository(FakeMemoCache(listOf(stored)))
      repository.deleteMemoLocally(stored)

      val memo = repository.updateMemoLocally(stored, "Edited")

      assertEquals(june, memo.createTime)
      assertEquals(listOf(memo), repository.getCachedMemos())
    }

  // ========== Reading ==========

  @Test
  fun `when there is no list yet then the view is empty and an empty list is enough to show what waits`() =
    runTest {
      val cache = InMemoryMemoCache()
      val repository = repository(cache)
      val memo = repository.createMemoLocally("Waiting")

      assertEquals(emptyList(), repository.getCachedMemos())
      assertTrue(repository.hasUnsentChanges())

      cache.replaceMemos(emptyList())
      assertEquals(listOf(memo), repository.getCachedMemos())
    }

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

      launch { repository.deleteMemoLocally(stored) }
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

  @Test
  fun `when an operation is unsent then clearOnlineDataIfSent changes nothing`() =
    runTest {
      listOf(SyncOperationStatus.PENDING, SyncOperationStatus.IN_PROGRESS, SyncOperationStatus.FAILED).forEach { status ->
        val cache = FakeMemoCache(listOf(stored))
        val queue = queueWith(SyncOperationStatus.SYNCED, status)
        val operations = queue.operations.toList()
        var afterwardsCalls = 0

        val isCleared = repository(cache, queue).clearOnlineDataIfSent(afterwards = { afterwardsCalls += 1 })

        assertFalse(isCleared, "$status")
        assertEquals(listOf(stored), cache.readMemos(), "$status")
        assertEquals(operations, queue.operations.toList(), "$status")
        assertEquals(0, afterwardsCalls, "$status")
      }
    }

  @Test
  fun `when marks wait then clearOnlineDataIfSent changes nothing`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val repository = repository(cache)
      repository.queueMarks(DAY, mapOf("#habits/a" to true), isDeleteConfirmed = false)
      val waiting = queue.operations.toList()
      assertEquals(listOf(SyncOperationType.MARKS), waiting.map { it.type })

      assertFalse(repository.clearOnlineDataIfSent(afterwards = {}))

      assertEquals(listOf(stored), cache.readMemos())
      assertEquals(waiting, queue.operations.toList())
    }

  @Test
  fun `when nothing is unsent then clearOnlineDataIfSent empties the cache and the queue`() =
    runTest {
      listOf(queueWith(), queueWith(SyncOperationStatus.SYNCED, SyncOperationStatus.SYNCED)).forEach { queue ->
        val cache = FakeMemoCache(listOf(stored))
        var afterwardsCalls = 0

        val isCleared = repository(cache, queue).clearOnlineDataIfSent(afterwards = { afterwardsCalls += 1 })

        assertTrue(isCleared)
        assertEquals(emptyList(), cache.readMemos())
        assertEquals(emptyList(), queue.operations.toList())
        assertEquals(1, afterwardsCalls)
      }
    }

  @Test
  fun `when the online data is cleared then the log tells it after the commit and before afterwards`() =
    runTest {
      val failingCommit =
        object : LocalTransaction {
          override suspend fun <R> invoke(block: suspend () -> R): R = block().also { error("disk full") }
        }
      val clearings =
        listOf<suspend (OfflineFirstMemosRepository, () -> Unit) -> Unit>(
          { repository, afterwards -> repository.clearOnlineData(afterwards) },
          { repository, afterwards -> assertTrue(repository.clearOnlineDataIfSent(afterwards)) },
        )
      clearings.forEach { clear ->
        Log.clear()

        assertFailsWith<IllegalStateException> { clear(repository(transaction = failingCommit)) {} }
        assertFalse("Cleared online data" in Log.export())

        var isToldBeforeAfterwards = false
        clear(repository()) { isToldBeforeAfterwards = "Cleared online data" in Log.export() }
        assertTrue(isToldBeforeAfterwards)
      }
    }

  @Test
  @OptIn(ExperimentalCoroutinesApi::class)
  fun `when a memo is created between the look at the queue and the clearing then it waits and stays queued`() =
    runTest {
      val readGate = CompletableDeferred<Unit>()
      val slowQueue =
        object : SyncQueueRepository by queue {
          override suspend fun getAllOperations(): List<SyncOperation> = queue.getAllOperations().also { readGate.await() }
        }
      val repository = repository(queue = slowQueue)

      val clearing = async { repository.clearOnlineDataIfSent(afterwards = {}) }
      runCurrent()
      val creation = async { repository.createMemoLocally("New note") }
      runCurrent()
      readGate.complete(Unit)

      assertTrue(clearing.await())
      creation.await()
      assertEquals(listOf("New note"), queue.operations.map { it.content })
    }

  private fun queueWith(vararg statuses: SyncOperationStatus) =
    FakeSyncQueueRepository().apply {
      statuses.forEachIndexed { index, status ->
        operations += operation("op-$index", SyncOperationType.UPDATE, "memos/1", "Edited").copy(status = status)
      }
    }

  private fun operation(
    id: String,
    type: SyncOperationType,
    name: String,
    content: String?,
  ) = SyncOperation(id = id, type = type, memoName = name, content = content, createdAt = july)
}
