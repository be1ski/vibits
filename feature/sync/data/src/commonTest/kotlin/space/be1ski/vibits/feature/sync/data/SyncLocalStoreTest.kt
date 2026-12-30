package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.habits.domain.model.DailyMemoChange
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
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

  private suspend fun SyncLocalStore.claim(serverMemos: List<Memo>) =
    claimOperation("op-1", wasTried = false, serverMemos, HeldOperations())

  // ========== Claims ==========

  @Test
  fun `when an operation is gone, sent or rejected then a claim is finished and changes nothing`() =
    runTest {
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited", baseContent = "Stored")
      listOf(
        emptyList(),
        listOf(update.copy(status = SyncOperationStatus.SYNCED)),
        listOf(update.copy(status = SyncOperationStatus.FAILED)),
      ).forEach { operations ->
        queue.operations.clear()
        queue.operations += operations

        assertEquals(Claim.Finished, localStore().claim(listOf(stored)), "$operations")

        assertEquals(operations, queue.operations.toList())
      }
    }

  @Test
  fun `when a change does not fit then the claim is a conflict of its memo and the operation stays PENDING`() =
    runTest {
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited", baseContent = "Stored", createdAt = july)
      val later = operation("op-2", SyncOperationType.UPDATE, "memos/1", "Edited again", baseContent = "Edited", createdAt = august)
      val marks = operation("op-marks", SyncOperationType.MARKS, "memos/1", "unreadable")
      val other = operation("op-other", SyncOperationType.UPDATE, "memos/2", "Other")
      val operations = listOf(rejectedCreate, update, later, marks, other)
      queue.operations += operations
      val changedOnServer = stored.copy(content = "From another device")

      val claim = localStore(FakeMemoCache(listOf(changedOnServer))).claim(listOf(changedOnServer))

      val expected =
        SyncConflict(
          operation = update,
          operationIds = setOf("op-1", "op-2"),
          localMemo = Memo("memos/1", "Edited", createTime = june, updateTime = july),
          serverMemo = changedOnServer,
        )
      assertEquals(Claim.Conflict(expected), claim)
      assertEquals(operations, queue.operations.toList())
    }

  @Test
  fun `when a memo is held then a claim returns its later operation as held and it stays PENDING`() =
    runTest {
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited", baseContent = "Stored")
      queue.operations += update
      val held = HeldOperations().apply { add(update, serverMemo = null) }

      assertEquals(Claim.Held(update), localStore().claimOperation("op-1", wasTried = false, listOf(stored), held))

      assertEquals(listOf(update), queue.operations.toList())
    }

  // ========== Answers ==========

  @Test
  fun `when a CREATE is completed then the server memo is stored`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val create = operation("op-1", SyncOperationType.CREATE, "memos/new", "New").copy(status = SyncOperationStatus.IN_PROGRESS)
      queue.operations += create
      val serverMemo = Memo(name = "memos/new", content = "New", createTime = july, updateTime = july)

      localStore(cache).completeRequest(Claim.Send(create, DailyMemoChange.Create("New")), serverMemo)

      assertEquals(listOf(stored, serverMemo), cache.readMemos())
      assertEquals(listOf(create.copy(status = SyncOperationStatus.SYNCED)), queue.operations.toList())
    }

  @Test
  fun `when the list lacks the memo of a known CREATE, a change waits behind it and the cache has it then the cached row stays`() =
    runTest {
      val newer = Memo(name = "memos/new", content = "From another device", createTime = june, updateTime = august)
      val cache = FakeMemoCache(listOf(stored, newer))
      val create = operation("op-1", SyncOperationType.CREATE, "memos/new", "New").copy(status = SyncOperationStatus.IN_PROGRESS)
      val edit = operation("op-edit", SyncOperationType.UPDATE, "memos/new", "New, edited", baseContent = "New")
      queue.operations += listOf(create, edit)

      localStore(cache).completeUnlistedCreate(Claim.Send(create, DailyMemoChange.Create("New")), "New")

      assertEquals(listOf(stored, newer), cache.readMemos())
      assertEquals(listOf(create.copy(status = SyncOperationStatus.SYNCED), edit), queue.operations.toList())
    }

  @Test
  fun `when an UPDATE is completed then the server memo is stored`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited").copy(status = SyncOperationStatus.IN_PROGRESS)
      queue.operations += update

      localStore(cache).completeRequest(Claim.Send(update, DailyMemoChange.Update("memos/1", "Edited")), stored.copy(content = "Edited"))

      assertEquals(listOf(stored.copy(content = "Edited")), cache.readMemos())
      assertEquals(listOf(update.copy(status = SyncOperationStatus.SYNCED)), queue.operations.toList())
    }

  @Test
  fun `when a DELETE is completed then the row is removed`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val delete = operation("op-1", SyncOperationType.DELETE, "memos/1", null).copy(status = SyncOperationStatus.IN_PROGRESS)
      queue.operations += delete

      localStore(cache).completeRequest(Claim.Send(delete, DailyMemoChange.Delete("memos/1")), serverMemo = null)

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

      localStore().completeRequest(Claim.Send(delete, DailyMemoChange.Delete("memos/1")), serverMemo = null)

      assertEquals(listOf(ofAnotherMemo, delete.copy(status = SyncOperationStatus.SYNCED), later), queue.operations.toList())
    }

  @Test
  fun `when a DELETE is completed then only a change behind it keeps the row, without the deleted text`() =
    runTest {
      val delete = operation("op-delete", SyncOperationType.DELETE, "memos/1", null).copy(status = SyncOperationStatus.IN_PROGRESS)
      val edit = operation("op-edit", SyncOperationType.UPDATE, "memos/1", "Edited")
      mapOf(
        listOf(delete, edit) to listOf(stored.copy(content = "")),
        listOf(edit, delete) to emptyList(),
      ).forEach { (operations, rows) ->
        queue.operations.clear()
        queue.operations += operations
        val cache = FakeMemoCache(listOf(stored))

        localStore(cache).completeRequest(Claim.Send(delete, DailyMemoChange.Delete("memos/1")), serverMemo = null)

        assertEquals(rows, cache.readMemos())
      }
    }

  @Test
  fun `when marks get a new name then the unsent changes behind them get it too unless the server has the old memo`() =
    runTest {
      val marks = operation("op-marks", SyncOperationType.MARKS, "memos/1", "marks")
      val behind = operation("op-behind", SyncOperationType.UPDATE, "memos/1", "Behind")
      val others = listOf(operation("op-other", SyncOperationType.UPDATE, "memos/2", "Other"), rejectedCreate)
      listOf(emptyList(), listOf(stored)).forEach { serverMemos ->
        queue.operations.clear()
        queue.operations += listOf(marks, behind) + others
        val cache = FakeMemoCache(listOf(stored))

        val renamed = localStore(cache).renameMarks(Claim.Send(marks, DailyMemoChange.Create("Day")), serverMemos)

        assertTrue(NEW_MEMO_NAME.matches(renamed.newName), renamed.newName)
        assertEquals(marks.copy(memoName = renamed.newName), renamed.operation)
        val nameBehind = if (serverMemos.isEmpty()) renamed.newName else "memos/1"
        assertEquals(listOf(renamed.operation, behind.copy(memoName = nameBehind)) + others, queue.operations.toList())
        assertEquals(serverMemos, cache.readMemos())
      }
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

      localStore.rejectOperation("op-1")
      localStore.rejectOperation("op-2")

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

      localStore.rejectOperation("op-1")

      assertEquals(SyncOperationStatus.FAILED, queue.operations.single().status)
      assertEquals(emptyList(), repository.getCachedMemos())
      assertEquals(listOf(stored), localStore.storeServerMemos(listOf(stored)).memos)
    }

  // ========== The choices ==========

  private fun question(
    operation: SyncOperation,
    operationIds: Set<String> = setOf(operation.id),
    serverMemo: Memo? = null,
  ) = listOf(SyncConflict(operation, operationIds, localMemo = stored.copy(content = "Edited"), serverMemo = serverMemo))

  @Test
  fun `when Keep server is chosen then the operations of the question and the rejected ones of its memo go and all others stay`() =
    runTest {
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "First")
      val marks = operation("op-marks", SyncOperationType.MARKS, "memos/1", "marks")
      val other = operation("op-other", SyncOperationType.UPDATE, "memos/2", "Other")
      val otherRejected = other.copy(id = "op-other-rejected", status = SyncOperationStatus.FAILED)
      val afterTheQuestion = operation("op-4", SyncOperationType.UPDATE, "memos/1", "After the question")
      val sent = operation("op-sent", SyncOperationType.UPDATE, "memos/1", "Sent").copy(status = SyncOperationStatus.SYNCED)
      queue.operations +=
        listOf(
          sent,
          rejectedCreate,
          update,
          otherRejected,
          operation("op-2", SyncOperationType.DELETE, "memos/1", null),
          marks,
          other,
          operation("op-3", SyncOperationType.UPDATE, "memos/1", "Last"),
          rejectedCreate.copy(id = "op-rejected-later"),
          afterTheQuestion,
        )
      val cachedMemos = listOf(stored, stored.copy(name = "memos/2"))
      val cache = FakeMemoCache(cachedMemos)

      localStore(cache).resolveConflicts(question(update, setOf("op-1", "op-2", "op-3"), stored), ConflictChoice.KEEP_SERVER)

      assertEquals(listOf(sent, otherRejected, marks, other, afterTheQuestion), queue.operations.toList())
      assertEquals(cachedMemos, cache.readMemos())
    }

  @Test
  fun `when Keep local is chosen then the change of the question builds on the text of the server and all others stay as they are`() =
    runTest {
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited", baseContent = "Old")
      val later = operation("op-2", SyncOperationType.DELETE, "memos/1", null, baseContent = "Edited")
      val other = operation("op-other", SyncOperationType.UPDATE, "memos/2", "Other", baseContent = "Old")
      val otherRejected = rejectedCreate.copy(id = "op-other-rejected", memoName = "memos/2")
      queue.operations += listOf(rejectedCreate, otherRejected, update, later, other)
      val cache = FakeMemoCache(listOf(stored))

      localStore(cache).resolveConflicts(question(update, setOf("op-1", "op-2"), stored), ConflictChoice.KEEP_LOCAL)

      assertEquals(listOf(otherRejected, update.copy(baseContent = "Stored"), later, other), queue.operations.toList())
      assertEquals(listOf(stored), cache.readMemos())
    }

  @Test
  fun `when Keep local is chosen for a missing memo then its UPDATE is a CREATE with the old date and all operations get a new name`() =
    runTest {
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited", baseContent = "Old", createdAt = august)
      val marks = operation("op-marks", SyncOperationType.MARKS, "memos/1", "marks")
      val later = operation("op-2", SyncOperationType.UPDATE, "memos/1", "Last", baseContent = "Edited", createdAt = august)
      val other = operation("op-other", SyncOperationType.UPDATE, "memos/2", "Other")
      queue.operations += listOf(rejectedCreate, update, other, marks, later)
      val cache = FakeMemoCache(listOf(stored))

      localStore(cache).resolveConflicts(question(update, setOf("op-1", "op-2")), ConflictChoice.KEEP_LOCAL)

      val newName =
        queue.operations
          .first()
          .memoName
          .orEmpty()
      assertTrue(NEW_MEMO_NAME.matches(newName), newName)
      assertNotEquals("memos/1", newName)
      val create = SyncOperation("op-1", SyncOperationType.CREATE, newName, "Edited", baseContent = null, createdAt = june)
      assertEquals(listOf(create, other, marks.copy(memoName = newName), later.copy(memoName = newName)), queue.operations.toList())
      assertEquals(emptyList(), cache.readMemos())
    }

  @Test
  fun `when a missing memo is not cached or has no create time then Keep local creates it with the queued text and time`() =
    runTest {
      listOf(emptyList(), listOf(stored.copy(createTime = null))).forEach { cachedMemos ->
        queue.operations.clear()
        queue.operations += operation("op-1", SyncOperationType.UPDATE, "memos/1", "Local edit", baseContent = "Stored", createdAt = july)
        val cache = FakeMemoCache(cachedMemos)
        val claim = assertIs<Claim.Conflict>(localStore(cache).claim(emptyList()))

        localStore(cache).resolveConflicts(listOf(claim.conflict), ConflictChoice.KEEP_LOCAL)

        val create = queue.operations.single()
        assertEquals(SyncOperationType.CREATE, create.type)
        assertEquals("Local edit" to july, create.content to create.createdAt)
        val card = repository(cache).getCachedMemos().single()
        assertEquals(create.memoName, card.name)
        assertEquals(july, card.createTime)
      }
    }

  @Test
  fun `when the first change of a question is gone but not the others then Keep local leaves them as they are`() =
    runTest {
      val later = operation("op-2", SyncOperationType.UPDATE, "memos/1", "Last", baseContent = "Edited")
      queue.operations += later

      localStore().resolveConflicts(
        question(operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited"), setOf("op-1", "op-2"), stored),
        ConflictChoice.KEEP_LOCAL,
      )

      assertEquals(listOf(later), queue.operations.toList())
    }

  @Test
  fun `when no change of a question is left then a choice changes nothing`() =
    runTest {
      val gone = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited")
      val sent = gone.copy(status = SyncOperationStatus.SYNCED)
      val later = operation("op-2", SyncOperationType.UPDATE, "memos/1", "After the question")
      listOf(listOf(rejectedCreate, later), listOf(rejectedCreate, sent, later)).forEach { operations ->
        ConflictChoice.entries.forEach { choice ->
          queue.operations.clear()
          queue.operations += operations
          val cache = FakeMemoCache(listOf(stored))

          localStore(cache).resolveConflicts(question(gone), choice)

          assertEquals(operations, queue.operations.toList(), "$choice")
          assertEquals(listOf(stored), cache.readMemos(), "$choice")
        }
      }
    }

  @Test
  fun `when Keep server is chosen for a missing memo then its row goes unless a later change of it waits`() =
    runTest {
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited")
      val later = operation("op-2", SyncOperationType.UPDATE, "memos/1", "After the question")
      val marks = operation("op-marks", SyncOperationType.MARKS, "memos/1", "marks")
      val other = stored.copy(name = "memos/2")
      listOf(
        emptyList<SyncOperation>() to listOf(other),
        listOf(marks) to listOf(other),
        listOf(later) to listOf(stored, other),
      ).forEach { (left, memos) ->
        queue.operations.clear()
        queue.operations += listOf(rejectedCreate, update) + left
        val cache = FakeMemoCache(listOf(stored, other))

        localStore(cache).resolveConflicts(question(update), ConflictChoice.KEEP_SERVER)

        assertEquals(left, queue.operations.toList())
        assertEquals(memos, cache.readMemos())
      }
    }

  // ========== A server list ==========

  @Test
  fun `when a server list is stored then the cache has its version and the result the unsent text`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited", createdAt = august)
      queue.operations += update
      val serverMemo = stored.copy(content = "Server", updateTime = july)

      val result = localStore(cache).storeServerMemos(listOf(serverMemo))

      assertEquals(listOf(serverMemo), cache.readMemos())
      assertEquals(LocalMemos(listOf(stored.copy(content = "Edited", updateTime = august)), listOf(update)), result)
    }

  @Test
  fun `when the server lacks cached memos then only those with an unsent text change or a rejected CREATE stay`() =
    runTest {
      val edited = stored.copy(name = "memos/edited")
      val deleted = stored.copy(name = "memos/deleted")
      val sent = stored.copy(name = "memos/sent")
      val rejected = stored.copy(name = "memos/rejected")
      val rejectedNew = stored.copy(name = "memos/rejected-new")
      val marked = stored.copy(name = "memos/marked")
      val cache = FakeMemoCache(listOf(edited, deleted, sent, rejected, rejectedNew, marked, stored))
      queue.operations +=
        listOf(
          operation("op-1", SyncOperationType.UPDATE, "memos/edited", "Edited", createdAt = july),
          operation("op-2", SyncOperationType.DELETE, "memos/deleted", null),
          operation("op-3", SyncOperationType.UPDATE, "memos/sent", "Sent").copy(status = SyncOperationStatus.SYNCED),
          operation("op-4", SyncOperationType.UPDATE, "memos/rejected", "Rejected").copy(status = SyncOperationStatus.FAILED),
          operation("op-5", SyncOperationType.CREATE, "memos/rejected-new", "Stored").copy(status = SyncOperationStatus.FAILED),
          operation("op-6", SyncOperationType.MARKS, "memos/marked", "marks"),
        )

      val result = localStore(cache).storeServerMemos(emptyList())

      assertEquals(setOf(edited, deleted, rejectedNew), cache.readMemos().toSet())
      assertEquals(setOf(edited.copy(content = "Edited", updateTime = july), rejectedNew), result.memos.toSet())
      assertEquals(listOf("op-1", "op-2", "op-6"), result.pendingOperations.map { it.id })
    }

  @Test
  fun `when the server list has the memo of a rejected CREATE then the operation goes and that of a memo it lacks stays`() =
    runTest {
      val missing = stored.copy(name = "memos/missing", content = "Rejected")
      val rejectedMissing = rejectedCreate.copy(id = "op-missing", memoName = "memos/missing")

      queue.operations += listOf(rejectedCreate, rejectedMissing)
      val cache = FakeMemoCache(listOf(stored.copy(content = "Rejected"), missing))

      localStore(cache).storeServerMemos(listOf(stored))

      assertEquals(listOf(rejectedMissing), queue.operations.toList())
      assertEquals(setOf(stored, missing), cache.readMemos().toSet())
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

      val result = localStore(CacheWithoutStorage).storeServerMemos(serverMemos)

      assertEquals(mapOf("memos/1" to "Edited", "memos/3" to "Stored"), result.memos.associate { it.name to it.content })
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

      val edit = launch { repository.updateMemoLocally(stored, "Local edit") }
      runCurrent()
      var result: LocalMemos? = null
      val store = launch { result = localStore.storeServerMemos(listOf(stored)) }
      runCurrent()
      gate.complete(Unit)
      joinAll(edit, store)

      assertEquals(listOf("Local edit"), result?.memos?.map { it.content })
      assertEquals(listOf("Local edit"), result?.pendingOperations?.map { it.content })
    }

  private fun operation(
    id: String,
    type: SyncOperationType,
    name: String,
    content: String?,
    baseContent: String? = null,
    createdAt: Instant = july,
  ) = SyncOperation(id = id, type = type, memoName = name, content = content, baseContent = baseContent, createdAt = createdAt)
}
