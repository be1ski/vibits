package space.be1ski.vibits.feature.sync.data.internal

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.data.FakeLocalTransaction
import space.be1ski.vibits.feature.sync.data.LocalWrites
import space.be1ski.vibits.feature.sync.data.OfflineFirstMemosRepository
import space.be1ski.vibits.feature.sync.data.SyncQueueRepositoryImpl
import space.be1ski.vibits.feature.sync.domain.model.DayMarks
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Instant

private const val PREFIX = "vibits_sync_operation_"

/** The cases of RoomSyncOperationStoreTest, whose contract is the same, and those of the browser. */
class BrowserSyncOperationStoreTest {
  // A map lists its keys in the order they were added, which would hide a missing sort.
  private val storage = FakeBrowserStorage().apply { listsKeysBackwards = true }
  private var store = openPage()

  @Test
  fun `when the page is reloaded then every field of an operation is read back`() =
    runTest {
      val update =
        SyncOperation(
          id = "op1",
          type = SyncOperationType.UPDATE,
          memoName = "memos/1",
          content = "Привет, #habits",
          baseContent = "Привет",
          createdAt = Instant.parse("2026-12-01T08:00:00.123Z"),
          status = SyncOperationStatus.FAILED,
        )
      val withoutNameAndContent =
        SyncOperation(
          id = "op2",
          type = SyncOperationType.DELETE,
          memoName = null,
          content = null,
          createdAt = Instant.parse("2026-12-01T08:00:01.456Z"),
          status = SyncOperationStatus.PENDING,
        )
      val marks =
        SyncOperation(
          id = "op3",
          type = SyncOperationType.MARKS,
          memoName = "memos/day",
          content = DayMarks(LocalDate(2026, 12, 1), mapOf("#habits/зарядка" to true, "#habits/b" to false)).toContent(),
          createdAt = Instant.parse("2026-12-01T08:00:02.789Z"),
          status = SyncOperationStatus.IN_PROGRESS,
        )
      store.upsertOperation(update)
      store.upsertOperation(withoutNameAndContent)
      store.upsertOperation(marks)

      reload()

      assertEquals(listOf(update, withoutNameAndContent, marks), store.getAllOperations())
    }

  @Test
  fun `when the status is updated then the new status is stored for that operation only`() =
    runTest {
      store.upsertOperation(operation("op1"))
      store.upsertOperation(operation("op2"))

      listOf(
        SyncOperationStatus.IN_PROGRESS,
        SyncOperationStatus.FAILED,
        SyncOperationStatus.TOO_LONG,
        SyncOperationStatus.SYNCED,
        SyncOperationStatus.PENDING,
      ).forEach { status ->
        store.updateStatus("op1", status)

        assertEquals(mapOf("op1" to status, "op2" to SyncOperationStatus.PENDING), statuses())
      }
    }

  @Test
  fun `when operations have every status then only the pending one is returned as pending`() =
    runTest {
      addOperationWithEachStatus()

      assertEquals(listOf("PENDING"), pending().map { it.id })
    }

  @Test
  fun `when operations in progress are reset then they are pending and the others keep their status`() =
    runTest {
      addOperationWithEachStatus()

      store.resetInProgressToPending()

      assertEquals(
        mapOf(
          "PENDING" to SyncOperationStatus.PENDING,
          "IN_PROGRESS" to SyncOperationStatus.PENDING,
          "FAILED" to SyncOperationStatus.FAILED,
          "TOO_LONG" to SyncOperationStatus.TOO_LONG,
          "SYNCED" to SyncOperationStatus.SYNCED,
        ),
        statuses(),
      )
    }

  @Test
  fun `when synced operations are cleared then the unsent ones stay`() =
    runTest {
      addOperationWithEachStatus()

      store.clearOperations(syncedOnly = true)

      assertEquals(setOf("PENDING", "IN_PROGRESS", "FAILED", "TOO_LONG"), statuses().keys)
    }

  @Test
  fun `when all operations are cleared then the queue stays empty after a reload`() =
    runTest {
      addOperationWithEachStatus()

      store.clearOperations(syncedOnly = false)
      reload()

      assertEquals(emptyList(), store.getAllOperations())
      assertEquals(emptyMap(), storage.entries.toMap())
    }

  @Test
  fun `when operations were created in the same millisecond then they are returned in the order they were added`() =
    runTest {
      val sameTime = "2026-12-01T00:00:00Z"
      store.upsertOperation(operation("b", createdAt = sameTime))
      store.upsertOperation(operation("c", createdAt = sameTime))
      store.upsertOperation(operation("a", createdAt = sameTime))

      assertOrder("b", "c", "a")
    }

