package space.be1ski.vibits.feature.memos.data

import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.memos.data.demo.DemoMemosRepository
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosFileDto
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosRepository
import space.be1ski.vibits.feature.memos.data.platform.OfflineMemoStorage
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.mode.domain.repository.AppModeRepository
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModeAwareMemosRepositoryTest {
  @Test
  fun `when mode is DEMO then uses demo repository`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(AppMode.DEMO)
      val demoRepo = DemoMemosRepository()
      val repository = createModeAwareRepository(appModeRepo, demoRepo = demoRepo)

      val memos = repository.listMemos()

      assertTrue(memos.isNotEmpty()) // Demo repo generates data
    }

  @Test
  fun `when mode is DEMO then updates and deletes go to the demo repository`() =
    runTest {
      val demoRepo = DemoMemosRepository()
      val repository = createModeAwareRepository(FakeAppModeRepository(AppMode.DEMO), demoRepo = demoRepo)
      val (edited, deleted) = repository.listMemos()

      repository.updateMemo(edited, "edited")
      repository.deleteMemo(deleted)

      val texts = demoRepo.cachedMemos().associate { it.name to it.content }
      assertEquals("edited", texts[edited.name])
      assertTrue(deleted.name !in texts)
    }

  @Test
  fun `when mode is OFFLINE then uses offline repository`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(AppMode.OFFLINE)
      val offlineStorage = FakeOfflineMemoStorage()
      val offlineRepo = OfflineMemosRepository(offlineStorage)
      val repository = createModeAwareRepository(appModeRepo, offlineRepo = offlineRepo)

      repository.createMemo("Offline memo")
      val memos = repository.listMemos()

      assertEquals(1, memos.size)
      assertEquals("Offline memo", memos.first().content)
    }

  @Test
  fun `when ONLINE mode then listMemos gives the stored memos with the unsent changes`() =
    runTest {
      val cache = FakeMemoCache(listOf(Memo(name = "memos/1", content = "stored")))
      val syncQueue = FakeSyncQueueRepository()
      syncQueue.operations += SyncOperation(id = "op-1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "edited")
      val repository = createModeAwareRepository(FakeAppModeRepository(AppMode.ONLINE), cache = cache, syncQueue = syncQueue)

      assertEquals(listOf("edited"), repository.listMemos().map { it.content })
    }

  @Test
  fun `when no mode is selected then reads and writes stay on the device`() =
    runTest {
      val cache = FakeMemoCache(listOf(Memo(name = "memos/1", content = "stored"), Memo(name = "memos/2", content = "to delete")))
      val repository = createModeAwareRepository(FakeAppModeRepository(AppMode.NOT_SELECTED), cache = cache)

      repository.updateMemo(Memo("memos/1", "stored"), "edited")
      repository.deleteMemo(Memo("memos/2", "to delete"))
      repository.createMemo("new")

      assertEquals(listOf("edited", "new"), repository.listMemos().map { it.content })
      assertEquals(repository.listMemos(), repository.cachedMemos())
    }

  @Test
  fun `when Offline is switched to Demo and back then the stored online memos stay`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(AppMode.OFFLINE)
      val storedMemos = listOf(Memo(name = "memos/1", content = "stored"))
      val cache = FakeMemoCache(storedMemos)
      val repository = createModeAwareRepository(appModeRepo, cache = cache)

      listOf(AppMode.OFFLINE, AppMode.DEMO, AppMode.OFFLINE).forEach { mode ->
        appModeRepo.mode = mode
        repository.listMemos()
        repository.cachedMemos()
      }

      assertEquals(storedMemos, cache.readMemos())
    }

  @Test
  fun `when cachedMemos then delegates to current repository`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(AppMode.OFFLINE)
      val offlineStorage = FakeOfflineMemoStorage()
      val offlineRepo = OfflineMemosRepository(offlineStorage)
      val repository = createModeAwareRepository(appModeRepo, offlineRepo = offlineRepo)

      repository.createMemo("Test memo")
      val memos = repository.cachedMemos()

      assertEquals(1, memos.size)
    }

  @Test
  fun `when updateMemo then delegates to current repository`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(AppMode.OFFLINE)
      val offlineStorage = FakeOfflineMemoStorage()
      val offlineRepo = OfflineMemosRepository(offlineStorage)
      val repository = createModeAwareRepository(appModeRepo, offlineRepo = offlineRepo)

      val created = repository.createMemo("Original")
      val updated = repository.updateMemo(created, "Updated")

      assertEquals("Updated", updated.content)
    }

  @Test
  fun `when deleteMemo then delegates to current repository`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(AppMode.OFFLINE)
      val offlineStorage = FakeOfflineMemoStorage()
      val offlineRepo = OfflineMemosRepository(offlineStorage)
      val repository = createModeAwareRepository(appModeRepo, offlineRepo = offlineRepo)

      val created = repository.createMemo("To delete")
      repository.deleteMemo(created)
      val memos = repository.listMemos()

      assertTrue(memos.isEmpty())
    }

  @Test
  fun `when mode changes to DEMO then resets demo repository`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(AppMode.OFFLINE)
      val demoRepo = DemoMemosRepository()
      val repository = createModeAwareRepository(appModeRepo, demoRepo = demoRepo)

      // Initialize with offline mode
      repository.listMemos()

      // Get initial demo memos
      appModeRepo.mode = AppMode.DEMO
      val firstMemos = repository.listMemos()

      // Change back to offline
      appModeRepo.mode = AppMode.OFFLINE
      repository.listMemos()

      // Change to demo again - should reset
      appModeRepo.mode = AppMode.DEMO
      val secondMemos = repository.listMemos()

      // Both should have memos (demo generates data)
      assertTrue(firstMemos.isNotEmpty())
      assertTrue(secondMemos.isNotEmpty())
    }

  @Test
  fun `when Demo is left and entered again then a memo added there is gone`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(AppMode.DEMO)
      val repository = createModeAwareRepository(appModeRepo)
      val changed = repository.createMemo("changed Demo data")
      repeat(2) { assertTrue(changed in repository.cachedMemos()) }

      appModeRepo.mode = AppMode.ONLINE
      assertTrue(repository.cachedMemos().isEmpty())
      appModeRepo.mode = AppMode.DEMO
      val memos = repository.cachedMemos()

      assertTrue(memos.isNotEmpty())
      assertTrue(changed !in memos)
    }

  @Test
  fun `when ONLINE mode then createMemo uses offline-first repository`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(AppMode.ONLINE)
      val cache = FakeMemoCache()
      val syncQueue = FakeSyncQueueRepository()
      val repository = createModeAwareRepository(appModeRepo, cache = cache, syncQueue = syncQueue)

      val memo = repository.createMemo("New content")

      assertTrue(memo.name.startsWith("memos/"), "Should create the memo with its final name")
      assertEquals(1, syncQueue.operations.size, "Should queue CREATE operation")
    }

  @Test
  fun `when ONLINE mode then updateMemo uses offline-first repository`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(AppMode.ONLINE)
      val existingMemo = Memo(name = "memos/1", content = "original")
      val cache = FakeMemoCache(listOf(existingMemo))
      val syncQueue = FakeSyncQueueRepository()
      val repository = createModeAwareRepository(appModeRepo, cache = cache, syncQueue = syncQueue)

      val updated = repository.updateMemo(Memo("memos/1", "opened text"), "updated content")

      assertEquals("updated content", updated.content)
      assertEquals(1, syncQueue.operations.size, "Should queue UPDATE operation")
      assertEquals("opened text", syncQueue.operations.single().baseContent)
    }

  @Test
  fun `when ONLINE mode then deleteMemo uses offline-first repository`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(AppMode.ONLINE)
      val existingMemo = Memo(name = "memos/1", content = "to delete")
      val cache = FakeMemoCache(listOf(existingMemo))
      val syncQueue = FakeSyncQueueRepository()
      val repository = createModeAwareRepository(appModeRepo, cache = cache, syncQueue = syncQueue)

      repository.deleteMemo(Memo("memos/1", "opened text"))

      assertEquals(1, syncQueue.operations.size, "Should queue DELETE operation")
      assertEquals("opened text", syncQueue.operations.single().baseContent)
    }

  @Test
  fun `when the mode has a queue then marks are queued and the result is what they change`() =
    runTest {
      listOf(AppMode.ONLINE, AppMode.NOT_SELECTED).forEach { mode ->
        val syncQueue = FakeSyncQueueRepository()
        val repository = createModeAwareRepository(FakeAppModeRepository(mode), syncQueue = syncQueue)

        val date = LocalDate(2026, 12, 30)
        val results = repository.queueMarks(date, mapOf("#habits/a" to true), isDeleteConfirmed = false)
        val cleared = mapOf("#habits/a" to false)
        val question = repository.queueMarks(date, cleared, isDeleteConfirmed = false)
        val deleted = repository.queueMarks(date, cleared, isDeleteConfirmed = true)

        val memo = assertIs<SaveDailyMemoResult.Created>(results?.single(), mode.name).memo
        assertEquals("#habits/daily 2026-12-30\n\n#habits/a\n", memo.content)
        assertEquals(listOf<SaveDailyMemoResult>(SaveDailyMemoResult.DeleteNotConfirmed), question, mode.name)
        assertEquals(listOf<SaveDailyMemoResult>(SaveDailyMemoResult.Deleted(memo.name)), deleted, mode.name)
        assertEquals(listOf(SyncOperationType.MARKS), syncQueue.operations.map { it.type }, mode.name)
      }
    }

  @Test
  fun `when the mode has no queue then marks are not queued`() =
    runTest {
      listOf(AppMode.OFFLINE, AppMode.DEMO).forEach { mode ->
        val syncQueue = FakeSyncQueueRepository()
        val repository = createModeAwareRepository(FakeAppModeRepository(mode), syncQueue = syncQueue)

        assertNull(repository.queueMarks(LocalDate(2026, 12, 30), mapOf("#habits/a" to true), isDeleteConfirmed = false), mode.name)
        assertEquals(emptyList(), syncQueue.operations.toList(), mode.name)
      }
    }

  @Test
  fun `when changes are queued in ONLINE mode then cachedMemos has them and the cache stays as it was`() =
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
      val repository = createModeAwareRepository(FakeAppModeRepository(AppMode.ONLINE), cache = cache, syncQueue = syncQueue)

      val memos = repository.cachedMemos()

      assertEquals(mapOf("memos/1" to "edited", "memos/new" to "new"), memos.associate { it.name to it.content })
      assertEquals(storedMemos, cache.readMemos())
    }

  @Test
  fun `when Online is left for a local mode and entered again then the stored memos and the unsent change are there`() =
    runTest {
      listOf(AppMode.OFFLINE, AppMode.DEMO).forEach { localMode ->
        val appModeRepo = FakeAppModeRepository(AppMode.ONLINE)
        val storedMemos = listOf(Memo(name = "memos/1", content = "stored"))
        val cache = FakeMemoCache(storedMemos)
        val syncQueue = FakeSyncQueueRepository()
        val repository = createModeAwareRepository(appModeRepo, cache = cache, syncQueue = syncQueue)
        repository.cachedMemos()
        repository.updateMemo(Memo("memos/1", "stored"), "edited")
        val queued = syncQueue.operations.toList()
        assertEquals(1, queued.size)

        appModeRepo.mode = localMode
        assertTrue(repository.listMemos().none { it.name == "memos/1" })
        assertTrue(repository.cachedMemos().none { it.name == "memos/1" })
        appModeRepo.mode = AppMode.ONLINE

        assertEquals(listOf("edited"), repository.cachedMemos().map { it.content }, "$localMode")
        assertEquals(listOf("edited"), repository.listMemos().map { it.content }, "$localMode")
        assertEquals(storedMemos, cache.readMemos(), "$localMode")
        assertEquals(queued, syncQueue.operations.toList(), "$localMode")
      }
    }
}

