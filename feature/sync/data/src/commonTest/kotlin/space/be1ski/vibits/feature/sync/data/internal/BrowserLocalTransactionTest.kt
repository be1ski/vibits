package space.be1ski.vibits.feature.sync.data.internal

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.memos.data.internal.InMemoryMemoCache
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

class BrowserLocalTransactionTest {
  private val storage = FakeBrowserStorage()
  private val page = UndoableStorage(storage)
  private val store = BrowserSyncOperationStore(page)
  private val otherTab = BrowserSyncOperationStore(UndoableStorage(storage))
  private val cache = FakeMemoCache()
  private val transaction = BrowserLocalTransaction(page, cache)

  private val memo = Memo(name = "memos/1", content = "Cached")
  private val long = operation("long", "x".repeat(50))
  private val refused = operation("refused", "Refused", SyncOperationStatus.FAILED)

  @Test
  fun `when the block ends then its writes are stored and its result is returned`() =
    runTest {
      storeQueueAndCache()

      val result =
        transaction {
          store.removeOperation("long")
          cache.deleteMemo("memos/1")
          "result"
        }

      assertEquals("result", result)
      assertEquals(listOf(refused), store.getAllOperations())
      assertEquals(emptyList(), cache.readMemos())
    }

  @Test
  fun `when the storage is full at one of the writes then everything is as before and the next change works`() =
    runTest {
      writesThatFailAtTheLast().forEach { writes ->
        storeQueueAndCache()
        storage.limit = storage.size
        val before = storage.entries.toMap()
        var stored = 0

        assertFailsWith<StorageFullException> {
          transaction {
            cache.upsertMemo(memo.copy(content = "Changed"))
            cache.upsertMemo(memo.copy(name = "memos/2"))
            writes.forEach {
              store.upsertOperation(it)
              stored += 1
            }
          }
        }

        assertEquals(writes.size - 1, stored)
        assertEquals(before, storage.entries.toMap())
        assertEquals(listOf(long, refused), store.getAllOperations())
        assertEquals(listOf(memo), cache.readMemos())

        transaction { store.upsertOperation(long.copy(content = "Next")) }
        assertEquals(listOf(long.copy(content = "Next"), refused), store.getAllOperations())
      }
    }

  @Test
  fun `when the storage is full before the first list then there is still none and the next change works`() =
    runTest {
      val cacheWithoutList = InMemoryMemoCache()
      val transaction = BrowserLocalTransaction(page, cacheWithoutList)
      writesThatFailAtTheLast().forEach { writes ->
        storeQueueAndCache()
        storage.limit = storage.size

        assertFailsWith<StorageFullException> {
          transaction {
            cacheWithoutList.replaceMemos(listOf(memo))
            writes.forEach { store.upsertOperation(it) }
          }
        }

        assertNull(cacheWithoutList.readMemos())
        assertEquals(listOf(long, refused), store.getAllOperations())

        transaction { store.upsertOperation(long.copy(content = "Next")) }
        assertEquals(listOf(long.copy(content = "Next"), refused), store.getAllOperations())
        assertNull(cacheWithoutList.readMemos())
      }
    }

  @Test
  fun `when another tab adds an operation inside a transaction that fails then it stays and is counted and the rest is as before`() =
    runTest {
      writesThatFailAtTheLast().forEach { writes ->
        storeQueueAndCache()
        val before = storage.entries.toMap()
        val sizeBefore = storage.size
        val added = operation("added", "Of the other tab")
        otherTab.upsertOperation(added)
        storage.limit = storage.size
        otherTab.removeOperation("added")
        assertEquals(sizeBefore, storage.size)
        val (seen, seenRefused) = observeQueueAndCache()

        assertFailsWith<StorageFullException> {
          transaction {
            cache.replaceMemos(emptyList())
            storage.beforeWrite(writes.size) {
              launch(start = CoroutineStart.UNDISPATCHED) { otherTab.upsertOperation(added) }
            }
            writes.forEach { store.upsertOperation(it) }
          }
        }

        assertEquals(before, storage.entries - "vibits_sync_operation_added")
        assertEquals(setOf(long, refused, added), store.getAllOperations().toSet())
        assertEquals(listOf(1 to listOf(memo), 2 to listOf(memo)), seen)
        assertEquals(listOf(listOf(refused)), seenRefused)
      }
    }

