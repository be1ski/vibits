package space.be1ski.vibits.feature.sync.data.room

import androidx.room.Room
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.memos.data.room.MemoDatabase
import space.be1ski.vibits.feature.memos.data.room.MemoDatabaseConstructor
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class RoomSyncOperationStoreTest {
  private val directory = createTempDirectory("vibits-sync-queue").toFile()
  private var database = openDatabase()
  private val store = RoomSyncOperationStore { database.syncOperationDao() }

  @AfterTest
  fun tearDown() {
    database.close()
    directory.deleteRecursively()
  }

  @Test
  fun `when the database is reopened then every field of an operation is read back`() =
    runTest {
      val update =
        SyncOperation(
          id = "op1",
          type = SyncOperationType.UPDATE,
          memoName = "memos/1",
          content = "Привет, #habits",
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
      store.upsertOperation(update)
      store.upsertOperation(withoutNameAndContent)

      reopen()

      assertEquals(listOf(update, withoutNameAndContent), store.getAllOperations())
    }

  @Test
  fun `when the status is updated then the new status is stored for that operation only`() =
    runTest {
      store.upsertOperation(operation("op1"))
      store.upsertOperation(operation("op2"))

      listOf(
        SyncOperationStatus.IN_PROGRESS,
        SyncOperationStatus.FAILED,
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

      assertEquals(listOf("PENDING"), store.getPendingOperations().map { it.id })
    }

  @Test
  fun `when the memo name is updated then the new name is stored for that operation only`() =
    runTest {
      store.upsertOperation(operation("op1", memoName = "local/1"))
      store.upsertOperation(operation("op2", memoName = "local/2"))

      store.updateMemoName("op1", "memos/1")

      assertEquals(listOf("memos/1", "local/2"), store.getAllOperations().map { it.memoName })
    }

  @Test
  fun `when the content of a pending operation is updated then it is stored and reported`() =
    runTest {
      store.upsertOperation(operation("op1", content = "Old"))
      store.upsertOperation(operation("op2", content = "Other"))

      assertTrue(store.updateContent("op1", "New"))

      assertEquals(listOf("New", "Other"), store.getAllOperations().map { it.content })
    }

  @Test
  fun `when the operation is not pending then its content stays and the update is reported as not done`() =
    runTest {
      listOf(SyncOperationStatus.IN_PROGRESS, SyncOperationStatus.FAILED, SyncOperationStatus.SYNCED).forEach { status ->
        store.upsertOperation(operation(status.name, content = "Old", status = status))

        assertFalse(store.updateContent(status.name, "New"), status.name)
      }

      assertEquals(listOf("Old", "Old", "Old"), store.getAllOperations().map { it.content })
    }

  @Test
  fun `when the operation does not exist then the content update is reported as not done`() =
    runTest {
      assertFalse(store.updateContent("missing", "New"))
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

      assertEquals(setOf("PENDING", "IN_PROGRESS", "FAILED"), statuses().keys)
    }

  @Test
  fun `when all operations are cleared then the queue stays empty after reopening`() =
    runTest {
      addOperationWithEachStatus()

      store.clearOperations(syncedOnly = false)
      reopen()

      assertEquals(emptyList(), store.getAllOperations())
    }

  @Test
  fun `when operations have different statuses then pending and failed ones are counted apart`() =
    runTest {
      addOperationWithEachStatus()
      store.upsertOperation(operation("failed2", status = SyncOperationStatus.FAILED))

      assertEquals(1, store.getPendingCount())
      assertEquals(2, store.getFailedCount())
    }

  @Test
  fun `when a pending operation fails then both observed counts follow`() =
    runTest {
      addOperationWithEachStatus()
      store.upsertOperation(operation("failed2", status = SyncOperationStatus.FAILED))
      val pendingCounts = Channel<Int>(Channel.UNLIMITED)
      val failedCounts = Channel<Int>(Channel.UNLIMITED)
      backgroundScope.launch { store.observePendingCount().distinctUntilChanged().collect(pendingCounts::send) }
      backgroundScope.launch { store.observeFailedCount().distinctUntilChanged().collect(failedCounts::send) }
      assertEquals(1, pendingCounts.receive())
      assertEquals(2, failedCounts.receive())

      store.updateStatus("PENDING", SyncOperationStatus.FAILED)

      assertEquals(0, pendingCounts.receive())
      assertEquals(3, failedCounts.receive())
      assertEquals(0, store.getPendingCount())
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
  fun `when the clock was set back then operations are returned in the order they were added`() =
    runTest {
      addOperationsWhileClockGoesBack("update", "delete")

      assertOrder("update", "delete")
    }

  @Test
  fun `when operations are changed then their order stays`() =
    runTest {
      addOperationsWhileClockGoesBack("first", "second", "third")

      store.updateStatus("first", SyncOperationStatus.IN_PROGRESS)
      store.updateMemoName("first", "memos/renamed")
      store.updateStatus("first", SyncOperationStatus.PENDING)
      store.updateContent("second", "Changed")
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

      assertEquals(listOf(changed, second), store.getPendingOperations())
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

  private suspend fun assertOrder(vararg ids: String) {
    assertEquals(ids.toList(), store.getPendingOperations().map { it.id })
    assertEquals(ids.toList(), store.getAllOperations().map { it.id })
  }

  private suspend fun addOperationsWhileClockGoesBack(vararg ids: String) {
    ids.forEachIndexed { index, id ->
      store.upsertOperation(operation(id, createdAt = "2026-12-01T00:00:0${9 - index}Z"))
    }
  }

  private suspend fun addOperationWithEachStatus() {
    SyncOperationStatus.entries.forEach { store.upsertOperation(operation(it.name, status = it)) }
  }

  private suspend fun statuses(): Map<String, SyncOperationStatus> = store.getAllOperations().associate { it.id to it.status }

  private fun reopen() {
    database.close()
    database = openDatabase()
  }

  private fun openDatabase(): MemoDatabase =
    Room
      .databaseBuilder<MemoDatabase>(name = File(directory, "memos.db").path, factory = MemoDatabaseConstructor::initialize)
      .setDriver(ReverseUnorderedSelectsDriver())
      .build()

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
}

// A table scan returns rows in insertion order by itself, which would hide a missing ORDER BY.
private class ReverseUnorderedSelectsDriver : SQLiteDriver {
  override fun open(fileName: String): SQLiteConnection =
    BundledSQLiteDriver().open(fileName).also { it.execSQL("PRAGMA reverse_unordered_selects = ON") }
}
