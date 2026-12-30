package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

private const val BAD_REQUEST = 400

class SyncScenarioTest {
  private val day = LocalDate(2026, 12, 30)

  @Test
  fun `when a mark is queued offline then after a start the next mark builds on it and the server gets all marks`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      device.engine.performSync()
      server.listFailure = { RuntimeException("offline") }
      device.mark("b")
      assertIs<SyncResult.Error>(device.engine.performSync())

      server.listFailure = { null }
      val restarted = device.restarted()
      assertIs<SyncResult.Success>(restarted.engine.performSync())
      restarted.mark("c")
      assertIs<SyncResult.Success>(restarted.engine.performSync())

      assertEquals(listOf("abc"), server.memos.marks())
    }

  @Test
  fun `when the first mark of a day is queued offline then after a start the next mark goes to the same daily memo`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      server.listFailure = { RuntimeException("offline") }
      device.mark("a")
      assertIs<SyncResult.Error>(device.engine.performSync())

      server.listFailure = { null }
      val restarted = device.restarted()
      assertIs<SyncResult.Success>(restarted.engine.performSync())
      restarted.mark("b")
      assertIs<SyncResult.Success>(restarted.engine.performSync())

      assertEquals(listOf("ab"), server.memos.marks())
    }

  @Test
  fun `when a mark is made while an update is sent then it is in the result and in the view and the next sync sends it`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.mark("b")
      server.beforeUpdateReturns = { device.mark("c") }

      val result = assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(listOf("abc"), result.syncedMemos.marks())
      assertEquals(listOf("abc"), device.memos.cachedMemos().marks())
      assertEquals(listOf("ab"), server.memos.marks())
      assertEquals(1, device.queue.getPendingOperations().size)

      assertIs<SyncResult.Success>(device.engine.performSync())
      assertEquals(listOf("abc"), server.memos.marks())
    }

  @Test
  fun `when a note is created during a sync then it is in the result of that sync`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("first")
      server.beforeCreateReturns = { device.memos.createMemo("second") }

      val result = assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(setOf("first", "second"), result.syncedMemos.texts())
    }

  @Test
  fun `when a DELETE is queued then a refresh does not bring the memo back`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.deleteMemo("memos/1")
      server.writeFailure = { RuntimeException("offline") }
      assertIs<SyncResult.Error>(device.engine.performSync())
      assertEquals(emptyList(), device.memos.cachedMemos())

      server.writeFailure = { null }
      val result = assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(emptyList(), result.syncedMemos)
      assertEquals(emptyList(), server.memos.toList())
    }

  @Test
  fun `when a note is changed during the first fetch then the change is in the result`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      server.beforeListReturns = { device.memos.updateMemo("memos/1", "edited") }

      val result = assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(setOf("edited"), result.syncedMemos.texts())
      assertEquals(setOf("edited"), server.memos.texts())
    }

  @Test
  fun `when notes are changed during the second fetch then the changes are in the result and stay queued`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.createMemo("sent")
      server.beforeCreateReturns = {
        server.beforeListReturns = {
          device.memos.updateMemo("memos/1", "edited")
          device.memos.createMemo("late")
        }
      }

      val result = assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(setOf("edited", "sent", "late"), result.syncedMemos.texts())
      assertEquals(listOf("edited", "late"), device.queue.getPendingOperations().map { it.content })
      device.engine.performSync()
      assertEquals(setOf("edited", "sent", "late"), server.memos.texts())
    }

  @Test
  fun `when an older version overwrote the cache then the view has the queued mark before any request and the next mark builds on it`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      server.listFailure = { RuntimeException("offline") }
      val device = SyncDevice(server, FakeMemoCache(listOf(dailyMemo("a"))))
      device.queue.addOperation(operation("op-1", SyncOperationType.UPDATE, "memos/daily", dailyMemo("ab").content))

      assertEquals(listOf("ab"), device.memos.cachedMemos().marks())
      assertIs<SyncResult.Error>(device.engine.performSync())
      assertEquals(listOf("ab"), device.memos.cachedMemos().marks())
      device.mark("c")

      server.listFailure = { null }
      assertIs<SyncResult.Success>(device.engine.performSync())
      assertEquals(listOf("abc"), server.memos.marks())
    }

  @Test
  fun `when the first operation is accepted and the second fails then the view has both and the new memos of the server`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.createMemo("sent")
      device.memos.updateMemo("memos/1", "edited")
      server.memos += memo("memos/web", "from the web")
      server.writeFailure = { write -> RuntimeException("connection lost").takeIf { write.startsWith("UPDATE") } }

      val result = assertIs<SyncResult.Error>(device.engine.performSync())

      val expected = mapOf("memos/new-1" to "sent", "memos/1" to "edited", "memos/web" to "from the web")
      assertEquals(expected, result.memos?.textsByName())
      assertEquals(expected, device.memos.cachedMemos().textsByName())
      assertEquals(listOf("CREATE sent"), server.acceptedWrites)
      assertEquals(listOf("edited"), device.queue.getPendingOperations().map { it.content })
    }

  @Test
  fun `when all operations are accepted and the second fetch fails then the view has them and the unsent change`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.createMemo("sent")
      device.memos.updateMemo("memos/1", "edited")
      server.memos += memo("memos/web", "from the web")
      server.beforeUpdateReturns = { device.memos.updateMemo("memos/web", "unsent change") }
      server.listFailure = { RuntimeException("connection lost").takeIf { server.acceptedWrites.isNotEmpty() } }

      val result = assertIs<SyncResult.Error>(device.engine.performSync())

      val expected = mapOf("memos/new-1" to "sent", "memos/1" to "edited", "memos/web" to "unsent change")
      assertEquals(expected, result.memos?.textsByName())
      assertEquals(expected, device.memos.cachedMemos().textsByName())
      assertEquals(listOf("unsent change"), device.queue.getPendingOperations().map { it.content })
    }

  @Test
  fun `when a conflict is found then the view has the new memos of the server and the local text`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.updateMemo("memos/1", "local text")
      server.memos.clear()
      server.memos += listOf(editedInTheWeb("memos/1", "web text"), memo("memos/web", "from the web"))

      val result = assertIs<SyncResult.Conflict>(device.engine.performSync())

      val expected = mapOf("memos/1" to "local text", "memos/web" to "from the web")
      assertEquals(expected, result.memos.textsByName())
      assertEquals(expected, device.memos.cachedMemos().textsByName())
      assertEquals(listOf("web text" to "local text"), result.conflicts.map { it.serverMemo?.content to it.localMemo?.content })
      assertEquals(emptyList(), server.acceptedWrites)
    }

  @Test
  fun `when Keep local fails while sending then the view has the new memos of the server and the re-created one`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.updateMemo("memos/1", "local text")
      server.memos.clear()
      server.memos += memo("memos/web", "from the web")
      assertIs<SyncResult.Conflict>(device.engine.performSync())
      server.writeFailure = { RuntimeException("connection lost") }

      val result = assertIs<SyncResult.Error>(device.engine.forceLocalSync())

      assertEquals(listOf("from the web", "local text"), result.memos?.map { it.content }?.sorted())
      assertEquals(
        listOf("from the web", "local text"),
        device.memos
          .cachedMemos()
          .map { it.content }
          .sorted(),
      )
    }

  @Test
  fun `when Keep server is chosen for the only memo and the server deleted it then the view is empty`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.updateMemo("memos/1", "local text")
      server.memos.clear()

      val result = assertIs<SyncResult.Success>(device.keepServer())

      assertEquals(emptyList(), result.syncedMemos)
      assertEquals(emptyList(), device.memos.cachedMemos())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when an old memo was edited here and deleted on the server then its card keeps the create time until it is sent`() =
    runTest {
      val longAgo = Instant.parse("2026-02-01T00:00:00Z")
      val server = FakeMemosServer(memo("memos/1", "note").copy(createTime = longAgo))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.updateMemo("memos/1", "local text")
      server.memos.clear()

      val conflict = assertIs<SyncResult.Conflict>(device.engine.performSync())
      assertEquals(listOf(longAgo), conflict.memos.map { it.createTime })

      server.writeFailure = { RuntimeException("connection lost") }
      val error = assertIs<SyncResult.Error>(device.engine.forceLocalSync())
      assertEquals(listOf(longAgo), error.memos?.map { it.createTime })
      assertEquals(listOf(longAgo), device.memos.cachedMemos().map { it.createTime })

      server.writeFailure = { null }
      val success = assertIs<SyncResult.Success>(device.engine.performSync())
      assertEquals(listOf("local text" to SERVER_TIME), success.syncedMemos.map { it.content to it.createTime })
    }

  @Test
  fun `when Keep server drops a DELETE of the daily memo then a mark made during the fetch goes to the memo of the server`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      val conflicting = device.changeDailyMemoOnBothSides(server, SyncOperationType.DELETE, content = null, serverMarks = "ab")
      server.beforeListReturns = { device.mark("c") }

      assertIs<SyncResult.Success>(device.engine.forceServerSync(conflicting))

      assertEquals(listOf("abc"), server.memos.marks())
      assertEquals(listOf("abc"), device.memos.cachedMemos().marks())
      assertEquals(emptyList(), server.acceptedWrites.filter { it.startsWith("CREATE") })
    }

  @Test
  fun `when Keep server drops an UPDATE of the daily memo then a mark made during the fetch does not bring the dropped marks back`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      val conflicting = device.changeDailyMemoOnBothSides(server, SyncOperationType.UPDATE, dailyMemo("ab").content, serverMarks = "ad")
      server.beforeListReturns = { device.mark("c") }

      assertIs<SyncResult.Success>(device.engine.forceServerSync(conflicting))

      assertEquals(listOf("acd"), server.memos.marks())
      assertEquals(listOf("acd"), device.memos.cachedMemos().marks())
    }

  @Test
  fun `when Keep server is chosen and the fetch fails then the view is the server version and the next sync succeeds`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      val conflicting = device.changeDailyMemoOnBothSides(server, SyncOperationType.UPDATE, dailyMemo("ab").content, serverMarks = "ad")
      server.listFailure = { RuntimeException("offline") }

      val result = assertIs<SyncResult.Error>(device.engine.forceServerSync(conflicting))

      assertEquals(server.memos.toList(), result.memos)
      assertEquals(server.memos.toList(), device.memos.cachedMemos())
      assertEquals(emptyList(), device.queue.getAllOperations())
      assertEquals(emptyList(), server.acceptedWrites)

      server.listFailure = { null }
      assertEquals(listOf("ad"), assertIs<SyncResult.Success>(device.engine.performSync()).syncedMemos.marks())
    }

  @Test
  fun `when a mark is made during the failing fetch of Keep server then it is on the server version and the next sync sends it`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      val conflicting = device.changeDailyMemoOnBothSides(server, SyncOperationType.UPDATE, dailyMemo("ab").content, serverMarks = "ad")
      server.beforeListReturns = {
        device.mark("c")
        throw RuntimeException("connection lost")
      }

      val result = assertIs<SyncResult.Error>(device.engine.forceServerSync(conflicting))

      assertEquals(listOf("acd"), result.memos?.marks())
      assertEquals(listOf("acd"), device.memos.cachedMemos().marks())
      assertEquals(emptyList(), server.acceptedWrites)

      assertIs<SyncResult.Success>(device.engine.performSync())
      assertEquals(listOf("acd"), server.memos.marks())
    }

  @Test
  fun `when a memo missing on the server was deleted and then edited then Keep local sends the text`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.deleteMemo("memos/1")
      device.memos.updateMemo("memos/1", "edited")
      server.memos.clear()
      assertIs<SyncResult.Conflict>(device.engine.performSync())

      val result = assertIs<SyncResult.Success>(device.engine.forceLocalSync())

      assertEquals(listOf("CREATE edited"), server.acceptedWrites)
      assertEquals(listOf("edited"), result.syncedMemos.map { it.content })
    }

  @Test
  fun `when a memo missing on the server was edited and then deleted then Keep local sends nothing`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.updateMemo("memos/1", "edited")
      device.memos.deleteMemo("memos/1")
      server.memos.clear()
      assertIs<SyncResult.Conflict>(device.engine.performSync())

      val result = assertIs<SyncResult.Success>(device.engine.forceLocalSync())

      assertEquals(emptyList(), server.acceptedWrites)
      assertEquals(emptyList(), result.syncedMemos)
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a DELETE and then an edit were queued before the sync then only the edit is sent`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.deleteMemo("memos/1")
      device.memos.updateMemo("memos/1", "edited")

      val result = assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(listOf("UPDATE memos/1 edited"), server.acceptedWrites)
      assertEquals(mapOf("memos/1" to "edited"), result.syncedMemos.textsByName())
    }

  @Test
  fun `when a memo with a waiting DELETE is edited while another operation is sent then the DELETE is not sent`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.createMemo("another")
      device.memos.deleteMemo("memos/1")
      server.beforeCreateReturns = { device.memos.updateMemo("memos/1", "edited") }

      val result = assertIs<SyncResult.Success>(device.engine.performSync())
      assertEquals(listOf("CREATE another"), server.acceptedWrites)
      assertEquals(setOf("another", "edited"), result.syncedMemos.texts())

      assertIs<SyncResult.Success>(device.engine.performSync())
      assertEquals(listOf("CREATE another", "UPDATE memos/1 edited"), server.acceptedWrites)
    }

  @Test
  fun `when a memo is edited while its DELETE waits for a retry then the DELETE is not sent again and the next operation is`() =
    assertNotSentAgainAfterAnEdit { deleteMemo(it) }

  @Test
  fun `when a memo is edited while its UPDATE waits for a retry then the UPDATE is not sent again and the next operation is`() =
    assertNotSentAgainAfterAnEdit { updateMemo(it, "first edit") }

  private fun assertNotSentAgainAfterAnEdit(change: suspend MemosRepository.(String) -> Unit) =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.change("memos/1")
      device.memos.createMemo("next")
      var attempts = 0
      server.writeFailure = { write ->
        RuntimeException("connection lost").takeUnless { write.startsWith("CREATE") }?.also { attempts += 1 }
      }
      launch {
        delay(100.milliseconds)
        assertEquals(1, attempts)
        device.memos.updateMemo("memos/1", "last edit")
      }

      val result = device.engine.performSync()

      assertEquals(1, attempts)
      assertIs<SyncResult.Success>(result)
      assertEquals(listOf("CREATE next"), server.acceptedWrites)
      assertEquals(listOf("last edit"), device.queue.getAllOperations().map { it.content })
      assertEquals(setOf("last edit", "next"), result.syncedMemos.texts())
    }

  @Test
  fun `when a new memo is edited while its CREATE waits for another operation then the server gets the edited text`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("first")
      val waiting = device.memos.createMemo("second")
      server.beforeCreateReturns = { device.memos.updateMemo(waiting.name, "second, edited") }

      val result = assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(listOf("CREATE first", "CREATE second, edited"), server.acceptedWrites)
      assertEquals(setOf("first", "second, edited"), result.syncedMemos.texts())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a new memo is deleted while its CREATE waits for another operation then the server gets nothing`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("first")
      val waiting = device.memos.createMemo("second")
      server.beforeCreateReturns = { device.memos.deleteMemo(waiting.name) }

      val result = assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(listOf("CREATE first"), server.acceptedWrites)
      assertEquals(setOf("first"), result.syncedMemos.texts())
    }

  @Test
  fun `when Keep local re-created a missing memo and the second fetch fails then there is one card with the last text`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.updateMemo("memos/1", "first text")
      device.memos.updateMemo("memos/1", "last text")
      server.memos.clear()
      assertIs<SyncResult.Conflict>(device.engine.performSync())
      server.listFailure = { RuntimeException("connection lost").takeIf { server.acceptedWrites.isNotEmpty() } }

      val result = assertIs<SyncResult.Error>(device.engine.forceLocalSync())

      assertEquals(mapOf("memos/new-1" to "last text"), result.memos?.textsByName())
      assertEquals(1, result.memos?.size)
      assertEquals(result.memos, device.memos.cachedMemos())
    }

  @Test
  fun `when Keep local is chosen for an UPDATE of a temporary row then there is one card whether it is sent or not`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server, FakeMemoCache(listOf(memo("local_1", "old row"))))
      device.memos.updateMemo("local_1", "last text")
      assertIs<SyncResult.Conflict>(device.engine.performSync())
      server.writeFailure = { RuntimeException("connection lost") }

      val error = assertIs<SyncResult.Error>(device.engine.forceLocalSync())
      assertEquals(listOf("last text"), error.memos?.map { it.content })
      assertEquals(listOf("last text"), device.memos.cachedMemos().map { it.content })

      server.writeFailure = { null }
      val success = assertIs<SyncResult.Success>(device.engine.forceLocalSync())
      assertEquals(mapOf("memos/new-1" to "last text"), success.syncedMemos.textsByName())
      assertEquals(mapOf("memos/new-1" to "last text"), device.memos.cachedMemos().textsByName())
    }

  @Test
  fun `when Keep server is chosen for an UPDATE after a DELETE of the same memo then neither is sent`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.queue.addOperation(operation("op-delete", SyncOperationType.DELETE, "memos/1", null))
      device.queue.addOperation(operation("op-update", SyncOperationType.UPDATE, "memos/1", "local text"))

      val result = assertIs<SyncResult.Success>(device.engine.forceServerSync(setOf("op-update")))

      assertEquals(emptyList(), server.acceptedWrites)
      assertEquals(mapOf("memos/1" to "note"), result.syncedMemos.textsByName())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when Keep server is chosen for an UPDATE of a new memo whose CREATE waits then the CREATE is sent and the card stays`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.queue.addOperation(operation("op-create", SyncOperationType.CREATE, "local_1", "new note"))
      device.queue.addOperation(operation("op-update", SyncOperationType.UPDATE, "local_1", "edited"))

      val result = assertIs<SyncResult.Success>(device.keepServer())

      assertEquals(listOf("CREATE new note"), server.acceptedWrites)
      assertEquals(mapOf("memos/new-1" to "new note"), result.syncedMemos.textsByName())
    }

  @Test
  fun `when Keep server is chosen for an UPDATE of a temporary name without a CREATE then the card goes`() =
    runTest {
      listOf(emptyList(), listOf(memo("local_1", "row of an older version"))).forEach { cachedMemos ->
        val server = FakeMemosServer()
        val device = SyncDevice(server, FakeMemoCache(cachedMemos))
        device.memos.updateMemo("local_1", "edited")

        val result = assertIs<SyncResult.Success>(device.keepServer())

        assertEquals(emptyList(), result.syncedMemos)
        assertEquals(emptyList(), device.memos.cachedMemos())
        assertEquals(emptyList(), server.acceptedWrites)
      }
    }

  @Test
  fun `when a load began before a change was sent then it cannot put the old text back`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      lateinit var send: Deferred<SyncResult>
      server.beforeListReturns = {
        device.memos.updateMemo("memos/1", "edited")
        send = async { device.engine.performSync() }
        yield()
      }

      val load = assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(setOf("edited"), load.syncedMemos.texts())
      assertEquals(setOf("edited"), assertIs<SyncResult.Success>(send.await()).syncedMemos.texts())
      assertEquals(setOf("edited"), device.memos.cachedMemos().texts())
      assertEquals(listOf("UPDATE memos/1 edited"), server.acceptedWrites)
    }

  @Test
  fun `when an UPDATE is rejected then its text stays in the view until the next server list`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.updateMemo("memos/1", "rejected text")
      server.writeFailure = { MemosHttpException(BAD_REQUEST) }

      val result = assertIs<SyncResult.Error>(device.engine.performSync())
      assertEquals(setOf("rejected text"), result.memos?.texts())
      assertEquals(setOf("rejected text"), device.memos.cachedMemos().texts())

      assertEquals(setOf("note"), assertIs<SyncResult.Success>(device.engine.performSync()).syncedMemos.texts())
    }

  @Test
  fun `when a CREATE is rejected then its card stays until the user deletes it`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      val rejected = device.memos.createMemo("rejected note")
      server.writeFailure = { MemosHttpException(BAD_REQUEST) }

      assertEquals(setOf("note", "rejected note"), assertIs<SyncResult.Error>(device.engine.performSync()).memos?.texts())
      assertEquals(setOf("note", "rejected note"), assertIs<SyncResult.Success>(device.engine.performSync()).syncedMemos.texts())

      device.memos.deleteMemo(rejected.name)
      assertEquals(setOf("note"), device.memos.cachedMemos().texts())
      assertEquals(setOf("note"), assertIs<SyncResult.Success>(device.engine.performSync()).syncedMemos.texts())
    }

  /** The choice "Keep server" for every conflict the sync finds. */
  private suspend fun SyncDevice.keepServer(): SyncResult = engine.forceServerSync(conflictingOperations())

  private suspend fun SyncDevice.conflictingOperations(): Set<String> =
    assertIs<SyncResult.Conflict>(engine.performSync()).conflicts.map { it.operation.id }.toSet()

  /** Changed here two hours ago and in the web an hour ago, so a mark made now is newer than both. */
  private suspend fun SyncDevice.changeDailyMemoOnBothSides(
    server: FakeMemosServer,
    type: SyncOperationType,
    content: String?,
    serverMarks: String,
  ): Set<String> {
    engine.performSync()
    val now = Clock.System.now()
    queue.addOperation(operation("op-1", type, "memos/daily", content).copy(createdAt = now - 2.hours))
    server.memos.clear()
    server.memos += dailyMemo(serverMarks).copy(updateTime = now - 1.hours)
    return conflictingOperations()
  }

  /** Without a memo name the use case finds the memo of the day in the view, as for a mark on a day that showed none. */
  private suspend fun SyncDevice.mark(habit: String) = habits(day, mapOf("#habits/$habit" to true), memoName = null)

  private fun dailyMemo(marks: String) =
    memo("memos/daily", "#habits/daily $day\n\n" + marks.toList().joinToString("\n") { "#habits/$it" } + "\n")

  private fun memo(
    name: String,
    content: String,
  ) = Memo(name, content, createTime = SERVER_TIME, updateTime = SERVER_TIME)

  private fun editedInTheWeb(
    name: String,
    content: String,
  ) = memo(name, content).copy(updateTime = Clock.System.now() + 1.hours)

  private fun operation(
    id: String,
    type: SyncOperationType,
    name: String,
    content: String?,
  ) = SyncOperation(id = id, type = type, memoName = name, content = content)

  /** The marks of every daily memo, "ab" for the habits a and b. */
  private fun List<Memo>.marks(): List<String> =
    filter { it.content.startsWith("#habits/daily") }.map { memo ->
      memo.content
        .lines()
        .drop(1)
        .filter { it.isNotBlank() }
        .map { it.removePrefix("#habits/") }
        .sorted()
        .joinToString("")
    }

  private fun List<Memo>.texts(): Set<String> = map { it.content }.toSet()

  private fun List<Memo>.textsByName(): Map<String, String> = associate { it.name to it.content }
}