  @Test
  fun `when a write cannot be undone then the others still are and the first failure is thrown`() =
    runTest {
      storeQueueAndCache()
      val failure = IllegalArgumentException("first")

      val thrown =
        assertFailsWith<IllegalArgumentException> {
          transaction {
            store.updateStatus("refused", SyncOperationStatus.PENDING)
            store.upsertOperation(long.copy(content = "Short"))
            storage.limit = storage.size
            throw failure
          }
        }

      assertSame(failure, thrown)
      assertIs<StorageFullException>(thrown.suppressedExceptions.single())
      assertEquals(listOf(long.copy(content = "Short"), refused), store.getAllOperations())
      assertEquals(listOf(memo), cache.readMemos())
    }

  @Test
  fun `when an operation is written and removed in a block that fails then it is as before`() =
    runTest {
      storeQueueAndCache()

      assertFailsWith<IllegalStateException> {
        transaction {
          store.upsertOperation(long.copy(content = "Changed"))
          store.upsertOperation(operation("new", "New"))
          store.removeOperation("new")
          store.clearOperations(syncedOnly = false)
          error("failed")
        }
      }

      assertEquals(listOf(long, refused), store.getAllOperations())
    }

  @Test
  fun `when the block is cancelled in its middle then it is undone and the cancellation goes on`() =
    runTest {
      storeQueueAndCache()
      val isInside = CompletableDeferred<Unit>()
      var isAfterwardsReached = false
      val job =
        launch {
          transaction {
            store.removeOperation("long")
            cache.deleteMemo("memos/1")
            isInside.complete(Unit)
            CompletableDeferred<Unit>().await()
          }
          isAfterwardsReached = true
        }
      isInside.await()
      assertEquals(listOf(refused), store.getAllOperations())

      job.cancelAndJoin()

      assertTrue(job.isCancelled)
      assertEquals(false, isAfterwardsReached)
      assertEquals(listOf(long, refused), store.getAllOperations())
      assertEquals(listOf(memo), cache.readMemos())
    }

  @Test
  fun `when a transaction writes several times then a subscriber sees only its end`() =
    runTest {
      storeQueueAndCache()
      val (seen, seenRefused) = observeQueueAndCache()

      transaction {
        store.upsertOperation(operation("new-1", "New"))
        store.upsertOperation(operation("new-2", "New"))
        cache.replaceMemos(emptyList())
      }

      assertEquals(listOf(1 to listOf(memo), 3 to emptyList()), seen)
      assertEquals(listOf(listOf(refused)), seenRefused)
    }

  @Test
  fun `when a transaction fails then a write before it stays`() =
    runTest {
      storeQueueAndCache()
      transaction { store.upsertOperation(operation("earlier", "Earlier")) }
      store.updateStatus("refused", SyncOperationStatus.TOO_LONG)

      assertFailsWith<IllegalStateException> {
        transaction {
          store.removeOperation("long")
          error("failed")
        }
      }

      assertEquals(
        listOf(long, refused.copy(status = SyncOperationStatus.TOO_LONG), operation("earlier", "Earlier")),
        store.getAllOperations(),
      )
    }

  /**
   * In a full storage the last write of each has no room.
   * In the third the first one gives 20 characters and the second takes 10 of them: in the order of the writes the undo
   * would put back the 20 first, for which there is no room.
   */
  private fun writesThatFailAtTheLast(): List<List<SyncOperation>> {
    val shrunk = long.copy(content = "x".repeat(30))
    val new = operation("new", "New")
    return listOf(
      listOf(new),
      listOf(shrunk, refused.copy(content = "Refused" + "y".repeat(30))),
      listOf(shrunk, refused.copy(content = "Refused" + "y".repeat(10)), new),
    )
  }

  private suspend fun storeQueueAndCache() {
    storage.limit = Int.MAX_VALUE
    storage.entries.clear()
    store.upsertOperation(long)
    store.upsertOperation(refused)
    cache.replaceMemos(listOf(memo))
  }

  /**
   * What the subscribers find when they are told of a change: the count with the cache, and the refused operations.
   * They run at once, as in the app on the main thread of the browser.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  private fun TestScope.observeQueueAndCache(): Pair<List<Pair<Int, List<Memo>>>, List<List<SyncOperation>>> {
    val seen = mutableListOf<Pair<Int, List<Memo>>>()
    val seenRefused = mutableListOf<List<SyncOperation>>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      store.observePendingCount().collect { seen += it to cache.readMemos() }
    }
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      store.observeRefused().collect { seenRefused += it }
    }
    return seen to seenRefused
  }

  private fun operation(
    id: String,
    content: String,
    status: SyncOperationStatus = SyncOperationStatus.PENDING,
  ) = SyncOperation(
    id = id,
    type = SyncOperationType.UPDATE,
    memoName = "memos/1",
    content = content,
    createdAt = Instant.parse("2026-12-01T00:00:00Z"),
    status = status,
  )
}
