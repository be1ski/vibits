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
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

class SyncEngineImplTest {
  private val serverMemo = memo("memos/1", "server")
  private val cachedMemo = memo("memos/1", "old")
  private val conflictingUpdate =
    SyncOperation(id = "op-conflict", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "local", baseContent = "old")
  private val fittingUpdate = conflictingUpdate.copy(id = "op-update", baseContent = "server")
  private val create = SyncOperation(id = "op-create", type = SyncOperationType.CREATE, memoName = "memos/new", content = "new")
  private val question = SyncConflict(conflictingUpdate, setOf("op-conflict"), localMemo = null, serverMemo = serverMemo)
  private val server = FakeMemosServer(serverMemo)
  private val cache = FakeMemoCache(listOf(cachedMemo))
  private val queue = FakeSyncQueueRepository()

  private val everyKindOfSync: List<suspend SyncEngine.() -> SyncResult> =
    listOf(
      { performSync() },
      { resolveConflicts(listOf(question), ConflictChoice.KEEP_LOCAL) },
      { resolveConflicts(listOf(question), ConflictChoice.KEEP_SERVER) },
    )

  private fun engine(
    remoteSource: MemosRemoteSource = server,
    cache: MemoCache = this.cache,
    queue: SyncQueueRepository = this.queue,
    credentials: CredentialsRepository = FakeCredentialsRepository(Credentials("https://memos.example.com", "test-token")),
  ) = SyncDevice(remoteSource, cache, queue, credentials = credentials).engine

  // ========== A plain sync ==========

  @Test
  fun `when nothing is queued then the cache is replaced with the memos of the server`() =
    runTest {
      assertEquals(SyncResult.Success(listOf(serverMemo), conflicts = emptyList()), engine().performSync())
      assertEquals(listOf(serverMemo), cache.readMemos())
      assertEquals(1, cache.replaceCalls)
    }

  @Test
  fun `when operations are queued then they are sent and leave the queue and the list is fetched once`() =
    runTest {
      server.memos += memo("memos/2", "server too")
      queue.operations +=
        listOf(
          create,
          fittingUpdate,
          SyncOperation(id = "op-delete", type = SyncOperationType.DELETE, memoName = "memos/2", baseContent = "server too"),
        )

      val memos = engine().performSync().settledMemos()

      assertEquals(listOf("CREATE new", "UPDATE memos/1 local", "DELETE memos/2"), server.acceptedWrites)
      assertEquals(mapOf("memos/1" to "local", "memos/new" to "new"), memos.textsByName())
      assertEquals(emptyList(), queue.operations.toList())
      assertEquals(1, server.fetches)
    }

  @Test
  fun `when a sync failed after its first operation then the next one removes that before it asks for the list`() =
    runTest {
      everyKindOfSync.forEach { sync ->
        queue.operations.clear()
        queue.operations += listOf(create.copy(memoName = "memos/new-${server.fetches}"), create.copy(id = "op-later", content = "later"))
        server.refuse(failure = { MemosHttpException(503) }) { it == "CREATE later" }
        assertIs<SyncResult.Error>(engine().performSync())
        assertEquals(listOf(SyncOperationStatus.SYNCED, SyncOperationStatus.PENDING), queue.operations.map { it.status })
        var left: List<String>? = null
        server.beforeListReturns = { left = queue.operations.map { it.id } }

        assertIs<SyncResult.Error>(engine().sync())

        assertEquals(listOf("op-later"), left)
      }
    }

  // ========== The choices ==========

  @Test
  fun `when an operation was interrupted IN_PROGRESS then every kind of sync sends it`() =
    runTest {
      everyKindOfSync.forEach { sync ->
        server.acceptedWrites.clear()
        queue.operations += create.copy(memoName = "memos/new-${server.fetches}", status = SyncOperationStatus.IN_PROGRESS)

        engine().sync().settledMemos()

        assertEquals(listOf("CREATE new"), server.acceptedWrites)
        assertEquals(emptyList(), queue.operations.toList())
      }
    }

