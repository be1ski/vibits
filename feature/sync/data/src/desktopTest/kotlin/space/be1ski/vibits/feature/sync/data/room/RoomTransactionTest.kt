package space.be1ski.vibits.feature.sync.data.room

import androidx.room.Room
import androidx.room.execSQL
import androidx.room.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import space.be1ski.vibits.feature.habits.domain.model.DailyMemoChange
import space.be1ski.vibits.feature.memos.data.room.MemoDatabase
import space.be1ski.vibits.feature.memos.data.room.MemoDatabaseConstructor
import space.be1ski.vibits.feature.memos.data.room.RoomMemoCache
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.sync.data.Claim
import space.be1ski.vibits.feature.sync.data.DAY
import space.be1ski.vibits.feature.sync.data.FakeMemosServer
import space.be1ski.vibits.feature.sync.data.LocalWrites
import space.be1ski.vibits.feature.sync.data.OfflineFirstMemosRepository
import space.be1ski.vibits.feature.sync.data.SyncDevice
import space.be1ski.vibits.feature.sync.data.SyncLocalStore
import space.be1ski.vibits.feature.sync.data.SyncQueueRepositoryImpl
import space.be1ski.vibits.feature.sync.data.dailyText
import space.be1ski.vibits.feature.sync.data.mark
import space.be1ski.vibits.feature.sync.data.settledMemos
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.DayMarks
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class RoomTransactionTest {
  private val directory = createTempDirectory("vibits-transaction").toFile()
  private var database = openDatabase()
  private val cache = RoomMemoCache { database.memoDao() }
  private val queue = SyncQueueRepositoryImpl(RoomSyncOperationStore { database.syncOperationDao() })
  private val localWrites = LocalWrites(RoomLocalTransaction { database })
  private val june = Instant.parse("2026-06-01T08:00:00.123Z")
  private val july = Instant.parse("2026-07-01T08:00:00.456Z")
  private val august = Instant.parse("2026-08-01T08:00:00.789Z")
  private val stored = Memo(name = "memos/1", content = "Stored", createTime = june, updateTime = june)
  private val webMemo = Memo(name = "memos/web", content = "From the web", createTime = july, updateTime = july)
  private val update =
    SyncOperation(id = "op-1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "Local text", createdAt = july)

  @AfterTest
  fun tearDown() {
    database.close()
    directory.deleteRecursively()
  }

  @Test
  fun `when the last write of a Keep server choice fails then the queue and the cache stay as they were and nothing is sent`() =
    runTest {
      val server = FakeMemosServer(stored.copy(content = "Web text", updateTime = august), webMemo)
      storeEditedMemo()
      queue.addOperation(update.copy(id = "op-2", memoName = "memos/2"))
      val before = tables()
      failOn("DELETE ON sync_operations WHEN OLD.id = 'op-2'")
      val questions = listOf(question(update), question(update.copy(id = "op-2", memoName = "memos/2")))

      val result = assertWriteRefused(engine(server).resolveConflicts(questions, ConflictChoice.KEEP_SERVER))

      assertNull(result.memos)
      assertEquals(before, tables())
      assertEquals(emptyList(), server.acceptedWrites)
    }

  @Test
  fun `when the server list of Keep server cannot be stored then the choice stays done and the cache is as before`() =
    runTest {
      val server = FakeMemosServer(stored.copy(content = "Web text", updateTime = august), webMemo)
      storeEditedMemo()
      failOn("INSERT ON memos WHEN NEW.name = 'memos/web'")

      val result = assertWriteRefused(engine(server).resolveConflicts(listOf(question(update)), ConflictChoice.KEEP_SERVER))

      assertEquals(listOf(stored), result.memos)
      assertEquals(listOf(stored) to emptyList(), tables())
      assertEquals(emptyList(), server.acceptedWrites)
    }

  @Test
  fun `when the last write of Keep local for a missing memo fails then nothing is changed or sent and the next sync asks again`() =
    runTest {
      val server = FakeMemosServer(webMemo)
      cache.upsertMemo(stored)
      queue.addOperation(update.copy(id = "op-rejected", content = "Rejected", baseContent = "Stored", status = SyncOperationStatus.FAILED))
      val correction = update.copy(baseContent = "Rejected")
      queue.addOperation(correction)
      val questions = assertIs<SyncResult.Success>(engine(server).performSync()).conflicts
      assertEquals(listOf(correction), questions.map { it.operation })
      val before = tables()
      failOn("DELETE ON memos WHEN OLD.name = 'memos/1'")

      val result = assertWriteRefused(engine(server).resolveConflicts(questions, ConflictChoice.KEEP_LOCAL))

      assertNull(result.memos)
      assertEquals(before, tables())
      stopFailing()
      assertEquals(questions, assertIs<SyncResult.Success>(engine(server).performSync()).conflicts)
      assertEquals(emptyList(), server.triedWrites)
    }

  @Test
  fun `when the new name of marks cannot be stored for the edit behind them then both keep the old one and the next sync sends both`() =
    runTest {
      val server = FakeMemosServer()
      server.archived += Memo("memos/day", "archived", createTime = june, updateTime = june)
      val marks =
        SyncOperation(
          "op-marks",
          SyncOperationType.MARKS,
          "memos/day",
          DayMarks(DAY, mapOf("#habits/a" to true)).toContent(),
          createdAt = july,
        )
      val edit =
        SyncOperation(
          "op-edit",
          SyncOperationType.UPDATE,
          "memos/day",
          dailyText("a") + "note",
          baseContent = dailyText("a"),
          createdAt = july,
        )
      cache.upsertMemo(Memo("memos/day", dailyText("a"), createTime = july, updateTime = july))
      queue.addOperation(marks)
      queue.addOperation(edit)
      val before = tables()
      failOn("INSERT ON sync_operations WHEN NEW.id = 'op-edit'")

      assertWriteRefused(engine(server).performSync())

      assertEquals(before.first to listOf(marks.copy(status = SyncOperationStatus.IN_PROGRESS), edit), tables())
      stopFailing()
      val memo = engine(server).performSync().settledMemos().single()
      assertEquals(dailyText("a") + "note", memo.content)
      assertNotEquals("memos/day", memo.name)
      assertEquals(listOf(memo) to emptyList(), tables())
      assertEquals(listOf(memo), server.memos.toList())
    }

  @Test
  fun `when an accepted operation cannot be stored then both tables stay as before it and the next sync settles it without a request`() =
    runTest {
      val server = FakeMemosServer(stored)
      val engine = engine(server)
      storeEditedMemo()
      failOn("UPDATE ON sync_operations WHEN NEW.status = 'SYNCED'")
      var beforeCompletion: Pair<List<Memo>, List<SyncOperation>>? = null
      server.beforeUpdateReturns = { beforeCompletion = tables() }

      val result = assertWriteRefused(engine.performSync())

      assertEquals(listOf("Local text"), result.memos?.map { it.content })
      assertEquals(listOf(stored) to listOf(update.copy(status = SyncOperationStatus.IN_PROGRESS)), beforeCompletion)
      assertEquals(beforeCompletion, tables())
      assertEquals(listOf("UPDATE memos/1 Local text"), server.acceptedWrites)

      stopFailing()
      engine.performSync().settledMemos()
      assertEquals(listOf("UPDATE memos/1 Local text"), server.triedWrites)
      assertEquals(listOf(stored.copy(content = "Local text")) to emptyList(), tables())
    }

  @Test
  fun `when the CREATE was accepted but cannot be stored then after a restart there is one memo on the server and one card`() =
    runTest {
      val server = FakeMemosServer()
      val note = OfflineFirstMemosRepository(cache, queue, localWrites).createMemoLocally("New note")
      failOn("UPDATE ON sync_operations WHEN NEW.status = 'SYNCED'")

      assertWriteRefused(engine(server).performSync())

      assertEquals(listOf(SyncOperationStatus.IN_PROGRESS), queue.getAllOperations().map { it.status })
      assertEquals(listOf("CREATE New note"), server.acceptedWrites)
      stopFailing()
      database.close()
      database = openDatabase()

      val memos = engine(server).performSync().settledMemos()

      assertEquals(listOf(note.name to "New note"), memos.map { it.name to it.content })
      assertEquals(listOf(note.name to "New note"), server.memos.map { it.name to it.content })
      assertEquals(listOf("CREATE New note"), server.acceptedWrites)
      assertEquals(memos to emptyList(), tables())
    }

  @Test
  fun `when no list was loaded yet and a note waits then after a restart it is shown before the first request`() =
    runTest {
      val note = OfflineFirstMemosRepository(cache, queue, localWrites).createMemoLocally("New note")
      database.close()
      database = openDatabase()

      val shown = OfflineFirstMemosRepository(cache, queue, LocalWrites(RoomLocalTransaction { database })).getCachedMemos()

      assertEquals(listOf(note.name to "New note"), shown.map { it.name to it.content })
    }

  @Test
  fun `when the last write of an answer to refusals fails then nothing is changed or sent`() =
    runTest {
      mapOf(
        RefusalChoice.SEND_AGAIN to "UPDATE ON sync_operations WHEN OLD.id = 'op-2'",
        RefusalChoice.DISCARD to "DELETE ON memos WHEN OLD.name = 'memos/new'",
      ).forEach { (choice, lastWrite) ->
        val server = FakeMemosServer(stored)
        cache.replaceMemos(listOf(stored, stored.copy(name = "memos/new")))
        queue.clearOperations(syncedOnly = false)
        queue.addOperation(update.copy(baseContent = "Stored", status = SyncOperationStatus.FAILED))
        queue.addOperation(
          SyncOperation("op-2", SyncOperationType.CREATE, "memos/new", "New", createdAt = july, status = SyncOperationStatus.TOO_LONG),
        )
        val before = tables()
        failOn(lastWrite)

        val result = assertWriteRefused(engine(server).answerRefused(queue.getAllOperations(), choice))

        assertNull(result.memos, "$choice")
        assertEquals(before, tables(), "$choice")
        assertEquals(emptyList(), server.requests, "$choice")
        stopFailing()
      }
    }

  @Test
  fun `when a refused note is discarded then it is gone during the request, after its failure and after a restart`() =
    runTest {
      val server = FakeMemosServer()
      val repository = OfflineFirstMemosRepository(cache, queue, localWrites)
      val note = repository.createMemoLocally("New note")
      queue.addOperation(SyncOperation("op-edit", SyncOperationType.UPDATE, note.name, "Edited", note.content, createdAt = august))
      server.writeFailure = { MemosHttpException(400) }
      assertEquals(listOf("Edited"), engine(server).performSync().settledMemos().map { it.content })
      var duringRequest: List<Memo>? = null
      server.beforeListReturns = {
        duringRequest = repository.getCachedMemos()
        throw RuntimeException("connection lost")
      }

      val result = assertIs<SyncResult.Error>(engine(server).answerRefused(queue.getAllOperations(), RefusalChoice.DISCARD))

      assertEquals<List<Memo>?>(emptyList(), duringRequest)
      assertEquals<List<Memo>?>(emptyList(), result.memos)
      database.close()
      database = openDatabase()
      assertEquals(emptyList<Memo>() to emptyList(), tables())
    }

  @Test
  fun `when the queue and a memo are changed during a transaction then both wait for its end and nothing is lost`() =
    runTest {
      val insideTransaction = CompletableDeferred<Unit>()
      val gate = CompletableDeferred<Unit>()
      val cacheWithGate =
        object : MemoCache by cache {
          override suspend fun upsertMemo(memo: Memo) {
            cache.upsertMemo(memo)
            insideTransaction.complete(Unit)
            gate.await()
          }
        }
      val repository = OfflineFirstMemosRepository(cacheWithGate, queue, localWrites)
      val localStore = SyncLocalStore(cacheWithGate, queue, localWrites, generation = 0)
      storeEditedMemo()
      val sentUpdate = Claim.Send(update, DailyMemoChange.Update("memos/1", "Local text"))
      val outsideOperation = SyncOperation(id = "op-outside", type = SyncOperationType.DELETE, memoName = "memos/2", createdAt = august)

      // A scope of its own: a transaction cannot be cancelled, so after a deadlock the test would wait for its children forever.
      val operations = CoroutineScope(Dispatchers.Default)
      withContext(Dispatchers.Default) {
        withTimeout(10.seconds) {
          val completion = operations.async { localStore.completeRequest(sentUpdate, stored.copy(content = "Local text")) }
          insideTransaction.await()
          val outsideWrite = operations.async { queue.addOperation(outsideOperation) }
          val localChange = operations.async { repository.createMemoLocally("New note") }
          delay(300.milliseconds)
          assertFalse(outsideWrite.isCompleted)
          assertFalse(localChange.isCompleted)

          gate.complete(Unit)
          awaitAll(completion, outsideWrite, localChange)
        }
      }

      assertEquals(listOf(stored.copy(content = "Local text")), cache.readMemos())
      assertEquals(
        setOf("Local text" to SyncOperationStatus.SYNCED, null to SyncOperationStatus.PENDING, "New note" to SyncOperationStatus.PENDING),
        queue.getAllOperations().map { it.content to it.status }.toSet(),
      )
    }

  private fun openDatabase(): MemoDatabase =
    Room
      .databaseBuilder<MemoDatabase>(name = File(directory, "memos.db").path, factory = MemoDatabaseConstructor::initialize)
      .setDriver(BundledSQLiteDriver())
      .build()

  private fun engine(server: FakeMemosServer) = SyncDevice(server, cache, queue, localWrites).engine

  private suspend fun storeEditedMemo() {
    cache.upsertMemo(stored)
    queue.addOperation(update)
  }

  private suspend fun tables(): Pair<List<Memo>, List<SyncOperation>> = cache.readMemos() to queue.getAllOperations()

  /** The transaction ended at the trigger, not at an earlier step that had changed nothing yet. */
  private fun assertWriteRefused(result: SyncResult): SyncResult.Error {
    val error = assertIs<SyncResult.Error>(result)
    assertContains(error.exception?.message.orEmpty(), "write refused")
    return error
  }

  private fun question(operation: SyncOperation) =
    SyncConflict(operation, setOf(operation.id), localMemo = null, serverMemo = stored.copy(content = "Web text", updateTime = august))

  private suspend fun stopFailing() = database.useWriterConnection { it.execSQL("DROP TRIGGER failure") }

  private suspend fun failOn(write: String) {
    database.useWriterConnection {
      it.execSQL("CREATE TRIGGER failure BEFORE $write BEGIN SELECT RAISE(ABORT, 'write refused'); END")
    }
  }
}
