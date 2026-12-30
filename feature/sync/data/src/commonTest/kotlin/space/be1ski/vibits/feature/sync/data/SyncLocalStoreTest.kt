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
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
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
  private val leftover =
    operation("op-leftover", SyncOperationType.UPDATE, "memos/1", "Of an older version").copy(status = SyncOperationStatus.FAILED)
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
  fun `when an operation is gone or sent or a leftover then a claim is finished and changes nothing`() =
    runTest {
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited", baseContent = "Stored")
      listOf(
        emptyList(),
        listOf(update.copy(status = SyncOperationStatus.SYNCED)),
        listOf(leftover.copy(id = "op-1")),
      ).forEach { operations ->
        queue.operations.clear()
        queue.operations += operations

        assertEquals(Claim.Finished, localStore().claim(listOf(stored)), "$operations")

        assertEquals(operations, queue.operations.toList())
      }
    }

  @Test
  fun `when an operation is refused then a claim holds it and changes nothing`() =
    runTest {
      listOf(SyncOperationStatus.FAILED, SyncOperationStatus.TOO_LONG).forEach { status ->
        val refused = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited", baseContent = "Stored").copy(status = status)
        queue.operations.clear()
        queue.operations += refused

        assertEquals(Claim.Held, localStore().claim(listOf(stored)))

        assertEquals(listOf(refused), queue.operations.toList())
      }
    }

  @Test
  fun `when a change does not fit then the claim is a conflict of its memo and the operation stays PENDING`() =
    runTest {
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited", baseContent = "Stored", createdAt = july)
      val later = operation("op-2", SyncOperationType.UPDATE, "memos/1", "Edited again", baseContent = "Edited", createdAt = august)
      val marks = operation("op-marks", SyncOperationType.MARKS, "memos/1", "unreadable")
      val other = operation("op-other", SyncOperationType.UPDATE, "memos/2", "Other")
      val refused =
        operation("op-refused", SyncOperationType.UPDATE, "memos/1", "Stored", baseContent = "Older")
          .copy(status = SyncOperationStatus.FAILED)
      val operations = listOf(refused, leftover, update, later, marks, other)
      queue.operations += operations
      val changedOnServer = stored.copy(content = "From another device")

      val claim = localStore(FakeMemoCache(listOf(changedOnServer))).claim(listOf(changedOnServer))

      val expected =
        SyncConflict(
          operation = update,
          operationIds = setOf("op-refused", "op-1", "op-2"),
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
      val later = operation("op-2", SyncOperationType.UPDATE, "memos/1", "Edited again", baseContent = "Edited")
      queue.operations += listOf(update, later)
      val held = HeldOperations().apply { add("op-1") }

      assertEquals(Claim.Held, localStore().claimOperation("op-2", wasTried = false, listOf(stored), held))

      assertEquals(listOf(update, later), queue.operations.toList())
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
  fun `when a change made on refused texts is completed then they go and all other operations stay`() =
    runTest {
      val rejectedEdit = rejectedCreate.copy(id = "op-edit", type = SyncOperationType.UPDATE, content = "Edited", baseContent = "New")
      val ofAnotherMemo = rejectedCreate.copy(id = "op-other", memoName = "memos/2")
      val later = operation("op-later", SyncOperationType.UPDATE, "memos/1", "Later")
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Corrected", baseContent = "Edited")
      val serverMemo = stored.copy(content = "Corrected")
      listOf(
        Triple(update, DailyMemoChange.Update("memos/1", "Corrected"), serverMemo),
        Triple(update, DailyMemoChange.Create("Corrected"), serverMemo),
        Triple(update.copy(type = SyncOperationType.DELETE, content = null), DailyMemoChange.Delete("memos/1"), null),
      ).forEach { (change, request, answer) ->
        val sent = change.copy(status = SyncOperationStatus.IN_PROGRESS)
        queue.operations.clear()
        queue.operations += listOf(leftover, rejectedCreate, rejectedEdit, ofAnotherMemo, sent, later)

        localStore().completeRequest(Claim.Send(sent, request), answer)

        val left = listOf(leftover, ofAnotherMemo, change.copy(status = SyncOperationStatus.SYNCED), later)
        assertEquals(left, queue.operations.toList(), "$request")
      }
    }

  @Test
  fun `when a change was not made on a refused text of its memo then that one stays when the change is completed`() =
    runTest {
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited", baseContent = "Stored")
      val sent = update.copy(status = SyncOperationStatus.IN_PROGRESS)
      queue.operations += listOf(rejectedCreate, sent)

      localStore().completeRequest(Claim.Send(sent, DailyMemoChange.Update("memos/1", "Edited")), stored.copy(content = "Edited"))

      assertEquals(listOf(rejectedCreate, update.copy(status = SyncOperationStatus.SYNCED)), queue.operations.toList())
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
      val others = listOf(operation("op-other", SyncOperationType.UPDATE, "memos/2", "Other"), leftover)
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
  fun `when an UPDATE and a CREATE are rejected then their texts stay in the view and the cache is not changed`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val repository = repository(cache)
      val localStore = localStore(cache)
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited", baseContent = "Stored", createdAt = july)
      val create = operation("op-2", SyncOperationType.CREATE, "memos/new", "New", createdAt = august)
      queue.operations += listOf(update, create)
      val viewBefore = repository.getCachedMemos()

      localStore.releaseOperation("op-1", SyncOperationStatus.FAILED)
      localStore.releaseOperation("op-2", SyncOperationStatus.TOO_LONG)

      assertEquals(listOf(SyncOperationStatus.FAILED, SyncOperationStatus.TOO_LONG), queue.operations.map { it.status })
      assertEquals(viewBefore, repository.getCachedMemos())
      assertEquals(listOf(stored), cache.readMemos())
    }

  @Test
  fun `when a DELETE is rejected then the memo stays out of the view even after the next server list`() =
    runTest {
      val cache = FakeMemoCache(listOf(stored))
      val repository = repository(cache)
      val localStore = localStore(cache)
      val delete = operation("op-1", SyncOperationType.DELETE, "memos/1", null, baseContent = "Stored")
      queue.operations += delete

      localStore.releaseOperation("op-1", SyncOperationStatus.FAILED)

      assertEquals(SyncOperationStatus.FAILED, queue.operations.single().status)
      assertEquals(emptyList(), repository.getCachedMemos())
      assertEquals(emptyList(), localStore.storeServerMemos(listOf(stored)).memos)
    }

  // ========== The choices ==========

  private fun question(
    operation: SyncOperation,
    operationIds: Set<String> = setOf(operation.id),
    serverMemo: Memo? = null,
  ) = listOf(SyncConflict(operation, operationIds, localMemo = stored.copy(content = "Edited"), serverMemo = serverMemo))

  @Test
  fun `when Keep server is chosen then the operations of the question go with the rejected ones and all others stay`() =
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
          leftover,
          afterTheQuestion,
        )
      val cachedMemos = listOf(stored, stored.copy(name = "memos/2"))
      val cache = FakeMemoCache(cachedMemos)

      localStore(cache).resolveConflicts(
        question(update, setOf("op-rejected", "op-1", "op-2", "op-3"), stored),
        ConflictChoice.KEEP_SERVER,
      )

      assertEquals(listOf(sent, otherRejected, marks, other, leftover, afterTheQuestion), queue.operations.toList())
      assertEquals(cachedMemos, cache.readMemos())
    }

  @Test
  fun `when Keep local is chosen then the change of the question builds on the server text without the rejected ones before it`() =
    runTest {
      val update = operation("op-1", SyncOperationType.UPDATE, "memos/1", "Edited", baseContent = "New")
      val later = operation("op-2", SyncOperationType.DELETE, "memos/1", null, baseContent = "Edited")
      val other = operation("op-other", SyncOperationType.UPDATE, "memos/2", "Other", baseContent = "Old")
      val otherRejected = rejectedCreate.copy(id = "op-other-rejected", memoName = "memos/2")
      queue.operations += listOf(rejectedCreate, otherRejected, leftover, update, later, other)
      val cache = FakeMemoCache(listOf(stored))

      localStore(cache).resolveConflicts(question(update, setOf("op-rejected", "op-1", "op-2"), stored), ConflictChoice.KEEP_LOCAL)

      assertEquals(listOf(otherRejected, leftover, update.copy(baseContent = "Stored"), later, other), queue.operations.toList())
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

      localStore(cache).resolveConflicts(question(update, setOf("op-rejected", "op-1", "op-2")), ConflictChoice.KEEP_LOCAL)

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

        localStore(cache).resolveConflicts(question(update, setOf("op-rejected", "op-1")), ConflictChoice.KEEP_SERVER)

        assertEquals(left, queue.operations.toList())
        assertEquals(memos, cache.readMemos())
      }
    }

  // ========== The answers to refusals ==========

  @Test
  fun `when refused changes are sent again then those that are as shown wait again and all others stay as they are`() =
    runTest {
      val marks = operation("op-marks", SyncOperationType.MARKS, "memos/day", "marks").copy(status = SyncOperationStatus.TOO_LONG)
      val changed = rejectedCreate.copy(id = "op-changed", memoName = "memos/2")
      val waiting = rejectedCreate.copy(id = "op-waiting", memoName = "memos/3")
      val refusedLater = rejectedCreate.copy(id = "op-later", memoName = "memos/4")
      val changedRow = changed.copy(content = "Another text")
      val waitingRow = waiting.copy(status = SyncOperationStatus.PENDING)
      queue.operations += listOf(rejectedCreate, leftover, changedRow, marks, waitingRow, refusedLater)
      val cache = FakeMemoCache(listOf(stored))
      val shown = listOf(rejectedCreate, leftover, changed, marks, waiting, rejectedCreate.copy(id = "op-gone"))

      localStore(cache).answerRefused(shown, RefusalChoice.SEND_AGAIN)

      val expected =
        listOf(
          rejectedCreate.copy(status = SyncOperationStatus.PENDING),
          leftover,
          changedRow,
          marks.copy(status = SyncOperationStatus.PENDING),
          waitingRow,
          refusedLater,
        )
      assertEquals(expected, queue.operations.toList())
      assertEquals(listOf(stored), cache.readMemos())
    }

  @Test
  fun `when refused changes are discarded then those that are as shown go and all others stay`() =
    runTest {
      val changed = rejectedCreate.copy(id = "op-changed", memoName = "memos/2")
      val waiting = rejectedCreate.copy(id = "op-waiting", memoName = "memos/3")
      val changedRow = changed.copy(content = "Another text")
      val waitingRow = waiting.copy(status = SyncOperationStatus.PENDING)
      queue.operations += listOf(rejectedCreate, leftover, changedRow, waitingRow)
      val others = listOf(stored.copy(name = "memos/2"), stored.copy(name = "memos/3"))
      val cache = FakeMemoCache(listOf(stored) + others)

      localStore(cache).answerRefused(listOf(rejectedCreate, leftover, changed, waiting), RefusalChoice.DISCARD)

      assertEquals(listOf(changedRow, waitingRow), queue.operations.toList())
      assertEquals(others, cache.readMemos())
    }

  @Test
  fun `when a refused CREATE is discarded then its row goes unless a text change of the memo is still unsent`() =
    runTest {
      val refusedEdit =
        operation("op-edit", SyncOperationType.UPDATE, "memos/1", "Edited", baseContent = "New").copy(status = SyncOperationStatus.FAILED)
      val waiting = operation("op-waiting", SyncOperationType.UPDATE, "memos/1", "Waiting", baseContent = "Older")
      val marks = operation("op-marks", SyncOperationType.MARKS, "memos/1", "marks")
      listOf(
        emptyList<SyncOperation>() to emptyList(),
        listOf(marks, leftover) to emptyList(),
        listOf(waiting) to listOf(stored),
        listOf(refusedEdit) to listOf(stored),
      ).forEach { (left, rows) ->
        queue.operations.clear()
        queue.operations += listOf(rejectedCreate) + left
        val cache = FakeMemoCache(listOf(stored))

        localStore(cache).answerRefused(listOf(rejectedCreate), RefusalChoice.DISCARD)

        assertEquals(left, queue.operations.toList())
        assertEquals(rows, cache.readMemos(), "$left")
      }
      queue.operations.clear()
      queue.operations += listOf(rejectedCreate, refusedEdit)
      val cache = FakeMemoCache(listOf(stored))
      localStore(cache).answerRefused(listOf(rejectedCreate, refusedEdit), RefusalChoice.DISCARD)
      assertEquals(emptyList(), cache.readMemos())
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
  fun `when the server lacks cached memos then only those with an unsent or a rejected text change stay`() =
    runTest {
      val edited = stored.copy(name = "memos/edited")
      val deleted = stored.copy(name = "memos/deleted")
      val sent = stored.copy(name = "memos/sent")
      val rejected = stored.copy(name = "memos/rejected")
      val rejectedNew = stored.copy(name = "memos/rejected-new")
      val marked = stored.copy(name = "memos/marked")
      val withLeftover = stored.copy(name = "memos/leftover")
      val cache = FakeMemoCache(listOf(edited, deleted, sent, rejected, rejectedNew, marked, withLeftover, stored))
      queue.operations +=
        listOf(
          operation("op-1", SyncOperationType.UPDATE, "memos/edited", "Edited", createdAt = july),
          operation("op-2", SyncOperationType.DELETE, "memos/deleted", null),
          operation("op-3", SyncOperationType.UPDATE, "memos/sent", "Sent").copy(status = SyncOperationStatus.SYNCED),
          operation("op-4", SyncOperationType.UPDATE, "memos/rejected", "Rejected", baseContent = "Stored", createdAt = july)
            .copy(status = SyncOperationStatus.FAILED),
          operation("op-5", SyncOperationType.CREATE, "memos/rejected-new", "Stored").copy(status = SyncOperationStatus.FAILED),
          operation("op-6", SyncOperationType.MARKS, "memos/marked", "marks"),
          leftover.copy(memoName = "memos/leftover"),
        )

      val result = localStore(cache).storeServerMemos(emptyList())

      assertEquals(setOf(edited, deleted, rejected, rejectedNew), cache.readMemos().toSet())
      assertEquals(
        setOf(
          edited.copy(content = "Edited", updateTime = july),
          rejected.copy(content = "Rejected", updateTime = july),
          rejectedNew.copy(updateTime = july),
        ),
        result.memos.toSet(),
      )
      assertEquals(listOf("op-1", "op-2", "op-4", "op-5", "op-6"), result.unsentOperations.map { it.id })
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
      assertEquals(listOf("Local edit"), result?.unsentOperations?.map { it.content })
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