  @Test
  fun `when a remaining change cannot be sent after Keep server then Error has the version of the server and the change stays queued`() =
    runTest {
      queue.operations += listOf(conflictingUpdate, create)
      server.writeFailure = { RuntimeException("offline") }

      val result = assertIs<SyncResult.Error>(engine().resolveConflicts(listOf(question), ConflictChoice.KEEP_SERVER))

      assertEquals(mapOf("memos/1" to "server", "memos/new" to "new"), result.memos?.textsByName())
      assertEquals(emptyList(), result.conflicts)
      assertEquals(listOf(create), queue.operations.toList())
    }

  @Test
  fun `when the list cannot be fetched after a choice then Error has the memos of the choice and no judgement`() =
    runTest {
      val textAfter = mapOf(ConflictChoice.KEEP_LOCAL to "local", ConflictChoice.KEEP_SERVER to "old")
      server.listFailure = { RuntimeException("offline") }
      ConflictChoice.entries.forEach { choice ->
        queue.operations.clear()
        queue.operations += conflictingUpdate

        val result = assertIs<SyncResult.Error>(engine().resolveConflicts(listOf(question), choice))

        assertEquals(listOf(textAfter.getValue(choice)), result.memos?.map { it.content })
        assertNull(result.conflicts)
      }
    }

  // ========== Credentials ==========

  @Test
  fun `when credentials are missing or incomplete then every kind of sync returns NoCredentials and writes nothing`() =
    runTest {
      val interruptedUpdate = conflictingUpdate.copy(status = SyncOperationStatus.IN_PROGRESS)
      queue.operations += interruptedUpdate
      listOf(Credentials("", ""), Credentials("", "test-token"), Credentials("https://memos.example.com", "")).forEach { credentials ->
        everyKindOfSync.forEach { sync ->
          assertIs<SyncResult.NoCredentials>(engine(credentials = FakeCredentialsRepository(credentials)).sync())
        }
      }

      assertEquals(emptyList(), server.requests.toList())
      assertEquals(listOf(cachedMemo), cache.readMemos())
      assertEquals(listOf(interruptedUpdate), queue.operations.toList())
    }

  @Test
  fun `when credentials cannot be read then every kind of sync returns Error and writes nothing`() =
    runTest {
      val unreadableCredentials =
        object : CredentialsRepository by FakeCredentialsRepository() {
          override fun load(): Credentials = error("keychain locked")
        }
      val interruptedUpdate = conflictingUpdate.copy(status = SyncOperationStatus.IN_PROGRESS)
      queue.operations += interruptedUpdate

      everyKindOfSync.forEach { sync ->
        val result = assertIs<SyncResult.Error>(engine(credentials = unreadableCredentials).sync())

        assertEquals("keychain locked", result.exception?.message)
        assertNull(result.memos)
        assertNull(result.conflicts)
      }
      assertEquals(listOf(cachedMemo), cache.readMemos())
      assertEquals(listOf(interruptedUpdate), queue.operations.toList())
    }

  // ========== Failures ==========

  @Test
  fun `when the list cannot be fetched then a plain sync returns Error without memos and conflicts`() =
    runTest {
      server.listFailure = { RuntimeException("offline") }

      val result = assertIs<SyncResult.Error>(engine().performSync())

      assertEquals("offline", result.exception?.message)
      assertNull(result.memos)
      assertNull(result.conflicts)
    }

  @Test
  fun `when the first change cannot be judged then Error has the memos and no conflicts`() =
    runTest {
      queue.operations += conflictingUpdate
      var reads = 0
      val failure = IllegalStateException()
      val queueBrokenAtTheClaim =
        object : SyncQueueRepository by queue {
          override suspend fun getAllOperations(): List<SyncOperation> {
            reads += 1
            if (reads == 2) throw failure
            return queue.getAllOperations()
          }
        }

      val result = assertIs<SyncResult.Error>(engine(queue = queueBrokenAtTheClaim).performSync())

      assertSame(failure, result.exception)
      assertEquals(listOf("local"), result.memos?.map { it.content })
      assertNull(result.conflicts)
    }