  @Test
  fun `when the clock was set back then operations are returned in the order they were added also after a reload`() =
    runTest {
      addOperationsWhileClockGoesBack("update", "delete")

      assertOrder("update", "delete")
      reload()
      assertOrder("update", "delete")
    }

  @Test
  fun `when operations are changed then their order stays`() =
    runTest {
      addOperationsWhileClockGoesBack("first", "second", "third")

      store.updateStatus("first", SyncOperationStatus.IN_PROGRESS)
      store.updateStatus("first", SyncOperationStatus.PENDING)
      store.updateStatus("second", SyncOperationStatus.IN_PROGRESS)
      store.resetInProgressToPending()

      assertOrder("first", "second", "third")
    }

  @Test
  fun `when a stored operation is upserted then it is changed and keeps its place`() =
    runTest {
      val changed = operation("first", content = "Changed")
      val second = operation("second")
      store.upsertOperation(operation("first", content = "Old"))
      store.upsertOperation(second)

      store.upsertOperation(changed)

      assertEquals(listOf(changed, second), pending())
      assertEquals(listOf(changed, second), store.getAllOperations())
    }

  @Test
  fun `when the last operation was removed then a new one is still returned last`() =
    runTest {
      addOperationsWhileClockGoesBack("first", "second", "removed")
      store.removeOperation("removed")

      store.upsertOperation(operation("new", createdAt = "2026-11-01T00:00:00Z"))

      assertOrder("first", "second", "new")
    }

  @Test
  fun `when a text has quotes and line breaks and emoji then it is read back as it was`() =
    runTest {
      val text = "He said \"hi\" \\ {\"a\": 'b'}\r\n\t#habits/зарядка 👍🏽\u2028\u0000end"
      store.upsertOperation(operation("op1", content = text))

      reload()

      assertEquals(listOf(text), store.getAllOperations().map { it.content })
    }

  @Test
  fun `when an entry was stored by this version of the app then later ones read it`() =
    runTest {
      val types = listOf("CREATE", "UPDATE", "DELETE", "MARKS", "UPDATE")
      listOf("P", "I", "F", "L", "S").forEachIndexed { index, status ->
        storage.entries["${PREFIX}op$index"] = entry(place = index + 1, type = types[index], status = status)
      }

      assertEquals(
        listOf(
          stored("op0", SyncOperationType.CREATE, SyncOperationStatus.PENDING),
          stored("op1", SyncOperationType.UPDATE, SyncOperationStatus.IN_PROGRESS),
          stored("op2", SyncOperationType.DELETE, SyncOperationStatus.FAILED),
          stored("op3", SyncOperationType.MARKS, SyncOperationStatus.TOO_LONG),
          stored("op4", SyncOperationType.UPDATE, SyncOperationStatus.SYNCED),
        ),
        store.getAllOperations(),
      )
    }

  @Test
  fun `when two tabs gave the same place then the order is that of the IDs however the browser lists them`() =
    runTest {
      storage.entries["${PREFIX}b"] = entry(place = 1)
      storage.entries["${PREFIX}a"] = entry(place = 1)
      storage.entries["${PREFIX}c"] = entry(place = 1)

      listOf(true, false).forEach { backwards ->
        storage.listsKeysBackwards = backwards
        assertOrder("a", "b", "c")
      }

      store.upsertOperation(operation("a", memoName = "memos/new", createdAt = "2027-01-01T00:00:00Z"))

      listOf(true, false).forEach { backwards ->
        storage.listsKeysBackwards = backwards
        assertOrder("a", "b", "c")
      }
    }

  @Test
  fun `when another tab adds an operation while this one completes one then both changes are stored`() =
    runTest {
      val otherTab = openPage()
      val sent = operation("sent")
      val added = operation("added")
      store.upsertOperation(sent)
      storage.beforeWrite(1) { launch(start = CoroutineStart.UNDISPATCHED) { otherTab.upsertOperation(added) } }

      store.updateStatus("sent", SyncOperationStatus.SYNCED)

      val expected = listOf(sent.copy(status = SyncOperationStatus.SYNCED), added)
      assertEquals(expected, store.getAllOperations())
      assertEquals(expected, otherTab.getAllOperations())
    }

  @Test
  fun `when an operation is gone then a change of its status does not bring it back`() =
    runTest {
      store.upsertOperation(operation("op1"))
      openPage().removeOperation("op1")

      store.updateStatus("op1", SyncOperationStatus.SYNCED)

      assertEquals(emptyMap(), storage.entries.toMap())
    }

