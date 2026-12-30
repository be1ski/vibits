package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.memos.domain.repository.MemosPage
import space.be1ski.vibits.feature.memos.domain.repository.MemosRemoteSource
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class SyncEngineImplTest {
  private val localWrites = LocalWrites(FakeLocalTransaction)
  private val localEditedMemo = Memo(name = "memos/1", content = "local content")
  private val localNewMemo = Memo(name = "local_123_456", content = "new memo")
  private val newerServerMemo =
    Memo(name = "memos/1", content = "server content", updateTime = Instant.parse("2024-01-02T00:00:00Z"))
  private val conflictingUpdate =
    SyncOperation(
      id = "op-conflict",
      type = SyncOperationType.UPDATE,
      memoName = "memos/1",
      content = "local content",
      createdAt = Instant.parse("2024-01-01T00:00:00Z"),
    )
  private val unrelatedCreate =
    SyncOperation(
      id = "op-create",
      type = SyncOperationType.CREATE,
      memoName = "local_123_456",
      content = "new memo",
    )
  private val newerServerMemo2 =
    Memo(name = "memos/2", content = "server content 2", updateTime = Instant.parse("2024-01-02T00:00:00Z"))
  private val lateConflictingDelete =
    SyncOperation(
      id = "op-late",
      type = SyncOperationType.DELETE,
      memoName = "memos/2",
      createdAt = Instant.parse("2024-01-01T00:00:00Z"),
    )
  private val newerServerMemo3 =
    Memo(name = "memos/3", content = "server content 3", updateTime = Instant.parse("2024-01-02T00:00:00Z"))
  private val conflictingDelete =
    SyncOperation(
      id = "op-deleted",
      type = SyncOperationType.DELETE,
      memoName = "memos/3",
      createdAt = Instant.parse("2024-01-01T00:00:00Z"),
    )
  private val localMemo4 = Memo(name = "memos/4", content = "local content 4")
  private val serverDeletedUpdate =
    SyncOperation(
      id = "op-gone",
      type = SyncOperationType.UPDATE,
      memoName = "memos/4",
      content = "local content 4",
      createdAt = Instant.parse("2024-01-01T00:00:00Z"),
    )

  private fun createEngine(
    credentials: Credentials = Credentials(baseUrl = "https://memos.example.com", token = "test-token"),
    remoteSource: FakeMemosRemoteSource = FakeMemosRemoteSource(),
    initialCachedMemos: List<Memo> = emptyList(),
    pendingOperations: List<SyncOperation> = emptyList(),
  ): Triple<SyncEngineImpl, FakeMemoCache, FakeSyncQueueRepository> {
    val syncQueue = FakeSyncQueueRepository()
    syncQueue.operations += pendingOperations
    val memoCache = FakeMemoCache(initialCachedMemos)
    return Triple(createEngine(FakeCredentialsRepository(credentials), remoteSource, memoCache, syncQueue), memoCache, syncQueue)
  }

  private fun createEngine(
    credentialsRepository: CredentialsRepository,
    remoteSource: FakeMemosRemoteSource,
    memoCache: MemoCache,
    syncQueue: SyncQueueRepository,
  ) = SyncEngineImpl(
    memosRemoteSource = remoteSource,
    credentialsRepository = credentialsRepository,
    memoCache = memoCache,
    syncQueue = syncQueue,
    localWrites = localWrites,
    offlineFirstRepository = OfflineFirstMemosRepository(memoCache, syncQueue, localWrites),
  )

  // ========== performSync Tests ==========

  @Test
  fun `when performSync with no credentials then returns NoCredentials`() =
    runTest {
      val (engine, _, _) =
        createEngine(
          credentials = Credentials(baseUrl = "", token = ""),
        )

      val result = engine.performSync()

      assertIs<SyncResult.NoCredentials>(result)
    }

  @Test
  fun `when performSync with blank baseUrl then returns NoCredentials`() =
    runTest {
      val (engine, _, _) =
        createEngine(
          credentials = Credentials(baseUrl = "   ", token = "valid-token"),
        )

      val result = engine.performSync()

      assertIs<SyncResult.NoCredentials>(result)
    }

  @Test
  fun `when performSync with blank token then returns NoCredentials`() =
    runTest {
      val (engine, _, _) =
        createEngine(
          credentials = Credentials(baseUrl = "https://example.com", token = "   "),
        )

      val result = engine.performSync()

      assertIs<SyncResult.NoCredentials>(result)
    }

  @Test
  fun `when performSync with no pending operations then replaces local memos with server memos`() =
    runTest {
      val serverMemo = Memo(name = "memos/1", content = "server content")
      val remoteSource = FakeMemosRemoteSource(memos = listOf(serverMemo))
      val (engine, cache, _) =
        createEngine(
          remoteSource = remoteSource,
          pendingOperations = emptyList(),
        )

      val result = engine.performSync()

      assertIs<SyncResult.Success>(result)
      assertEquals(1, result.syncedMemos.size)
      assertEquals("memos/1", result.syncedMemos.first().name)
      assertEquals(1, cache.replaceCalls)
    }

  @Test
  fun `when performSync with pending CREATE operation then creates memo on server`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource()
      val (engine, _, _) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(Memo(name = "local_123_456", content = "new content")),
          pendingOperations =
            listOf(
              SyncOperation(
                id = "op-1",
                type = SyncOperationType.CREATE,
                memoName = "local_123_456",
                content = "new content",
                createdAt = Clock.System.now(),
                status = SyncOperationStatus.PENDING,
              ),
            ),
        )

      val result = engine.performSync()

      assertIs<SyncResult.Success>(result)
      assertTrue(remoteSource.createCalls > 0)
    }

  @Test
  fun `when performSync with api error then returns Error`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(shouldFail = true)
      val (engine, _, _) =
        createEngine(remoteSource = remoteSource)

      val result = engine.performSync()

      assertIs<SyncResult.Error>(result)
    }

  @Test
  fun `when an operation was interrupted IN_PROGRESS then every kind of sync sends it`() =
    runTest {
      val inProgressOp =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.UPDATE,
          memoName = "memos/1",
          content = "content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.IN_PROGRESS,
        )
      val syncs =
        listOf<suspend SyncEngineImpl.() -> SyncResult>(
          { performSync() },
          { forceServerSync(emptySet()) },
          { forceLocalSync() },
        )
      syncs.forEach { sync ->
        val remoteSource = FakeMemosRemoteSource(memos = listOf(Memo(name = "memos/1", content = "server")))
        val (engine, _, syncQueue) = createEngine(remoteSource = remoteSource, pendingOperations = listOf(inProgressOp))

        assertIs<SyncResult.Success>(engine.sync())

        assertEquals(1, remoteSource.updateCalls)
        assertEquals(emptyList(), syncQueue.operations.toList())
      }
    }

  @Test
  fun `when an UPDATE cannot be sent then next performSync sends it and keeps the local text`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(memos = listOf(Memo(name = "memos/1", content = "original")), failWrites = true)
      val pendingUpdate =
        SyncOperation(id = "op-1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "local content")
      val (engine, memoCache, _) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localEditedMemo),
          pendingOperations = listOf(pendingUpdate),
        )

      assertIs<SyncResult.Error>(engine.performSync())
      remoteSource.failWrites = false
      val result = engine.performSync()

      assertIs<SyncResult.Success>(result)
      assertEquals(listOf("local content"), result.syncedMemos.map { it.content })
      assertEquals(listOf("local content"), memoCache.readMemos().map { it.content })
    }

  @Test
  fun `when a new memo cannot be sent and is deleted then next performSync does not create it`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(failWrites = true)
      val (engine, memoCache, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localNewMemo),
          pendingOperations = listOf(unrelatedCreate),
        )

      assertIs<SyncResult.Error>(engine.performSync())
      OfflineFirstMemosRepository(memoCache, syncQueue, localWrites).deleteMemoLocally("local_123_456")
      remoteSource.failWrites = false
      val result = engine.performSync()

      assertIs<SyncResult.Success>(result)
      assertEquals(emptyList(), result.syncedMemos)
      assertEquals(emptyList(), syncQueue.operations.toList())
    }

  // ========== forceServerSync Tests ==========

  @Test
  fun `when forceServerSync with no credentials then returns NoCredentials`() =
    runTest {
      val (engine, _, _) =
        createEngine(
          credentials = Credentials(baseUrl = "", token = ""),
        )

      val result = engine.forceServerSync(emptySet())

      assertIs<SyncResult.NoCredentials>(result)
    }

  @Test
  fun `when forceServerSync with every pending operation given then discards them and replaces with server data`() =
    runTest {
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.UPDATE,
          memoName = "memos/1",
          content = "local content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      val serverMemo = Memo(name = "memos/1", content = "server content")
      val remoteSource = FakeMemosRemoteSource(memos = listOf(serverMemo))
      val (engine, cache, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          pendingOperations = listOf(operation),
        )

      val result = engine.forceServerSync(setOf("op-1"))

      assertIs<SyncResult.Success>(result)
      assertEquals(0, remoteSource.updateCalls)
      assertTrue(syncQueue.operations.isEmpty())
      assertEquals(1, cache.replaceCalls)
    }

  @Test
  fun `when forceServerSync with api error then returns Error`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(shouldFail = true)
      val (engine, _, _) =
        createEngine(remoteSource = remoteSource)

      val result = engine.forceServerSync(emptySet())

      assertIs<SyncResult.Error>(result)
    }

  @Test
  fun `when forceServerSync then discards only given operations and sends the rest`() =
    runTest {
      val unrelatedUpdate =
        SyncOperation(id = "op-update", type = SyncOperationType.UPDATE, memoName = "memos/5", content = "edited 5")
      val unrelatedDelete = SyncOperation(id = "op-delete", type = SyncOperationType.DELETE, memoName = "memos/6")
      val remoteSource =
        FakeMemosRemoteSource(
          memos =
            listOf(
              newerServerMemo,
              Memo(name = "memos/5", content = "server 5"),
              Memo(name = "memos/6", content = "server 6"),
            ),
        )
      val (engine, cache, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localEditedMemo, localNewMemo, Memo(name = "memos/5", content = "edited 5")),
          pendingOperations = listOf(conflictingUpdate, unrelatedCreate, unrelatedUpdate, unrelatedDelete),
        )

      val result = engine.forceServerSync(setOf("op-conflict"))

      assertIs<SyncResult.Success>(result)
      assertEquals(1, remoteSource.createCalls)
      assertEquals(1, remoteSource.updateCalls)
      assertEquals(1, remoteSource.deleteCalls)
      val expectedMemos = mapOf("memos/1" to "server content", "memos/5" to "edited 5", "memos/new-1" to "new memo")
      assertEquals(expectedMemos, result.syncedMemos.associate { it.name to it.content })
      assertEquals(expectedMemos, cache.readMemos().associate { it.name to it.content })
      assertTrue(syncQueue.operations.isEmpty())
    }

  @Test
  fun `when forceServerSync ends in Conflict then its memos hold the server version of dropped memos`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(memos = listOf(newerServerMemo, newerServerMemo2, newerServerMemo3))
      val (engine, _, _) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localEditedMemo, localMemo4),
          pendingOperations = listOf(conflictingUpdate, serverDeletedUpdate, conflictingDelete, lateConflictingDelete),
        )

      val result = engine.forceServerSync(setOf("op-conflict", "op-gone", "op-deleted"))

      assertIs<SyncResult.Conflict>(result)
      assertEquals(
        mapOf("memos/1" to "server content", "memos/3" to "server content 3"),
        result.memos.associate { it.name to it.content },
      )
    }

  @Test
  fun `when forceServerSync ends in Error then its memos hold the server version of dropped memos`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(memos = listOf(newerServerMemo), failWrites = true)
      val (engine, _, _) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localEditedMemo, localMemo4, localNewMemo),
          pendingOperations = listOf(conflictingUpdate, serverDeletedUpdate, unrelatedCreate),
        )

      val result = engine.forceServerSync(setOf("op-conflict", "op-gone"))

      assertIs<SyncResult.Error>(result)
      assertEquals(
        mapOf("memos/1" to "server content", "local_123_456" to "new memo"),
        result.memos?.associate { it.name to it.content },
      )
    }

  @Test
  fun `when a dropped memo still has a pending operation then forceServerSync keeps its local version`() =
    runTest {
      val laterUpdate =
        SyncOperation(
          id = "op-later",
          type = SyncOperationType.UPDATE,
          memoName = "memos/1",
          content = "later local content",
          createdAt = Instant.parse("2024-01-03T00:00:00Z"),
        )
      val remoteSource = FakeMemosRemoteSource(memos = listOf(newerServerMemo), failWrites = true)
      val (engine, _, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(Memo(name = "memos/1", content = "later local content")),
          pendingOperations = listOf(conflictingUpdate, laterUpdate),
        )

      val result = engine.forceServerSync(setOf("op-conflict"))

      assertIs<SyncResult.Error>(result)
      assertEquals(listOf("later local content"), result.memos?.map { it.content })
      assertEquals(listOf("op-later"), syncQueue.operations.map { it.id })
    }

  @Test
  fun `when forceServerSync cannot fetch server memos then keeps every operation outside the choice`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(shouldFail = true)
      val (engine, _, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localEditedMemo, localNewMemo),
          pendingOperations = listOf(conflictingUpdate, unrelatedCreate),
        )

      val result = engine.forceServerSync(setOf("op-conflict"))

      assertIs<SyncResult.Error>(result)
      assertEquals(listOf("op-create"), syncQueue.operations.map { it.id })
    }

  @Test
  fun `when forceServerSync cannot send a remaining operation then returns Error and keeps it queued`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(memos = listOf(newerServerMemo), failWrites = true)
      val (engine, _, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localEditedMemo, localNewMemo),
          pendingOperations = listOf(conflictingUpdate, unrelatedCreate),
        )

      val result = engine.forceServerSync(setOf("op-conflict"))

      assertIs<SyncResult.Error>(result)
      assertEquals(listOf("op-create"), syncQueue.operations.map { it.id })
    }

  @Test
  fun `when forceServerSync finds a conflict outside the given operations then returns Conflict and keeps it queued`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(memos = listOf(newerServerMemo, newerServerMemo2))
      val (engine, _, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localEditedMemo),
          pendingOperations = listOf(conflictingUpdate, lateConflictingDelete),
        )

      val result = engine.forceServerSync(setOf("op-conflict"))

      assertIs<SyncResult.Conflict>(result)
      assertEquals(listOf("op-late"), result.conflicts.map { it.operation.id })
      assertEquals(listOf("op-late"), syncQueue.operations.map { it.id })
      assertEquals(0, remoteSource.deleteCalls)
    }

  // ========== forceLocalSync Tests ==========

  @Test
  fun `when forceLocalSync with no credentials then returns NoCredentials`() =
    runTest {
      val (engine, _, _) =
        createEngine(
          credentials = Credentials(baseUrl = "", token = ""),
        )

      val result = engine.forceLocalSync()

      assertIs<SyncResult.NoCredentials>(result)
    }

  @Test
  fun `when forceLocalSync then applies all pending operations`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource()
      val operation =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.CREATE,
          memoName = "local_123_456",
          content = "local content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      val (engine, _, _) =
        createEngine(
          remoteSource = remoteSource,
          pendingOperations = listOf(operation),
        )

      val result = engine.forceLocalSync()

      assertIs<SyncResult.Success>(result)
      assertTrue(remoteSource.createCalls > 0)
    }

  @Test
  fun `when forceLocalSync with api error then returns Error`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(shouldFail = true)
      val (engine, _, _) =
        createEngine(remoteSource = remoteSource)

      val result = engine.forceLocalSync()

      assertIs<SyncResult.Error>(result)
    }

  @Test
  fun `when forceLocalSync and the server has no such memo then creates it again with the local text`() =
    runTest {
      val (engine, cache, syncQueue) =
        createEngine(
          initialCachedMemos = listOf(localMemo4),
          pendingOperations = listOf(serverDeletedUpdate),
        )

      val result = engine.forceLocalSync()

      assertIs<SyncResult.Success>(result)
      assertEquals(listOf("local content 4"), result.syncedMemos.map { it.content })
      assertEquals(listOf("local content 4"), cache.readMemos().map { it.content })
      assertEquals(emptyList(), syncQueue.operations.toList())
    }

  @Test
  fun `when forceLocalSync with several updates of a memo missing on the server then creates one memo with the last text`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource()
      val lastUpdate = serverDeletedUpdate.copy(id = "op-last", content = "last text")
      val (engine, _, _) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localMemo4.copy(content = "last text")),
          pendingOperations = listOf(serverDeletedUpdate, lastUpdate),
        )

      val result = engine.forceLocalSync()

      assertIs<SyncResult.Success>(result)
      assertEquals(listOf("last text"), result.syncedMemos.map { it.content })
      assertEquals(1, remoteSource.createCalls)
    }

  @Test
  fun `when forceLocalSync with an unsent memo and its later update then creates one memo with the last text`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource()
      val laterUpdate =
        SyncOperation(id = "op-later", type = SyncOperationType.UPDATE, memoName = "local_123_456", content = "last text")
      val (engine, cache, _) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localNewMemo.copy(content = "last text")),
          pendingOperations = listOf(unrelatedCreate, laterUpdate),
        )

      val result = engine.forceLocalSync()

      assertIs<SyncResult.Success>(result)
      assertEquals(listOf("last text"), result.syncedMemos.map { it.content })
      assertEquals(listOf("last text"), cache.readMemos().map { it.content })
      assertEquals(1, remoteSource.createCalls)
    }

  @Test
  fun `when forceLocalSync with a memo missing on the server and deleted locally then does not create it again`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource()
      val localDelete = SyncOperation(id = "op-delete", type = SyncOperationType.DELETE, memoName = "memos/4")
      val (engine, cache, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          pendingOperations = listOf(serverDeletedUpdate, localDelete),
        )

      val result = engine.forceLocalSync()

      assertIs<SyncResult.Success>(result)
      assertEquals(0, remoteSource.createCalls)
      assertEquals(emptyList(), cache.readMemos())
      assertEquals(emptyList(), syncQueue.operations.toList())
    }

  @Test
  fun `when a new memo with an update queued after its CREATE was sent is deleted then forceLocalSync creates nothing`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource()
      val updateAfterCreate =
        SyncOperation(id = "op-update", type = SyncOperationType.UPDATE, memoName = "local_123_456", content = "edited memo")
      val (engine, memoCache, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localNewMemo.copy(content = "edited memo")),
          pendingOperations = listOf(updateAfterCreate),
        )

      OfflineFirstMemosRepository(memoCache, syncQueue, localWrites).deleteMemoLocally("local_123_456")
      val result = engine.forceLocalSync()

      assertIs<SyncResult.Success>(result)
      assertEquals(0, remoteSource.createCalls)
      assertEquals(emptyList(), syncQueue.operations.toList())
    }

  @Test
  fun `when an unsent memo is edited again after its queued update then forceLocalSync creates it with the last text`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource()
      val olderUpdate =
        SyncOperation(id = "op-older", type = SyncOperationType.UPDATE, memoName = "local_123_456", content = "second text")
      val (engine, memoCache, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localNewMemo.copy(content = "second text")),
          pendingOperations = listOf(unrelatedCreate, olderUpdate),
        )

      OfflineFirstMemosRepository(memoCache, syncQueue, localWrites).updateMemoLocally("local_123_456", "third text")
      val result = engine.forceLocalSync()

      assertIs<SyncResult.Success>(result)
      assertEquals(listOf("third text"), result.syncedMemos.map { it.content })
      assertEquals(listOf("third text"), memoCache.readMemos().map { it.content })
      assertEquals(1, remoteSource.createCalls)
    }

  @Test
  fun `when a memo missing on the server cannot be created then its text waits for the next performSync`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(failWrites = true)
      val (engine, cache, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localMemo4),
          pendingOperations = listOf(serverDeletedUpdate),
        )

      val memo = assertIs<SyncResult.Error>(engine.forceLocalSync()).memos?.single()

      val operation = syncQueue.operations.single()
      assertEquals("local content 4", memo?.content)
      assertEquals(SyncOperationType.CREATE, operation.type)
      assertEquals(SyncOperationStatus.PENDING, operation.status)
      assertEquals("local content 4", operation.content)
      assertEquals(memo?.name, operation.memoName)

      remoteSource.failWrites = false
      val result = engine.performSync()

      assertIs<SyncResult.Success>(result)
      assertEquals(listOf("local content 4"), result.syncedMemos.map { it.content })
      assertEquals(listOf("local content 4"), cache.readMemos().map { it.content })
    }

  @Test
  fun `when forceLocalSync cannot fetch server memos then keeps the queue and the cache`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(exceptionToThrow = RuntimeException("list unavailable"))
      val (engine, cache, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localMemo4),
          pendingOperations = listOf(serverDeletedUpdate),
        )

      val result = engine.forceLocalSync()

      assertIs<SyncResult.Error>(result)
      assertEquals(listOf(serverDeletedUpdate), syncQueue.operations.toList())
      assertEquals(listOf(localMemo4), cache.readMemos())
    }

  @Test
  fun `when forceLocalSync and the server has the memo then sends an UPDATE`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(memos = listOf(newerServerMemo))
      val (engine, _, _) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localEditedMemo),
          pendingOperations = listOf(conflictingUpdate),
        )

      val result = engine.forceLocalSync()

      assertIs<SyncResult.Success>(result)
      assertEquals(mapOf("memos/1" to "local content"), result.syncedMemos.associate { it.name to it.content })
      assertEquals(1, remoteSource.updateCalls)
      assertEquals(0, remoteSource.createCalls)
    }

  // ========== isSyncing Tests ==========

  @Test
  fun `when not syncing then isSyncing is false`() =
    runTest {
      val (engine, _, _) = createEngine()

      assertFalse(engine.isSyncing)
    }

  // ========== Conflict Detection Tests ==========

  @Test
  fun `when performSync with conflicts then returns Conflict`() =
    runTest {
      val oldTimestamp = kotlin.time.Instant.parse("2024-01-01T00:00:00Z")
      val localMemo = Memo(name = "memos/1", content = "local content")
      val pendingUpdate =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.UPDATE,
          memoName = "memos/1",
          content = "local content",
          createdAt = oldTimestamp,
          status = SyncOperationStatus.PENDING,
        )
      val serverMemo =
        Memo(
          name = "memos/1",
          content = "server",
          updateTime = kotlin.time.Instant.parse("2024-01-02T00:00:00Z"),
        )
      val remoteSource = FakeMemosRemoteSource(memos = listOf(serverMemo))
      val (engine, _, _) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localMemo),
          pendingOperations = listOf(pendingUpdate),
        )

      val result = engine.performSync()

      assertIs<SyncResult.Conflict>(result)
      assertTrue(result.conflicts.isNotEmpty())
    }

  @Test
  fun `when performSync with pending DELETE operation then deletes on server`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource()
      val pendingDelete =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.DELETE,
          memoName = "memos/1",
          content = null,
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      val (engine, _, _) =
        createEngine(
          remoteSource = remoteSource,
          pendingOperations = listOf(pendingDelete),
        )

      val result = engine.performSync()

      assertIs<SyncResult.Success>(result)
      assertTrue(remoteSource.deleteCalls > 0)
    }

  @Test
  fun `when performSync with pending UPDATE operation then updates on server`() =
    runTest {
      val remoteSource =
        FakeMemosRemoteSource(
          memos = listOf(Memo(name = "memos/1", content = "original")),
        )
      val pendingUpdate =
        SyncOperation(
          id = "op-1",
          type = SyncOperationType.UPDATE,
          memoName = "memos/1",
          content = "updated content",
          createdAt = Clock.System.now(),
          status = SyncOperationStatus.PENDING,
        )
      val localMemo = Memo(name = "memos/1", content = "updated content")
      val (engine, _, _) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localMemo),
          pendingOperations = listOf(pendingUpdate),
        )

      val result = engine.performSync()

      assertIs<SyncResult.Success>(result)
      assertTrue(remoteSource.updateCalls > 0)
    }

  // ========== Local Storage Failure Tests ==========

  @Test
  fun `when credentials cannot be read then performSync returns Error`() = assertUnreadableCredentialsEndInError { performSync() }

  @Test
  fun `when credentials cannot be read then forceServerSync returns Error`() =
    assertUnreadableCredentialsEndInError { forceServerSync(setOf("op-conflict")) }

  @Test
  fun `when credentials cannot be read then forceLocalSync returns Error`() = assertUnreadableCredentialsEndInError { forceLocalSync() }

  @Test
  fun `when there are no credentials then nothing is written`() =
    runTest {
      val interruptedUpdate = conflictingUpdate.copy(status = SyncOperationStatus.IN_PROGRESS)
      val (engine, cache, syncQueue) =
        createEngine(
          credentials = Credentials(baseUrl = "", token = ""),
          initialCachedMemos = listOf(localEditedMemo),
          pendingOperations = listOf(interruptedUpdate),
        )

      assertIs<SyncResult.NoCredentials>(engine.forceServerSync(setOf("op-conflict")))

      assertEquals(listOf(localEditedMemo), cache.readMemos())
      assertEquals(listOf(interruptedUpdate), syncQueue.operations.toList())
    }

  @Test
  fun `when interrupted operations cannot be reset then performSync returns Error`() =
    runTest {
      val failure = IllegalStateException("disk I/O error")
      val memoCache = FakeMemoCache(listOf(localEditedMemo))
      val syncQueue = FakeSyncQueueRepository()
      val brokenQueue =
        object : SyncQueueRepository by syncQueue {
          override suspend fun resetInProgressToPending() = throw failure
        }
      val interruptedUpdate = conflictingUpdate.copy(status = SyncOperationStatus.IN_PROGRESS)
      syncQueue.operations += interruptedUpdate

      val result = createEngine(filledCredentials(), FakeMemosRemoteSource(), memoCache, brokenQueue).performSync()

      assertEquals(SyncResult.Error("disk I/O error", failure, memos = null), result)
      assertEquals(listOf(localEditedMemo), memoCache.readMemos())
      assertEquals(listOf(interruptedUpdate), syncQueue.operations.toList())
    }

  @Test
  fun `when the queue cannot be read after the fetch then only the reset is stored and Error has no memos`() =
    runTest {
      val failure = IllegalStateException("disk I/O error")
      val memoCache = FakeMemoCache(listOf(localEditedMemo))
      val syncQueue = FakeSyncQueueRepository()
      val unreadableQueue =
        object : SyncQueueRepository by syncQueue {
          override suspend fun getPendingOperations(): List<SyncOperation> = throw failure

          override suspend fun getAllOperations(): List<SyncOperation> = throw failure
        }
      syncQueue.operations += conflictingUpdate.copy(status = SyncOperationStatus.IN_PROGRESS)
      val remoteSource = FakeMemosRemoteSource(memos = listOf(newerServerMemo))

      val result = createEngine(filledCredentials(), remoteSource, memoCache, unreadableQueue).performSync()

      assertEquals(SyncResult.Error("disk I/O error", failure, memos = null), result)
      assertEquals(listOf(localEditedMemo), memoCache.readMemos())
      assertEquals(listOf(conflictingUpdate), syncQueue.operations.toList())
      assertEquals(0, remoteSource.updateCalls)
    }

  @Test
  fun `when the memos cannot be read after a failed request then Error has no memos and the first exception`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(failWrites = true)
      val cache = FakeMemoCache()
      val cacheBrokenByTheRequest =
        object : MemoCache by cache {
          override suspend fun readMemos(): List<Memo> =
            if (remoteSource.createCalls == 0) cache.readMemos() else throw IllegalStateException("disk I/O error")
        }
      val syncQueue = FakeSyncQueueRepository()
      syncQueue.operations += unrelatedCreate

      val result = createEngine(filledCredentials(), remoteSource, cacheBrokenByTheRequest, syncQueue).performSync()

      assertIs<SyncResult.Error>(result)
      assertEquals("Remote source error", result.exception?.message)
      assertNull(result.memos)
    }

  private fun filledCredentials() = FakeCredentialsRepository(Credentials(baseUrl = "https://memos.example.com", token = "test-token"))

  private fun assertUnreadableCredentialsEndInError(sync: suspend SyncEngineImpl.() -> SyncResult) =
    runTest {
      val unreadableCredentials =
        object : CredentialsRepository by FakeCredentialsRepository() {
          override fun load(): Credentials = error("keychain locked")
        }
      val memoCache = FakeMemoCache(listOf(localEditedMemo))
      val syncQueue = FakeSyncQueueRepository()
      val interruptedUpdate = conflictingUpdate.copy(status = SyncOperationStatus.IN_PROGRESS)
      syncQueue.operations += interruptedUpdate

      val result = createEngine(unreadableCredentials, FakeMemosRemoteSource(), memoCache, syncQueue).sync()

      assertIs<SyncResult.Error>(result)
      assertEquals("keychain locked", result.exception?.message)
      assertNull(result.memos)
      assertEquals(listOf(localEditedMemo), memoCache.readMemos())
      assertEquals(listOf(interruptedUpdate), syncQueue.operations.toList())
    }

  // ========== Cancellation Tests ==========

  @Test
  fun `when performSync cancelled then CancellationException propagates`() =
    runTest {
      val cancellingSource =
        FakeMemosRemoteSource(exceptionToThrow = CancellationException("cancelled"))
      val (engine, _, _) = createEngine(remoteSource = cancellingSource)

      assertFailsWith<CancellationException> {
        engine.performSync()
      }
    }

  @Test
  fun `when forceServerSync cancelled then CancellationException propagates`() =
    runTest {
      val cancellingSource =
        FakeMemosRemoteSource(exceptionToThrow = CancellationException("cancelled"))
      val (engine, _, _) = createEngine(remoteSource = cancellingSource)

      assertFailsWith<CancellationException> {
        engine.forceServerSync(emptySet())
      }
    }

  @Test
  fun `when forceLocalSync cancelled then CancellationException propagates`() =
    runTest {
      val cancellingSource =
        FakeMemosRemoteSource(exceptionToThrow = CancellationException("cancelled"))
      val (engine, _, _) = createEngine(remoteSource = cancellingSource)

      assertFailsWith<CancellationException> {
        engine.forceLocalSync()
      }
    }

  // ========== Pagination Tests ==========

  @Test
  fun `when performSync with pagination then fetches all pages`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(pages = listOf(page("memos/1", next = "A"), page("memos/2", next = null)))
      val (engine, _, _) = createEngine(remoteSource = remoteSource)

      val result = engine.performSync()

      assertIs<SyncResult.Success>(result)
      assertEquals(listOf(null, "A"), remoteSource.requestedTokens)
      assertEquals(listOf("memos/1", "memos/2"), result.syncedMemos.map { it.name })
    }

  @Test
  fun `when the server repeats a page token then performSync returns Error and keeps the cache and the queue`() =
    runTest {
      val remoteSource =
        FakeMemosRemoteSource(
          pages = listOf(page("memos/1", next = "A"), page("memos/2", next = "B"), page("memos/3", next = "A")),
        )
      val interruptedCreate = unrelatedCreate.copy(status = SyncOperationStatus.IN_PROGRESS)
      val (engine, cache, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localEditedMemo),
          pendingOperations = listOf(interruptedCreate),
        )

      val result = engine.performSync()

      assertEquals("The server repeated a page token", assertIs<SyncResult.Error>(result).message)
      assertEquals(listOf(null, "A", "B"), remoteSource.requestedTokens)
      assertEquals(listOf(localEditedMemo), cache.readMemos())
      assertEquals(listOf(unrelatedCreate), syncQueue.operations.toList())
    }

  @Test
  fun `when the server repeats a page token after the changes were sent then performSync returns Error`() =
    runTest {
      val remoteSource =
        FakeMemosRemoteSource(
          pages =
            listOf(page("memos/1", next = null)) +
              listOf(page("memos/1", next = "A"), page("memos/2", next = "B"), page("memos/3", next = "A")),
        )
      val (engine, cache, _) = createEngine(remoteSource = remoteSource, pendingOperations = listOf(unrelatedCreate))

      val result = engine.performSync()

      assertEquals("The server repeated a page token", assertIs<SyncResult.Error>(result).message)
      assertEquals(listOf(null, null, "A", "B"), remoteSource.requestedTokens)
      assertEquals(1, remoteSource.createCalls)
      assertTrue(Memo(name = "memos/new-1", content = "new memo") in cache.readMemos())
    }

  @Test
  fun `when a page has no memos but a new token then performSync requests the next page`() =
    runTest {
      val remoteSource =
        FakeMemosRemoteSource(
          pages = listOf(MemosPage(memos = emptyList(), nextPageToken = "A"), page("memos/2", next = null)),
        )
      val (engine, _, _) = createEngine(remoteSource = remoteSource)

      val result = engine.performSync()

      assertEquals(listOf("memos/2"), assertIs<SyncResult.Success>(result).syncedMemos.map { it.name })
    }

  @Test
  fun `when both fetches of a sync get the same page tokens then performSync succeeds`() =
    runTest {
      val twoPages = listOf(page("memos/1", next = "A"), page("memos/2", next = null))
      val remoteSource = FakeMemosRemoteSource(pages = twoPages + twoPages)
      val (engine, _, _) = createEngine(remoteSource = remoteSource, pendingOperations = listOf(unrelatedCreate))

      assertIs<SyncResult.Success>(engine.performSync())
      assertEquals(listOf(null, "A", null, "A"), remoteSource.requestedTokens)
    }

  private fun page(
    name: String,
    next: String?,
  ) = MemosPage(memos = listOf(Memo(name = name, content = "content")), nextPageToken = next)

  // ========== Fake Implementations ==========

  private class FakeMemosRemoteSource(
    memos: List<Memo> = emptyList(),
    private val pages: List<MemosPage>? = null,
    private val shouldFail: Boolean = false,
    var failWrites: Boolean = false,
    private val exceptionToThrow: Exception? = null,
  ) : MemosRemoteSource {
    private val serverMemos = memos.toMutableList()
    var createCalls = 0
      private set
    var updateCalls = 0
      private set
    var deleteCalls = 0
      private set
    val requestedTokens = mutableListOf<String?>()

    override suspend fun listMemos(
      credentials: Credentials,
      pageSize: Int,
      pageToken: String?,
    ): MemosPage {
      requestedTokens += pageToken
      exceptionToThrow?.let { throw it }
      if (shouldFail) throw RuntimeException("Remote source error")

      return if (pages == null) MemosPage(memos = serverMemos.toList(), nextPageToken = null) else pages[requestedTokens.lastIndex]
    }

    override suspend fun createMemo(
      credentials: Credentials,
      content: String,
    ): Memo {
      createCalls++
      if (shouldFail || failWrites) throw RuntimeException("Remote source error")
      return Memo(name = "memos/new-1", content = content).also { serverMemos += it }
    }

    override suspend fun updateMemo(
      credentials: Credentials,
      name: String,
      content: String,
    ): Memo {
      updateCalls++
      if (shouldFail || failWrites) throw RuntimeException("Remote source error")
      if (serverMemos.none { it.name == name }) throw MemosHttpException(404)
      return Memo(name = name, content = content).also { updated ->
        serverMemos.replaceAll { if (it.name == name) updated else it }
      }
    }

    override suspend fun deleteMemo(
      credentials: Credentials,
      name: String,
    ) {
      deleteCalls++
      if (shouldFail || failWrites) throw RuntimeException("Remote source error")
      serverMemos.removeAll { it.name == name }
    }
  }
}
