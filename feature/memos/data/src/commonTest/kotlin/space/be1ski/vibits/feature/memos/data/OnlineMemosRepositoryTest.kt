package space.be1ski.vibits.feature.memos.data

import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.data.LocalWrites
import space.be1ski.vibits.feature.sync.data.OfflineFirstMemosRepository
import space.be1ski.vibits.feature.sync.data.platform.LocalTransaction
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class OnlineMemosRepositoryTest {
  @Test
  fun `when memos are read then they are the stored memos with the unsent changes`() =
    runTest {
      val cache = FakeMemoCache(listOf(Memo(name = "memos/1", content = "stored")))
      val syncQueue = FakeSyncQueueRepository()
      syncQueue.operations += SyncOperation(id = "op-1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "edited")
      val repository = createRepository(cache = cache, syncQueue = syncQueue)

      assertEquals(listOf("edited"), repository.listMemos().map { it.content })
    }

  @Test
  fun `when memos are changed then reads and writes stay on the device`() =
    runTest {
      val cache = FakeMemoCache(listOf(Memo(name = "memos/1", content = "stored"), Memo(name = "memos/2", content = "to delete")))
      val repository = createRepository(cache = cache)

      repository.updateMemo(Memo("memos/1", "stored"), "edited")
      repository.deleteMemo(Memo("memos/2", "to delete"))
      repository.createMemo("new")

      assertEquals(listOf("edited", "new"), repository.listMemos().map { it.content })
      assertEquals(repository.listMemos(), repository.cachedMemos())
    }

  @Test
  fun `when a memo is created then it is queued under its final name`() =
    runTest {
      val cache = FakeMemoCache()
      val syncQueue = FakeSyncQueueRepository()
      val repository = createRepository(cache = cache, syncQueue = syncQueue)

      val memo = repository.createMemo("New content")

      assertTrue(memo.name.startsWith("memos/"), "Should create the memo with its final name")
      assertEquals(1, syncQueue.operations.size, "Should queue CREATE operation")
    }

  @Test
  fun `when a memo is edited then the change is queued with the text it was made on`() =
    runTest {
      val existingMemo = Memo(name = "memos/1", content = "original")
      val cache = FakeMemoCache(listOf(existingMemo))
      val syncQueue = FakeSyncQueueRepository()
      val repository = createRepository(cache = cache, syncQueue = syncQueue)

      val updated = repository.updateMemo(Memo("memos/1", "opened text"), "updated content")

      assertEquals("updated content", updated.content)
      assertEquals(1, syncQueue.operations.size, "Should queue UPDATE operation")
      assertEquals("opened text", syncQueue.operations.single().baseContent)
    }

  @Test
  fun `when a memo is deleted then that is queued with the text it was made on`() =
    runTest {
      val existingMemo = Memo(name = "memos/1", content = "to delete")
      val cache = FakeMemoCache(listOf(existingMemo))
      val syncQueue = FakeSyncQueueRepository()
      val repository = createRepository(cache = cache, syncQueue = syncQueue)

      repository.deleteMemo(Memo("memos/1", "opened text"))

      assertEquals(1, syncQueue.operations.size, "Should queue DELETE operation")
      assertEquals("opened text", syncQueue.operations.single().baseContent)
    }

  @Test
  fun `when marks are set then they are queued and the result is what they change`() =
    runTest {
      val syncQueue = FakeSyncQueueRepository()
      val repository = createRepository(syncQueue = syncQueue)

      val date = LocalDate(2026, 12, 30)
      val results = repository.queueMarks(date, mapOf("#habits/a" to true), isDeleteConfirmed = false)
      val cleared = mapOf("#habits/a" to false)
      val question = repository.queueMarks(date, cleared, isDeleteConfirmed = false)
      val deleted = repository.queueMarks(date, cleared, isDeleteConfirmed = true)

      val memo = assertIs<SaveDailyMemoResult.Created>(results?.single()).memo
      assertEquals("#habits/daily 2026-12-30\n\n#habits/a\n", memo.content)
      assertEquals(listOf<SaveDailyMemoResult>(SaveDailyMemoResult.DeleteNotConfirmed), question)
      assertEquals(listOf<SaveDailyMemoResult>(SaveDailyMemoResult.Deleted(memo.name)), deleted)
      assertEquals(listOf(SyncOperationType.MARKS), syncQueue.operations.map { it.type })
    }

  @Test
  fun `when changes are queued then cachedMemos has them and the cache stays as it was`() =
    runTest {
      val storedMemos = listOf(Memo(name = "memos/1", content = "stored"), Memo(name = "memos/2", content = "to delete"))
      val cache = FakeMemoCache(storedMemos)
      val syncQueue = FakeSyncQueueRepository()
      syncQueue.operations +=
        listOf(
          SyncOperation(id = "op-1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "edited"),
          SyncOperation(id = "op-2", type = SyncOperationType.CREATE, memoName = "memos/new", content = "new"),
          SyncOperation(id = "op-3", type = SyncOperationType.DELETE, memoName = "memos/2"),
        )
      val repository = createRepository(cache = cache, syncQueue = syncQueue)

      val memos = repository.cachedMemos()

      assertEquals(mapOf("memos/1" to "edited", "memos/new" to "new"), memos.associate { it.name to it.content })
      assertEquals(storedMemos, cache.readMemos())
    }
}

private object FakeLocalTransaction : LocalTransaction {
  override suspend fun <R> invoke(block: suspend () -> R): R = block()
}

private fun createRepository(
  cache: MemoCache = FakeMemoCache(),
  syncQueue: SyncQueueRepository = FakeSyncQueueRepository(),
) = OnlineMemosRepository(OfflineFirstMemosRepository(cache, syncQueue, LocalWrites(FakeLocalTransaction)))