  @Test
  fun `when the storage has no free character then a waiting operation still goes through every status and is removed`() =
    runTest {
      store.upsertOperation(operation("op1"))
      storage.limit = storage.size

      SyncOperationStatus.entries.forEach {
        store.updateStatus("op1", it)
        assertEquals(mapOf("op1" to it), statuses())
      }
      store.clearOperations(syncedOnly = true)

      assertEquals(emptyMap(), storage.entries.toMap())
    }

  @Test
  fun `when an entry cannot be read then it is a refused operation without a name that has the stored value as its text`() =
    runTest {
      listOf(
        "",
        "{\"place\":1,\"type\":\"UPD",
        "null",
        "5",
        "[]",
        "\"text\"",
        entry(place = 1, type = "MOVE"),
        entry(place = 1, status = "X"),
        entry(place = 1, status = "PENDING"),
        entry(place = 1).replace("\"baseContent\":\"Base\",", ""),
        entry(place = 1).replace("{", "{\"color\":\"red\","),
        entry(place = 1).replace("\"place\":1", "\"place\":null"),
        entry(place = 1) + "}",
      ).forEach { value ->
        storage.entries["${PREFIX}op1"] = value

        assertEquals(listOf(unreadable("op1", value)), store.getAllOperations(), value)
      }
    }

  @Test
  fun `when entries cannot be read then they stand behind the good ones and are not pending and count as unsent changes`() =
    runTest {
      val good = operation("z-good")
      storage.entries["${PREFIX}b"] = "broken"
      storage.entries["${PREFIX}a"] = entry(place = 1, type = "MOVE")
      store.upsertOperation(good)

      val leftovers = listOf(unreadable("a", entry(place = 1, type = "MOVE")), unreadable("b", "broken"))
      assertEquals(listOf(good) + leftovers, store.getAllOperations())
      assertEquals(listOf(good), pending())
      assertTrue(leftovers.all { it.isLeftover })

      store.removeOperation("z-good")
      val repository =
        OfflineFirstMemosRepository(FakeMemoCache(), SyncQueueRepositoryImpl(store), LocalWrites(FakeLocalTransaction))
      assertTrue(repository.hasUnsentChanges())
    }

  @Test
  fun `when an entry cannot be read then nothing writes over it`() =
    runTest {
      storage.entries["${PREFIX}op1"] = "broken"

      assertFailsWith<IllegalStateException> { store.upsertOperation(operation("op1")) }
      SyncOperationStatus.entries.forEach { store.updateStatus("op1", it) }
      store.resetInProgressToPending()
      store.clearOperations(syncedOnly = true)

      assertEquals(mapOf("${PREFIX}op1" to "broken"), storage.entries.toMap())
    }

  @Test
  fun `when an entry cannot be read then it can be removed by its ID and with the whole queue`() =
    runTest {
      storage.entries["${PREFIX}op1"] = "broken"
      storage.entries["${PREFIX}op2"] = "broken too"

      store.removeOperation("op1")
      assertEquals(mapOf("${PREFIX}op2" to "broken too"), storage.entries.toMap())

      store.clearOperations(syncedOnly = false)
      assertEquals(emptyMap(), storage.entries.toMap())
    }

  @Test
  fun `when an entry cannot be read then the log names its key once per page and never its value`() =
    runTest {
      Log.clear()
      storage.entries["${PREFIX}op1"] = "broken secret"
      storage.entries["${PREFIX}op2"] = "broken secret"

      repeat(3) { store.getAllOperations() }

      val messages = Log.logs.map { it.message }
      assertEquals(1, messages.count { "${PREFIX}op1" in it })
      assertEquals(1, messages.count { "${PREFIX}op2" in it })
      assertTrue(messages.none { "secret" in it })
    }

  @Test
  fun `when the queue is cleared then only its own entries go`() =
    runTest {
      val foreign = mapOf("vibits_token" to entry(place = 9, status = "S"), "other" to "text")
      storage.entries += foreign
      storage.entries["${PREFIX}broken"] = "broken"
      addOperationWithEachStatus()

      store.clearOperations(syncedOnly = true)

      assertEquals(listOf("PENDING", "IN_PROGRESS", "FAILED", "TOO_LONG", "broken"), store.getAllOperations().map { it.id })
      assertEquals(foreign, storage.entries.filterKeys { !it.startsWith(PREFIX) })

      store.clearOperations(syncedOnly = false)

      assertEquals(foreign, storage.entries.toMap())
    }

