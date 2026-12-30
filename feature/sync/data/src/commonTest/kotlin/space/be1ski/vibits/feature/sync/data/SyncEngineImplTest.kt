package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.memos.domain.repository.MemosPage
import space.be1ski.vibits.feature.memos.domain.repository.MemosRemoteSource
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class SyncEngineImplTest {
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
    val credentialsRepository = FakeCredentialsRepository(credentials)
    val syncQueue = FakeSyncQueueRepository()
    pendingOperations.forEach { syncQueue.operations.add(it) }

    val memoCache = FakeMemoCache(initialCachedMemos.toMutableList())
    val offlineFirstRepository = OfflineFirstMemosRepository(memoCache, syncQueue)

    val syncEngine =
      SyncEngineImpl(
        memosRemoteSource = remoteSource,
        credentialsRepository = credentialsRepository,
        syncQueue = syncQueue,
        offlineFirstRepository = offlineFirstRepository,
      )

    return Triple(syncEngine, memoCache, syncQueue)
  }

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
  fun `when performSync resets IN_PROGRESS operations to PENDING`() =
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
      val serverMemo = Memo(name = "memos/1", content = "server")
      val remoteSource = FakeMemosRemoteSource(memos = listOf(serverMemo))
      val (engine, _, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          pendingOperations = listOf(inProgressOp),
        )

      engine.performSync()

      assertTrue(syncQueue.resetInProgressCalls > 0)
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
      OfflineFirstMemosRepository(memoCache, syncQueue).deleteMemoLocally("local_123_456")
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
  fun `when forceServerSync ends in Conflict then cache holds the server version of dropped memos`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(memos = listOf(newerServerMemo, newerServerMemo2, newerServerMemo3))
      val (engine, cache, _) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localEditedMemo, localMemo4),
          pendingOperations = listOf(conflictingUpdate, serverDeletedUpdate, conflictingDelete, lateConflictingDelete),
        )

      val result = engine.forceServerSync(setOf("op-conflict", "op-gone", "op-deleted"))

      assertIs<SyncResult.Conflict>(result)
      assertEquals(
        mapOf("memos/1" to "server content", "memos/3" to "server content 3"),
        cache.readMemos().associate { it.name to it.content },
      )
    }

  @Test
  fun `when forceServerSync ends in Error then cache holds the server version of dropped memos`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource(memos = listOf(newerServerMemo), failWrites = true)
      val (engine, cache, _) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(localEditedMemo, localMemo4, localNewMemo),
          pendingOperations = listOf(conflictingUpdate, serverDeletedUpdate, unrelatedCreate),
        )

      val result = engine.forceServerSync(setOf("op-conflict", "op-gone"))

      assertIs<SyncResult.Error>(result)
      assertEquals(
        mapOf("memos/1" to "server content", "local_123_456" to "new memo"),
        cache.readMemos().associate { it.name to it.content },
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
      val (engine, cache, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          initialCachedMemos = listOf(Memo(name = "memos/1", content = "later local content")),
          pendingOperations = listOf(conflictingUpdate, laterUpdate),
        )

      val result = engine.forceServerSync(setOf("op-conflict"))

      assertIs<SyncResult.Error>(result)
      assertEquals(listOf("later local content"), cache.readMemos().map { it.content })
      assertEquals(listOf("op-later"), syncQueue.operations.map { it.id })
    }

  @Test
  fun `when forceServerSync cannot fetch server memos then keeps every pending operation`() =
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
      assertEquals(listOf("op-conflict", "op-create"), syncQueue.operations.map { it.id })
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
  fun `when the queue returns the local delete before the update then forceLocalSync does not create the memo again`() =
    runTest {
      val remoteSource = FakeMemosRemoteSource()
      val localDelete = SyncOperation(id = "op-delete", type = SyncOperationType.DELETE, memoName = "memos/4")
      val (engine, _, syncQueue) =
        createEngine(
          remoteSource = remoteSource,
          pendingOperations = listOf(localDelete, serverDeletedUpdate),
        )

      val result = engine.forceLocalSync()

      assertIs<SyncResult.Success>(result)
      assertEquals(0, remoteSource.createCalls)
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

      OfflineFirstMemosRepository(memoCache, syncQueue).deleteMemoLocally("local_123_456")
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

      OfflineFirstMemosRepository(memoCache, syncQueue).updateMemoLocally("local_123_456", "third text")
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

      assertIs<SyncResult.Error>(engine.forceLocalSync())

      val cachedMemo = cache.readMemos().single()
      val operation = syncQueue.operations.single()
      assertEquals("local content 4", cachedMemo.content)
      assertEquals(SyncOperationType.CREATE, operation.type)
      assertEquals(SyncOperationStatus.PENDING, operation.status)
      assertEquals("local content 4", operation.content)
      assertEquals(cachedMemo.name, operation.memoName)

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
  fun `when credentials cannot be read then performSync returns Error`() =
    runTest {
      val result = createEngineWithUnreadableCredentials().performSync()

      assertEquals("keychain locked", assertIs<SyncResult.Error>(result).exception?.message)
    }

  @Test
  fun `when credentials cannot be read then forceServerSync returns Error`() =
    runTest {
      val result = createEngineWithUnreadableCredentials().forceServerSync(emptySet())

      assertEquals("keychain locked", assertIs<SyncResult.Error>(result).exception?.message)
    }

  @Test
  fun `when credentials cannot be read then forceLocalSync returns Error`() =
    runTest {
      val result = createEngineWithUnreadableCredentials().forceLocalSync()

      assertEquals("keychain locked", assertIs<SyncResult.Error>(result).exception?.message)
    }

  @Test
  fun `when interrupted operations cannot be reset then performSync returns Error`() =
    runTest {
      val (engine, _, syncQueue) = createEngine()
      val failure = IllegalStateException("disk I/O error")
      syncQueue.resetInProgressFailure = failure

      val result = engine.performSync()

      assertEquals(SyncResult.Error("Sync could not start", failure), result)
    }

  private fun createEngineWithUnreadableCredentials(): SyncEngineImpl {
    val unreadableCredentials =
      object : CredentialsRepository by FakeCredentialsRepository() {
        override fun load(): Credentials = error("keychain locked")
      }
    val syncQueue = FakeSyncQueueRepository()
    return SyncEngineImpl(
      memosRemoteSource = FakeMemosRemoteSource(),
      credentialsRepository = unreadableCredentials,
      syncQueue = syncQueue,
      offlineFirstRepository = OfflineFirstMemosRepository(FakeMemoCache(), syncQueue),
    )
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
      val page1 = listOf(Memo(name = "memos/1", content = "page1"))
      val page2 = listOf(Memo(name = "memos/2", content = "page2"))
      val remoteSource = FakeMemosRemoteSource(pages = listOf(page1, page2))
      val (engine, _, _) = createEngine(remoteSource = remoteSource)

      val result = engine.performSync()

      assertIs<SyncResult.Success>(result)
      assertEquals(2, remoteSource.listCalls)
      assertEquals(2, result.syncedMemos.size)
    }

  // ========== Fake Implementations ==========

  private class FakeMemosRemoteSource(
    memos: List<Memo> = emptyList(),
    private val pages: List<List<Memo>>? = null,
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
    var listCalls = 0
      private set
    private var pageIndex = 0

    override suspend fun listMemos(
      pageSize: Int,
      pageToken: String?,
    ): MemosPage {
      listCalls++
      exceptionToThrow?.let { throw it }
      if (shouldFail) throw RuntimeException("Remote source error")

      if (pages != null) {
        val currentPage = pages[pageIndex]
        pageIndex++
        val nextToken = if (pageIndex < pages.size) "page-$pageIndex" else null
        return MemosPage(memos = currentPage, nextPageToken = nextToken)
      }

      return MemosPage(memos = serverMemos.toList(), nextPageToken = null)
    }

    override suspend fun createMemo(content: String): Memo {
      createCalls++
      if (shouldFail || failWrites) throw RuntimeException("Remote source error")
      return Memo(name = "memos/new-1", content = content).also { serverMemos += it }
    }

    override suspend fun updateMemo(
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

    override suspend fun deleteMemo(name: String) {
      deleteCalls++
      if (shouldFail || failWrites) throw RuntimeException("Remote source error")
      serverMemos.removeAll { it.name == name }
    }
  }

  private class FakeMemoCache(
    private val memos: MutableList<Memo> = mutableListOf(),
  ) : MemoCache {
    var replaceCalls = 0
      private set

    override suspend fun readMemos(): List<Memo> = memos.toList()

    override suspend fun replaceMemos(memos: List<Memo>) {
      replaceCalls++
      this.memos.clear()
      this.memos.addAll(memos)
    }

    override suspend fun upsertMemo(memo: Memo) {
      val index = memos.indexOfFirst { it.name == memo.name }
      if (index >= 0) {
        memos[index] = memo
      } else {
        memos.add(memo)
      }
    }

    override suspend fun deleteMemo(name: String) {
      memos.removeAll { it.name == name }
    }

    override suspend fun clear() {
      memos.clear()
    }
  }

  private class FakeSyncQueueRepository : SyncQueueRepository {
    val operations = mutableListOf<SyncOperation>()
    var resetInProgressCalls = 0
      private set
    var resetInProgressFailure: Exception? = null

    override suspend fun addOperation(operation: SyncOperation) {
      operations.add(operation)
    }

    override suspend fun getPendingOperations(): List<SyncOperation> = operations.filter { it.status == SyncOperationStatus.PENDING }

    override suspend fun getAllOperations(): List<SyncOperation> = operations.toList()

    override suspend fun updateStatus(
      id: String,
      status: SyncOperationStatus,
    ) {
      val index = operations.indexOfFirst { it.id == id }
      if (index >= 0) {
        operations[index] = operations[index].copy(status = status)
      }
    }

    override suspend fun updateMemoName(
      id: String,
      memoName: String,
    ) {
      val index = operations.indexOfFirst { it.id == id }
      if (index >= 0) {
        operations[index] = operations[index].copy(memoName = memoName)
      }
    }

    override suspend fun updateContent(
      id: String,
      content: String,
    ): Boolean {
      val index = operations.indexOfFirst { it.id == id && it.status == SyncOperationStatus.PENDING }
      if (index >= 0) {
        operations[index] = operations[index].copy(content = content)
        return true
      }
      return false
    }

    override suspend fun removeOperation(id: String) {
      operations.removeAll { it.id == id }
    }

    override suspend fun clearOperations(syncedOnly: Boolean) {
      if (syncedOnly) {
        operations.removeAll { it.status == SyncOperationStatus.SYNCED }
      } else {
        operations.clear()
      }
    }

    override suspend fun resetInProgressToPending() {
      resetInProgressCalls++
      resetInProgressFailure?.let { throw it }
      operations.replaceAll { op ->
        if (op.status == SyncOperationStatus.IN_PROGRESS) {
          op.copy(status = SyncOperationStatus.PENDING)
        } else {
          op
        }
      }
    }

    override fun observeSyncStatus(): Flow<SyncStatus> =
      flowOf(
        SyncStatus(
          pendingCount = operations.count { it.status == SyncOperationStatus.PENDING },
          failedCount = operations.count { it.status == SyncOperationStatus.FAILED },
        ),
      )

    override suspend fun getSyncStatus(): SyncStatus =
      SyncStatus(
        pendingCount = operations.count { it.status == SyncOperationStatus.PENDING },
        failedCount = operations.count { it.status == SyncOperationStatus.FAILED },
      )
  }
}
