package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.joinAll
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class SyncLocalStoreTest {
  private val june = Instant.parse("2026-06-01T08:00:00Z")
  private val july = Instant.parse("2026-07-01T08:00:00Z")
  private val august = Instant.parse("2026-08-01T08:00:00Z")
  private val stored = Memo(name = "memos/1", content = "Stored", createTime = june, updateTime = june)
  private val rejectedCreate =
    operation("op-rejected", SyncOperationType.CREATE, "memos/1", "New").copy(status = SyncOperationStatus.FAILED)
  private val queue = FakeSyncQueueRepository()
  private val localWrites = LocalWrites(FakeLocalTransaction)

  private fun localStore(
    cache: MemoCache = FakeMemoCache(),
    queue: SyncQueueRepository = this.queue,
  ) = SyncLocalStore(cache, queue, localWrites, generation = 0)

  private fun repository(
    cache: MemoCache,
    queue: SyncQueueRepository = this.queue,
  ) = OfflineFirstMemosRepository(cache, queue, localWrites)

  // ========== Sending ==========

  @Test
  fun `when a waiting operation is claimed then it is IN_PROGRESS and returned`() =
    runTest {
      queue.operations += operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited")

      val claimed = localStore().claimOperation("op-1")

      assertEquals("Edited", claimed?.content)
      assertEquals(SyncOperationStatus.IN_PROGRESS, claimed?.status)
      assertEquals(listOf(claimed), queue.operations.toList<SyncOperation?>())
    }

  @Test
  fun `when a removed operation is claimed then nothing is returned`() =
    runTest {
      assertNull(localStore().claimOperation("op-gone"))
      assertEquals(emptyList(), queue.operations.toList())
    }

  @Test
  fun `when an UPDATE or a DELETE has a later unsent operation of its memo then a claim removes it and returns nothing`() =
    runTest {
      val update = operation("op-update", SyncOperationType.UPDATE, "memos/1", "Edited")
      val delete = operation("op-delete", SyncOperationType.DELETE, "memos/1", null)
      val lastUpdate = operation("op-last", SyncOperationType.UPDATE, "memos/1", "Last")
      listOf(update to lastUpdate, update to delete, delete to lastUpdate).forEach { (overridden, last) ->
        queue.operations.clear()
        queue.operations += listOf(overridden, last)

        assertNull(localStore().claimOperation(overridden.id), "$overridden")

        assertEquals(listOf(last), queue.operations.toList())
      }
    }

  @Test
  fun `when the later operation is sent, rejected, empty or of another memo then a claim returns the operation`() =
    runTest {
      val update = operation("op-update", SyncOperationType.UPDATE, "memos/1", "Edited")
      listOf(
        operation("op-later", SyncOperationType.UPDATE, "memos/1", "Sent").copy(status = SyncOperationStatus.SYNCED),
        operation("op-later", SyncOperationType.UPDATE, "memos/1", "Rejected").copy(status = SyncOperationStatus.FAILED),
        operation("op-later", SyncOperationType.UPDATE, "memos/1", null),
        operation("op-later", SyncOperationType.UPDATE, "memos/2", "Another memo"),
      ).forEach { later ->
        queue.operations.clear()
        queue.operations += listOf(update, later)

        assertEquals("Edited", localStore().claimOperation("op-update")?.content, "$later")
      }
    }

  @Test
  fun `when the last unsent operation of a memo is a DELETE then a claim removes its CREATE and returns nothing`() =
    runTest {
      val create = operation("op-create", SyncOperationType.CREATE, "memos/new", "New")
      val update = operation("op-update", SyncOperationType.UPDATE, "memos/new", "Edited")
      val delete = operation("op-delete", SyncOperationType.DELETE, "memos/new", null)
      listOf(listOf(delete), listOf(update, delete), listOf(delete, update, delete.copy(id = "op-last"))).forEach { later ->
        queue.operations.clear()
        queue.operations += listOf(create) + later

        assertNull(localStore().claimOperation("op-create"), "$later")

        assertEquals(later, queue.operations.toList())
      }
    }

  @Test
  fun `when the last unsent operation of a memo is not a DELETE then a claim returns its CREATE with its own text`() =
    runTest {
      val create = operation("op-create", SyncOperationType.CREATE, "memos/new", "New")
      val update = operation("op-update", SyncOperationType.UPDATE, "memos/new", "Edited")
      val delete = operation("op-delete", SyncOperationType.DELETE, "memos/new", null)
      listOf(
        emptyList(),
        listOf(update),
        listOf(delete, update),
        listOf(delete.copy(memoName = "memos/2")),
        listOf(delete.copy(status = SyncOperationStatus.FAILED)),
        listOf(delete.copy(status = SyncOperationStatus.SYNCED)),
      ).forEach { later ->
        queue.operations.clear()
        queue.operations += listOf(create) + later

        assertEquals("New", localStore().claimOperation("op-create")?.content, "$later")

        assertEquals(listOf(create.copy(status = SyncOperationStatus.IN_PROGRESS)) + later, queue.operations.toList())
      }
    }

  @Test
  fun `when a CREATE is completed then the server memo is stored`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val create = operation("op-1", SyncOperationType.CREATE, "memos/new", "New").copy(status = SyncOperationStatus.IN_PROGRESS)
      queue.operations += create
      val serverMemo = Memo(name = "memos/new", content = "New", createTime = july, updateTime = july)

      localStore(cache).completeOperation(create, serverMemo)

      assertEquals(listOf(stored, serverMemo), cache.readMemos())
      assertEquals(listOf(create.copy(status = SyncOperationStatus.SYNCED)), queue.operations.toList())
    }

  @Test
  fun `when the server already had the memo of a CREATE and the cache has it then the cached row stays`() =
    runTest {
      val newer = Memo(name = "memos/new", content = "From another device", createTime = june, updateTime = august)
      val cache = FakeMemoCache(listOf(stored, newer))
      val create = operation("op-1", SyncOperationType.CREATE, "memos/new", "New").copy(status = SyncOperationStatus.IN_PROGRESS)
      queue.operations += create

      localStore(cache).completeOperation(create, serverMemo = null)

      assertEquals(listOf(stored, newer), cache.readMemos())
      assertEquals(listOf(create.copy(status = SyncOperationStatus.SYNCED)), queue.operations.toList())
    }

  @Test
  fun `when the server already had the memo of a CREATE and the cache lacks it then the sent text is stored with its dates`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val create = operation("op-1", SyncOperationType.CREATE, "memos/new", "New", createdAt = august)
      val inProgress = create.copy(status = SyncOperationStatus.IN_PROGRESS)
      queue.operations += inProgress

      localStore(cache).completeOperation(inProgress, serverMemo = null)

      assertEquals(listOf(stored, Memo(name = "memos/new", content = "New", createTime = august, updateTime = august)), cache.readMemos())
      assertEquals(listOf(create.copy(status = SyncOperationStatus.SYNCED)), queue.operations.toList())
    }

  @Test
  fun `when an UPDATE is completed then the server memo is stored`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited").copy(status = SyncOperationStatus.IN_PROGRESS)
      queue.operations += update

      localStore(cache).completeOperation(update, stored.copy(content = "Edited"))

      assertEquals(listOf(stored.copy(content = "Edited")), cache.readMemos())
      assertEquals(listOf(update.copy(status = SyncOperationStatus.SYNCED)), queue.operations.toList())
    }

  @Test
  fun `when a DELETE is completed then the row is removed`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val delete = operation("op-1", SyncOperationType.DELETE, "memos/1", null).copy(status = SyncOperationStatus.IN_PROGRESS)
      queue.operations += delete

      localStore(cache).completeOperation(delete, serverMemo = null)

      assertEquals(emptyList(), cache.readMemos())
      assertEquals(listOf(delete.copy(status = SyncOperationStatus.SYNCED)), queue.operations.toList())
    }

  @Test
  fun `when a DELETE is completed then the rejected operations of its memo go and those of other memos stay`() =
    runTest {
      val delete = operation("op-delete", SyncOperationType.DELETE, "memos/1", null).copy(status = SyncOperationStatus.IN_PROGRESS)
      val rejected = operation("op-1", SyncOperationType.CREATE, "memos/1", "Rejected").copy(status = SyncOperationStatus.FAILED)
      val ofAnotherMemo = rejected.copy(id = "op-other", memoName = "memos/2")
      val later = operation("op-later", SyncOperationType.UPDATE, "memos/1", "Later")
      queue.operations += listOf(rejected, ofAnotherMemo, delete, rejected.copy(id = "op-2", type = SyncOperationType.UPDATE), later)

      localStore().completeOperation(delete, serverMemo = null)

      assertEquals(listOf(ofAnotherMemo, delete.copy(status = SyncOperationStatus.SYNCED), later), queue.operations.toList())
    }

  @Test
  fun `when an UPDATE and a CREATE are rejected then their texts stay in the view`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val repository = repository(cache)
      val localStore = localStore(cache)
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited", createdAt = july)
      val create = operation("op-2", SyncOperationType.CREATE, "memos/new", "New", createdAt = august)
      queue.operations += listOf(update, create)
      val viewBefore = repository.getCachedMemos()

      localStore.rejectOperation(update)
      localStore.rejectOperation(create)

      assertEquals(listOf(SyncOperationStatus.FAILED, SyncOperationStatus.FAILED), queue.operations.map { it.status })
      assertEquals(viewBefore.toSet(), repository.getCachedMemos().toSet())
    }

  @Test
  fun `when a DELETE is rejected then the memo comes back only with the next server list`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val repository = repository(cache)
      val localStore = localStore(cache)
      val delete = operation("op-1", SyncOperationType.DELETE, "memos/1", null)
      queue.operations += delete

      localStore.rejectOperation(delete)

      assertEquals(SyncOperationStatus.FAILED, queue.operations.single().status)
      assertEquals(emptyList(), repository.getCachedMemos())
      assertEquals(listOf(stored), localStore.storeServerMemos(listOf(stored), recreateMissing = false).memos)
    }

  // ========== The "Keep server" choice ==========

  @Test
  fun `when an operation is discarded then the earlier unsent and all rejected operations of its memo go too and the sent ones stay`() =
    runTest {
      val other = operation("op-other", SyncOperationType.UPDATE, "memos/2", "Other")
      val otherRejected = other.copy(id = "op-other-rejected", status = SyncOperationStatus.FAILED)
      val rejected = operation("op-rejected", SyncOperationType.UPDATE, "memos/1", "Rejected").copy(status = SyncOperationStatus.FAILED)
      val sent = operation("op-sent", SyncOperationType.UPDATE, "memos/1", "Sent").copy(status = SyncOperationStatus.SYNCED)
      queue.operations +=
        listOf(
          sent,
          rejected,
          operation("op-0", SyncOperationType.CREATE, "memos/1", "New"),
          operation("op-1", SyncOperationType.UPDATE, "memos/1", "First"),
          otherRejected,
          operation("op-2", SyncOperationType.DELETE, "memos/1", null),
          other,
          operation("op-3", SyncOperationType.UPDATE, "memos/1", "Last"),
          rejected.copy(id = "op-rejected-later"),
        )
      val cachedMemos = listOf(stored, stored.copy(name = "memos/2"))
      val cache = FakeMemoCache(cachedMemos)
      val repository = repository(cache)
      val localStore = localStore(cache)

      localStore.discardOperations(setOf("op-3"))

      assertEquals(listOf(sent, otherRejected, other), queue.operations.toList())
      assertEquals(cachedMemos, cache.readMemos())
      assertEquals(mapOf("memos/1" to "Stored", "memos/2" to "Other"), repository.getCachedMemos().associate { it.name to it.content })
    }

  @Test
  fun `when a rejected CREATE is discarded then the cached row of its memo goes`() =
    runTest {
      queue.operations += listOf(rejectedCreate, operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited"))
      val other = stored.copy(name = "memos/2")
      val cache = FakeMemoCache(listOf(stored, other))

      localStore(cache).discardOperations(setOf("op-1"))

      assertEquals(emptyList(), queue.operations.toList())
      assertEquals(listOf(other), cache.readMemos())
    }

  @Test
  fun `when a rejected CREATE is discarded and a later operation of its memo waits then the cached row stays`() =
    runTest {
      val later = operation("op-2", SyncOperationType.UPDATE, "memos/1", "Later")
      queue.operations += listOf(rejectedCreate, operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited"), later)
      val cache = FakeMemoCache(listOf(stored))

      localStore(cache).discardOperations(setOf("op-1"))

      assertEquals(listOf(later), queue.operations.toList())
      assertEquals(listOf(stored), cache.readMemos())
    }

  // ========== A server list ==========

  @Test
  fun `when a server list is stored then the cache has its version and the result the unsent text`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited", createdAt = august)
      queue.operations += update
      val serverMemo = stored.copy(content = "Server", updateTime = july)

      val result = localStore(cache).storeServerMemos(listOf(serverMemo), recreateMissing = false)

      assertEquals(listOf(serverMemo), cache.readMemos())
      assertEquals(LocalMemos(listOf(stored.copy(content = "Edited", updateTime = august)), listOf(update)), result)
    }

  @Test
  fun `when the server lacks cached memos then only those with an unsent operation or a rejected CREATE stay`() =
    runTest {
      val edited = stored.copy(name = "memos/edited")
      val deleted = stored.copy(name = "memos/deleted")
      val sent = stored.copy(name = "memos/sent")
      val rejected = stored.copy(name = "memos/rejected")
      val rejectedNew = stored.copy(name = "memos/rejected-new")
      val cache = FakeMemoCache(listOf(edited, deleted, sent, rejected, rejectedNew, stored))
      queue.operations +=
        listOf(
          operation("op-1", SyncOperationType.UPDATE, "memos/edited", "Edited", createdAt = july),
          operation("op-2", SyncOperationType.DELETE, "memos/deleted", null),
          operation("op-3", SyncOperationType.UPDATE, "memos/sent", "Sent").copy(status = SyncOperationStatus.SYNCED),
          operation("op-4", SyncOperationType.UPDATE, "memos/rejected", "Rejected").copy(status = SyncOperationStatus.FAILED),
          operation("op-5", SyncOperationType.CREATE, "memos/rejected-new", "Stored").copy(status = SyncOperationStatus.FAILED),
        )

      val result = localStore(cache).storeServerMemos(emptyList(), recreateMissing = false)

      assertEquals(setOf(edited, deleted, rejectedNew), cache.readMemos().toSet())
      assertEquals(setOf(edited.copy(content = "Edited", updateTime = july), rejectedNew), result.memos.toSet())
      assertEquals(listOf("op-1", "op-2"), result.pendingOperations.map { it.id })
    }

  @Test
  fun `when the server list has the memo of a rejected CREATE then the operation goes and that of a memo it lacks stays`() =
    runTest {
      val missing = stored.copy(name = "memos/missing", content = "Rejected")
      val rejectedMissing = rejectedCreate.copy(id = "op-missing", memoName = "memos/missing")

      listOf(false, true).forEach { recreateMissing ->
        queue.operations.clear()
        queue.operations += listOf(rejectedCreate, rejectedMissing)
        val cache = FakeMemoCache(listOf(stored.copy(content = "Rejected"), missing))

        localStore(cache).storeServerMemos(listOf(stored), recreateMissing)

        assertEquals(listOf(rejectedMissing), queue.operations.toList())
        assertEquals(setOf(stored, missing), cache.readMemos().toSet())
      }
    }

  @Test
  fun `when the cache keeps nothing then the result is still the server list with the unsent changes`() =
    runTest {
      queue.operations +=
        listOf(
          operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited"),
          operation("op-2", SyncOperationType.DELETE, "memos/2", null),
        )
      val serverMemos = listOf(stored, stored.copy(name = "memos/2"), stored.copy(name = "memos/3"))

      val result = localStore(CacheWithoutStorage).storeServerMemos(serverMemos, recreateMissing = false)

      assertEquals(mapOf("memos/1" to "Edited", "memos/3" to "Stored"), result.memos.associate { it.name to it.content })
    }

  @Test
  fun `when missing memos are re-created then the view has one memo with the last text and its old create time`() =
    runTest {
      listOf(
        listOf(operation("op-1", SyncOperationType.UPDATE, "memos/1", "Last", createdAt = august)),
        listOf(
          operation("op-1", SyncOperationType.UPDATE, "memos/1", "First", createdAt = july),
          operation("op-2", SyncOperationType.UPDATE, "memos/1", "Last", createdAt = august),
        ),
        listOf(
          operation("op-1", SyncOperationType.DELETE, "memos/1", null, createdAt = july),
          operation("op-2", SyncOperationType.UPDATE, "memos/1", "Last", createdAt = august),
        ),
      ).forEach { operations ->
        queue.operations.clear()
        queue.operations += operations
        val cache = FakeMemoCache(listOf(stored))

        val result = localStore(cache).storeServerMemos(emptyList(), recreateMissing = true)

        assertOnlyMemoIsRecreated(result, "Last", createTime = june)
        assertEquals(emptyList(), cache.readMemos())
      }
    }

  @Test
  fun `when a missing memo is not cached or has no create time then it is re-created with the queued text and time`() =
    runTest {
      listOf(emptyList(), listOf(stored.copy(createTime = null))).forEach { cachedMemos ->
        queue.operations.clear()
        queue.operations += operation("op-1", SyncOperationType.UPDATE, "memos/1", "Local edit", createdAt = july)

        val result = localStore(FakeMemoCache(cachedMemos)).storeServerMemos(emptyList(), recreateMissing = true)

        assertOnlyMemoIsRecreated(result, "Local edit", createTime = july)
      }
    }

  @Test
  fun `when missing memos are re-created then operations of the others stay as they are`() =
    runTest {
      val operations =
        listOf(
          operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited"),
          operation("op-2", SyncOperationType.DELETE, "memos/gone", null),
          operation("op-3", SyncOperationType.CREATE, "memos/new", "New"),
          operation("op-4", SyncOperationType.UPDATE, "memos/new", "New, edited"),
        )
      queue.operations += operations

      val result = localStore().storeServerMemos(listOf(stored), recreateMissing = true)

      assertEquals(operations, result.pendingOperations)
      assertEquals(operations, queue.operations.toList())
      assertEquals(mapOf("memos/1" to "Edited", "memos/new" to "New, edited"), result.memos.associate { it.name to it.content })
    }

  @Test
  fun `when Keep local settles conflicts then the rejected operations of those memos go and all others stay`() =
    runTest {
      fun rejected(name: String) =
        operation("rejected $name", SyncOperationType.UPDATE, name, "Rejected").copy(status = SyncOperationStatus.FAILED)
      val newer = operation("op-1", SyncOperationType.UPDATE, "memos/newer", "Edited", createdAt = june)
      val missing = operation("op-2", SyncOperationType.UPDATE, "memos/missing", "Edited, missing")
      val withoutConflict = operation("op-3", SyncOperationType.UPDATE, "memos/older", "Edited", createdAt = august)
      queue.operations +=
        listOf(
          rejected("memos/newer"),
          rejected("memos/missing"),
          rejected("memos/older"),
          rejected("memos/rejected"),
          newer,
          missing,
          withoutConflict,
        )
      val serverMemos =
        listOf(
          "memos/newer",
          "memos/older",
          "memos/rejected",
        ).map { Memo(it, "Server", createTime = june, updateTime = july) }

      val result = localStore().storeServerMemos(serverMemos, recreateMissing = true)

      assertEquals(listOf(rejected("memos/older"), rejected("memos/rejected"), newer, withoutConflict), queue.operations.dropLast(1))
      val recreated = queue.operations.last()
      assertEquals(SyncOperationType.CREATE to "Edited, missing", recreated.type to recreated.content)
      assertEquals(listOf(newer, withoutConflict, recreated), result.pendingOperations)
    }

  @Test
  @OptIn(ExperimentalCoroutinesApi::class)
  fun `when a server list is stored during a local edit then the edit is in the queue and in the result`() =
    runTest {
      val gate = CompletableDeferred<Unit>()
      val cache = FakeMemoCache(listOf(stored))
      val gatedQueue = GatedQueue(queue, gate)
      val repository = repository(cache, gatedQueue)
      val localStore = localStore(cache, gatedQueue)

      val edit = launch { repository.updateMemoLocally("memos/1", "Local edit") }
      runCurrent()
      var result: LocalMemos? = null
      val store = launch { result = localStore.storeServerMemos(listOf(stored), recreateMissing = false) }
      runCurrent()
      gate.complete(Unit)
      joinAll(edit, store)

      assertEquals(listOf("Local edit"), result?.memos?.map { it.content })
      assertEquals(listOf("Local edit"), result?.pendingOperations?.map { it.content })
    }

  @Test
  @OptIn(ExperimentalCoroutinesApi::class)
  fun `when a missing memo is re-created during a local edit then the CREATE holds the edited text`() =
    runTest {
      queue.operations += operation("op-1", SyncOperationType.UPDATE, "memos/1", "First edit")
      val gate = CompletableDeferred<Unit>()
      val cache = FakeMemoCache(listOf(stored))
      val gatedQueue = GatedQueue(queue, gate)
      val repository = repository(cache, gatedQueue)
      val localStore = localStore(cache, gatedQueue)

      val edit = launch { repository.updateMemoLocally("memos/1", "Last edit") }
      runCurrent()
      val recreate = launch { localStore.storeServerMemos(emptyList(), recreateMissing = true) }
      runCurrent()
      gate.complete(Unit)
      joinAll(edit, recreate)

      assertEquals(listOf(SyncOperationType.CREATE to "Last edit"), queue.operations.map { it.type to it.content })
      assertEquals(listOf("Last edit"), repository.getCachedMemos().map { it.content })
    }

  private fun assertOnlyMemoIsRecreated(
    result: LocalMemos,
    content: String,
    createTime: Instant,
  ) {
    val memo = result.memos.single()
    assertTrue(NEW_MEMO_NAME.matches(memo.name), memo.name)
    assertEquals(content, memo.content)
    assertEquals(createTime, memo.createTime)
    val create = queue.operations.single()
    assertEquals(SyncOperationType.CREATE, create.type)
    assertEquals(content, create.content)
    assertEquals(memo.name, create.memoName)
    assertEquals(createTime, create.createdAt)
    assertEquals(listOf(create), result.pendingOperations)
  }

  private fun operation(
    id: String,
    type: SyncOperationType,
    name: String,
    content: String?,
    createdAt: Instant = july,
  ) = SyncOperation(id = id, type = type, memoName = name, content = content, createdAt = createdAt)
}