  @Test
  fun `when a pending operation is refused then the observed count and the refused operations follow in queue order`() =
    runTest {
      addOperationWithEachStatus()
      val refused = operation("refused", status = SyncOperationStatus.FAILED)
      store.upsertOperation(refused)
      val pendingCounts = Channel<Int>(Channel.UNLIMITED)
      val refusals = Channel<List<SyncOperation>>(Channel.UNLIMITED)
      backgroundScope.launch { store.observePendingCount().collect(pendingCounts::send) }
      backgroundScope.launch { store.observeRefused().collect(refusals::send) }
      val failed = operation("FAILED", status = SyncOperationStatus.FAILED)
      val tooLong = operation("TOO_LONG", status = SyncOperationStatus.TOO_LONG)
      assertEquals(1, pendingCounts.receive())
      assertEquals(listOf(failed, tooLong, refused), refusals.receive())

      store.updateStatus("PENDING", SyncOperationStatus.TOO_LONG)

      assertEquals(0, pendingCounts.receive())
      assertEquals(listOf(operation("PENDING", status = SyncOperationStatus.TOO_LONG), failed, tooLong, refused), refusals.receive())
    }

  @Test
  fun `when the queue was there before the page then every subscriber gets its present state and a late one too`() =
    runTest {
      storage.entries["${PREFIX}broken"] = "broken"
      store.upsertOperation(operation("op1"))
      reload()
      val counts = observe(store.observePendingCount())
      val refusals = observe(store.observeRefused())
      assertEquals(listOf(1), counts)
      assertEquals(listOf(listOf(unreadable("broken", "broken"))), refusals)

      store.upsertOperation(operation("op2"))
      store.removeOperation("broken")
      val lateCounts = observe(store.observePendingCount())
      val lateRefusals = observe(store.observeRefused())
      store.removeOperation("op1")

      assertEquals(listOf(1, 2, 1), counts)
      assertEquals(listOf(listOf(unreadable("broken", "broken")), emptyList()), refusals)
      assertEquals(listOf(2, 1), lateCounts)
      assertEquals(listOf(emptyList()), lateRefusals)
    }

  private fun openPage() = BrowserSyncOperationStore(UndoableStorage(storage))

  /** Collects at once, as the app does on the main thread of the browser. */
  @OptIn(ExperimentalCoroutinesApi::class)
  private fun <T> TestScope.observe(flow: Flow<T>): List<T> {
    val values = mutableListOf<T>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { flow.collect(values::add) }
    return values
  }

  private fun reload() {
    store = openPage()
  }

  private suspend fun assertOrder(vararg ids: String) {
    assertEquals(ids.toList(), pending().map { it.id })
    assertEquals(ids.toList(), store.getAllOperations().map { it.id })
  }

  private suspend fun pending(): List<SyncOperation> = store.getAllOperations().filter { it.status == SyncOperationStatus.PENDING }

  private suspend fun addOperationsWhileClockGoesBack(vararg ids: String) {
    ids.forEachIndexed { index, id ->
      store.upsertOperation(operation(id, createdAt = "2026-12-01T00:00:0${9 - index}Z"))
    }
  }

  private suspend fun addOperationWithEachStatus() {
    SyncOperationStatus.entries.forEach { store.upsertOperation(operation(it.name, status = it)) }
  }

  private suspend fun statuses(): Map<String, SyncOperationStatus> = store.getAllOperations().associate { it.id to it.status }

  private fun operation(
    id: String,
    memoName: String = "memos/1",
    content: String = "Text",
    createdAt: String = "2026-12-01T00:00:00Z",
    status: SyncOperationStatus = SyncOperationStatus.PENDING,
  ) = SyncOperation(
    id = id,
    type = SyncOperationType.UPDATE,
    memoName = memoName,
    content = content,
    createdAt = Instant.parse(createdAt),
    status = status,
  )

  /** Written by hand: the stored form has to stay readable, whatever the code makes of it. */
  private fun entry(
    place: Int,
    type: String = "UPDATE",
    status: String = "P",
  ) = "{\"place\":$place,\"type\":\"$type\",\"memoName\":\"memos/1\",\"content\":\"Text\",\"baseContent\":\"Base\"," +
    "\"createdAt\":1796083200123,\"status\":\"$status\"}"

  private fun stored(
    id: String,
    type: SyncOperationType,
    status: SyncOperationStatus,
  ) = SyncOperation(id, type, "memos/1", "Text", "Base", Instant.parse("2026-12-01T00:00:00.123Z"), status)

  private fun unreadable(
    id: String,
    value: String,
  ) = SyncOperation(
    id = id,
    type = SyncOperationType.UPDATE,
    memoName = null,
    content = value,
    baseContent = null,
    createdAt = Instant.parse("1970-01-01T00:00:00Z"),
    status = SyncOperationStatus.FAILED,
  )
}
