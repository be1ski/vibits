package space.be1ski.vibits.feature.sync.data.room

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.memos.data.room.MemoDatabase
import space.be1ski.vibits.feature.memos.data.room.MemoDatabaseConstructor
import space.be1ski.vibits.feature.memos.data.room.RoomMemoCache
import space.be1ski.vibits.feature.memos.domain.model.ExceededLimit
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.sync.data.FakeMemosServer
import space.be1ski.vibits.feature.sync.data.LocalWrites
import space.be1ski.vibits.feature.sync.data.SyncDevice
import space.be1ski.vibits.feature.sync.data.SyncQueueRepositoryImpl
import space.be1ski.vibits.feature.sync.data.dailyMemo
import space.be1ski.vibits.feature.sync.data.forgetRefusals
import space.be1ski.vibits.feature.sync.data.mark
import space.be1ski.vibits.feature.sync.data.memo
import space.be1ski.vibits.feature.sync.data.syncedMemos
import space.be1ski.vibits.feature.sync.data.updateMemo
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/** Refused changes on a database file that is closed and opened again. */
class RefusalRestartTest {
  private val directory = createTempDirectory("vibits-refusals").toFile()
  private var database = openDatabase()

  @AfterTest
  fun tearDown() {
    database.close()
    directory.deleteRecursively()
  }

  @Test
  fun `when the app starts again then refused changes are in the view and in the status of the queue and are not sent`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "one"), memo("memos/2", "two"), dailyMemo("a"))
      server.writeFailure = { if ("long" in it) MemosHttpException(429, ExceededLimit.MEMO_LENGTH) else MemosHttpException(400) }
      val device = device(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "one, edited")
      device.memos.deleteMemo(memo("memos/2", "two"))
      device.memos.createMemo("a long note")
      device.mark("b")
      val shown = device.syncedMemos().toSet()
      val refused = device.queue.getAllOperations()
      assertEquals(
        listOf(SyncOperationStatus.FAILED, SyncOperationStatus.FAILED, SyncOperationStatus.TOO_LONG, SyncOperationStatus.FAILED),
        refused.map { it.status },
      )
      server.forgetRefusals()

      val restarted = restartedDevice(server)

      assertEquals(shown, restarted.memos.cachedMemos().toSet())
      assertEquals(SyncStatus(refused = refused), restarted.queue.observeSyncStatus().first())
      assertEquals(shown, restarted.syncedMemos().toSet())
      assertEquals(refused, restarted.queue.getAllOperations())
      assertEquals(emptyList(), server.triedWrites)
    }

  @Test
  fun `when the other device deleted the memo of a refused UPDATE then after a start and a list its text has the old date`() =
    runTest {
      val longAgo = Instant.parse("2026-02-01T00:00:00Z")
      val server = FakeMemosServer(memo("memos/1", "note").copy(createTime = longAgo))
      val device = device(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "refused text")
      server.writeFailure = { MemosHttpException(400) }
      device.syncedMemos()
      server.memos.clear()
      val expected = listOf(Triple("memos/1", "refused text", longAgo))

      assertEquals(expected, restartedDevice(server).syncedMemos().map { it.nameTextAndDate() })
      assertEquals(expected, restartedDevice(server).memos.cachedMemos().map { it.nameTextAndDate() })
    }

  private fun Memo.nameTextAndDate() = Triple(name, content, createTime)

  private fun restartedDevice(server: FakeMemosServer): SyncDevice {
    database.close()
    database = openDatabase()
    return device(server)
  }

  private fun device(server: FakeMemosServer): SyncDevice {
    val opened = database
    return SyncDevice(
      server,
      RoomMemoCache { opened.memoDao() },
      SyncQueueRepositoryImpl(RoomSyncOperationStore { opened.syncOperationDao() }),
      LocalWrites(RoomLocalTransaction { opened }),
    )
  }

  private fun openDatabase(): MemoDatabase =
    Room
      .databaseBuilder<MemoDatabase>(name = File(directory, "memos.db").path, factory = MemoDatabaseConstructor::initialize)
      .setDriver(BundledSQLiteDriver())
      .build()
}
