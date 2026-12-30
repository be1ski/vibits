package space.be1ski.vibits.feature.memos.data

import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.memos.data.demo.DemoMemosRepository
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosFileDto
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosRepository
import space.be1ski.vibits.feature.memos.data.platform.OfflineMemoStorage
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.mode.domain.repository.AppModeRepository
import space.be1ski.vibits.feature.sync.data.LocalWrites
import space.be1ski.vibits.feature.sync.data.OfflineFirstMemosRepository
import space.be1ski.vibits.feature.sync.data.platform.LocalTransaction
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncEngine
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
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
  fun `when ONLINE mode then listMemos gives the memos of one sync and nothing else`() =
    runTest {
      val synced = listOf(Memo(name = "memos/1", content = "synced"))
      val results = listOf(SyncResult.Success(synced), SyncResult.Conflict(conflicts = emptyList(), memos = synced))
      results.forEach { result ->
        val syncEngine = FakeSyncEngine().apply { performSyncResult = result }
        val cache = FakeMemoCache(listOf(Memo(name = "memos/2", content = "cached")))
        val repository = createModeAwareRepository(FakeAppModeRepository(AppMode.ONLINE), cache = cache, syncEngine = syncEngine)

        assertEquals(synced, repository.listMemos(), "$result")
        assertEquals(1, syncEngine.performSyncCallCount, "$result")
      }
    }

  @Test
  fun `when the sync of an ONLINE load fails then listMemos throws its exception`() =
    runTest {
      val exception = MemosHttpException(503)
      val syncEngine = FakeSyncEngine().apply { performSyncResult = SyncResult.Error("HTTP 503", exception, memos = emptyList()) }
      val repository = createModeAwareRepository(FakeAppModeRepository(AppMode.ONLINE), syncEngine = syncEngine)

      assertSame(exception, assertFailsWith<MemosHttpException> { repository.listMemos() })
    }

  @Test
  fun `when the sync of an ONLINE load fails without an exception then listMemos throws its message`() =
    runTest {
      val syncEngine = FakeSyncEngine().apply { performSyncResult = SyncResult.Error("Sync failed", exception = null, memos = null) }
      val repository = createModeAwareRepository(FakeAppModeRepository(AppMode.ONLINE), syncEngine = syncEngine)

      assertEquals("Sync failed", assertFailsWith<IllegalStateException> { repository.listMemos() }.message)
    }

  @Test
  fun `when an ONLINE load has no credentials then listMemos throws`() =
    runTest {
      val syncEngine = FakeSyncEngine().apply { performSyncResult = SyncResult.NoCredentials }
      val repository = createModeAwareRepository(FakeAppModeRepository(AppMode.ONLINE), syncEngine = syncEngine)

      assertEquals("Base URL and token are required.", assertFailsWith<IllegalStateException> { repository.listMemos() }.message)
    }

  @Test
  fun `when no mode is selected then reads and writes stay on the device`() =
    runTest {
      val syncEngine = FakeSyncEngine()
      val cache = FakeMemoCache(listOf(Memo(name = "memos/1", content = "stored"), Memo(name = "memos/2", content = "to delete")))
      val repository = createModeAwareRepository(FakeAppModeRepository(AppMode.NOT_SELECTED), cache = cache, syncEngine = syncEngine)

      repository.updateMemo("memos/1", "edited")
      repository.deleteMemo("memos/2")
      repository.createMemo("new")

      assertEquals(listOf("edited", "new"), repository.listMemos().map { it.content })
      assertEquals(repository.listMemos(), repository.cachedMemos())
      assertEquals(0, syncEngine.performSyncCallCount)
    }

  @Test
  fun `when mode changes then clears cache`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(AppMode.OFFLINE)
      val cache = FakeMemoCache()
      val repository = createModeAwareRepository(appModeRepo, cache = cache)

      // First call sets lastKnownMode
      repository.listMemos()

      // Change mode
      appModeRepo.mode = AppMode.DEMO

      // Second call should detect mode change and clear cache
      repository.listMemos()

      assertTrue(cache.clearCalls > 0)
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
      val updated = repository.updateMemo(created.name, "Updated")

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
      repository.deleteMemo(created.name)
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
  fun `when ONLINE mode then createMemo uses offline-first repository`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(AppMode.ONLINE)
      val cache = FakeMemoCache()
      val syncQueue = FakeSyncQueueRepository()
      val repository = createModeAwareRepository(appModeRepo, cache = cache, syncQueue = syncQueue)

      val memo = repository.createMemo("New content")

      assertTrue(memo.name.startsWith("local_"), "Should create local temp memo")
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

      val updated = repository.updateMemo("memos/1", "updated content")

      assertEquals("updated content", updated.content)
      assertEquals(1, syncQueue.operations.size, "Should queue UPDATE operation")
    }

  @Test
  fun `when ONLINE mode then deleteMemo uses offline-first repository`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(AppMode.ONLINE)
      val existingMemo = Memo(name = "memos/1", content = "to delete")
      val cache = FakeMemoCache(listOf(existingMemo))
      val syncQueue = FakeSyncQueueRepository()
      val repository = createModeAwareRepository(appModeRepo, cache = cache, syncQueue = syncQueue)

      repository.deleteMemo("memos/1")

      assertEquals(1, syncQueue.operations.size, "Should queue DELETE operation")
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
          SyncOperation(id = "op-2", type = SyncOperationType.CREATE, memoName = "local_1", content = "new"),
          SyncOperation(id = "op-3", type = SyncOperationType.DELETE, memoName = "memos/2"),
        )
      val repository = createModeAwareRepository(FakeAppModeRepository(AppMode.ONLINE), cache = cache, syncQueue = syncQueue)

      val memos = repository.cachedMemos()

      assertEquals(mapOf("memos/1" to "edited", "local_1" to "new"), memos.associate { it.name to it.content })
      assertEquals(storedMemos, cache.readMemos())
    }

  @Test
  fun `when mode changes from ONLINE then clears online data`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(AppMode.ONLINE)
      val cache = FakeMemoCache()
      val syncQueue = FakeSyncQueueRepository()
      val repository = createModeAwareRepository(appModeRepo, cache = cache, syncQueue = syncQueue)

      // First call sets lastKnownMode to ONLINE (use cachedMemos to avoid stub)
      repository.cachedMemos()

      // Add some operations to sync queue
      repository.createMemo("test")

      // Change mode from ONLINE to OFFLINE
      appModeRepo.mode = AppMode.OFFLINE

      // This should trigger clearOnlineData (use cachedMemos to avoid stub)
      repository.cachedMemos()

      assertTrue(cache.clearCalls > 0, "Should clear cache when leaving ONLINE mode")
      assertTrue(syncQueue.operations.isEmpty(), "Should clear sync queue when leaving ONLINE mode")
    }
}

private class FakeAppModeRepository(
  var mode: AppMode,
) : AppModeRepository {
  override fun loadMode(): AppMode = mode

  override fun saveMode(mode: AppMode) {
    this.mode = mode
  }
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
  syncEngine: SyncEngine = FakeSyncEngine(),
): ModeAwareMemosRepository =
  ModeAwareMemosRepository(
    appModeRepository = appModeRepo,
    offlineRepository = offlineRepo,
    demoRepository = demoRepo,
    memoCache = cache,
    offlineFirstRepository = OfflineFirstMemosRepository(cache, syncQueue, LocalWrites(FakeLocalTransaction)),
    syncEngine = syncEngine,
  )