  @Test
  fun `when interrupted operations cannot be reset then performSync returns Error`() =
    runTest {
      val failure = IllegalStateException("disk I/O error")
      val brokenQueue =
        object : SyncQueueRepository by queue {
          override suspend fun resetInProgressToPending() = throw failure
        }
      val interruptedUpdate = conflictingUpdate.copy(status = SyncOperationStatus.IN_PROGRESS)
      queue.operations += interruptedUpdate

      val result = engine(queue = brokenQueue).performSync()

      assertEquals(SyncResult.Error(failure, memos = null, conflicts = null), result)
      assertEquals(listOf(cachedMemo), cache.readMemos())
      assertEquals(listOf(interruptedUpdate), queue.operations.toList())
    }

  @Test
  fun `when the queue cannot be read after the fetch then only the reset is stored and Error has no memos`() =
    runTest {
      val failure = IllegalStateException("disk I/O error")
      val unreadableQueue =
        object : SyncQueueRepository by queue {
          override suspend fun getAllOperations(): List<SyncOperation> = throw failure
        }
      queue.operations += conflictingUpdate.copy(status = SyncOperationStatus.IN_PROGRESS)

      val result = engine(queue = unreadableQueue).performSync()

      assertEquals(SyncResult.Error(failure, memos = null, conflicts = null), result)
      assertEquals(listOf(cachedMemo), cache.readMemos())
      assertEquals(listOf(conflictingUpdate), queue.operations.toList())
      assertEquals(emptyList(), server.triedWrites)
    }

  @Test
  fun `when the memos cannot be read after a failed request then Error has no memos and the first exception`() =
    runTest {
      val cacheBrokenByTheRequest =
        object : MemoCache by cache {
          override suspend fun readMemos(): List<Memo> =
            if (server.triedWrites.isEmpty()) cache.readMemos() else throw IllegalStateException("disk I/O error")
        }
      queue.operations += create
      server.writeFailure = { RuntimeException("offline") }

      val result = assertIs<SyncResult.Error>(engine(cache = cacheBrokenByTheRequest).performSync())

      assertEquals("offline", result.exception?.message)
      assertNull(result.memos)
    }

  @Test
  fun `when a request is cancelled then CancellationException propagates from every kind of sync`() =
    runTest {
      server.listFailure = { CancellationException("cancelled") }

      everyKindOfSync.forEach { sync -> assertFailsWith<CancellationException> { engine().sync() } }
    }

  // ========== Pages ==========

  @Test
  fun `when the list has several pages then all are fetched and an empty one with a new token too`() =
    runTest {
      val emptyPage = MemosPage(memos = emptyList(), nextPageToken = "B")
      val source = PagedSource(page("memos/1", next = "A"), emptyPage, page("memos/2", next = null))

      val memos = engine(remoteSource = source).performSync().settledMemos()

      assertEquals(listOf(null, "A", "B"), source.requestedTokens)
      assertEquals(listOf("memos/1", "memos/2"), memos.map { it.name })
    }

  @Test
  fun `when the server repeats a page token then performSync returns Error and keeps the cache and the queue`() =
    runTest {
      val source = PagedSource(page("memos/1", next = "A"), page("memos/2", next = "B"), page("memos/3", next = "A"))
      queue.operations += create.copy(status = SyncOperationStatus.IN_PROGRESS)

      val result = engine(remoteSource = source).performSync()

      assertEquals("The server repeated a page token", assertIs<SyncResult.Error>(result).exception?.message)
      assertEquals(listOf(null, "A", "B"), source.requestedTokens)
      assertEquals(listOf(cachedMemo), cache.readMemos())
      assertEquals(listOf(create), queue.operations.toList())
    }

  private fun page(
    name: String,
    next: String?,
  ) = MemosPage(memos = listOf(memo(name, "content")), nextPageToken = next)

  private class PagedSource(
    private vararg val pages: MemosPage,
  ) : MemosRemoteSource by FakeMemosServer() {
    val requestedTokens = mutableListOf<String?>()

    override suspend fun listMemos(
      credentials: Credentials,
      pageSize: Int,
      pageToken: String?,
    ): MemosPage {
      requestedTokens += pageToken
      return pages[requestedTokens.lastIndex]
    }
  }
}