private class FakeAppModeRepository(
  var mode: AppMode,
) : AppModeRepository {
  override fun loadMode(): AppMode = mode

  override fun saveMode(mode: AppMode) {
    this.mode = mode
  }

  override suspend fun saveModeOnDisk(mode: AppMode) = saveMode(mode)

  override suspend fun forgetMode() = saveMode(AppMode.NOT_SELECTED)
}

private class FakeOfflineMemoStorage : OfflineMemoStorage {
  private var data = OfflineMemosFileDto()

  override fun load(): OfflineMemosFileDto = data

  override fun save(data: OfflineMemosFileDto) {
    this.data = data
  }
}

private object FakeLocalTransaction : LocalTransaction {
  override suspend fun <R> invoke(block: suspend () -> R): R = block()
}

private fun createModeAwareRepository(
  appModeRepo: AppModeRepository,
  offlineRepo: OfflineMemosRepository = OfflineMemosRepository(FakeOfflineMemoStorage()),
  demoRepo: DemoMemosRepository = DemoMemosRepository(),
  cache: MemoCache = FakeMemoCache(),
  syncQueue: SyncQueueRepository = FakeSyncQueueRepository(),
): ModeAwareMemosRepository =
  ModeAwareMemosRepository(
    appModeRepository = appModeRepo,
    offlineRepository = offlineRepo,
    demoRepository = demoRepo,
    offlineFirstRepository = OfflineFirstMemosRepository(cache, syncQueue, LocalWrites(FakeLocalTransaction)),
  )
