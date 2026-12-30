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
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private const val BAD_REQUEST = 400

// One request and the three retries of SyncOperationApplier.
private const val ATTEMPTS_PER_SYNC = 4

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
  fun `when a note is created offline then after a start one sync sends it once and the next sync adds nothing`() =
    runTest {
      val server = FakeMemosServer()
      val attempts = server.recordAttempts()
      val device = SyncDevice(server)
      device.memos.createMemo("offline note")

      val restarted = device.restarted()
      assertIs<SyncResult.Success>(restarted.engine.performSync())
      assertEquals(listOf("CREATE offline note"), attempts)

      assertIs<SyncResult.Success>(restarted.engine.performSync())
      assertEquals(listOf("CREATE offline note"), attempts)
      assertEquals(listOf("offline note"), server.memos.map { it.content })
    }

  @Test
  fun `when a day has two daily memos then every mark goes to the older one and the other stays as it was`() =
    runTest {
      val older = memo("memos/1", "#habits/daily $day\n\n#habits/a\n")
      val server =
        FakeMemosServer(
          older.copy(updateTime = SERVER_TIME + 2.minutes),
          older.copy(name = "memos/2", createTime = SERVER_TIME + 1.minutes, updateTime = SERVER_TIME + 1.minutes),
        )
      val device = SyncDevice(server)
      device.engine.performSync()

      device.mark("b")
      device.mark("c")
      val expected =
        mapOf(
          "memos/1" to "#habits/daily $day\n\n#habits/a\n#habits/b\n#habits/c\n",
          "memos/2" to "#habits/daily $day\n\n#habits/a\n",
        )
      assertEquals(expected, device.memos.cachedMemos().textsByName())
      assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(expected, server.memos.textsByName())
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
      val sent = device.memos.createMemo("sent")
      device.memos.updateMemo("memos/1", "edited")
      server.memos += memo("memos/web", "from the web")
      server.writeFailure = { write -> RuntimeException("connection lost").takeIf { write.startsWith("UPDATE") } }

      val result = assertIs<SyncResult.Error>(device.engine.performSync())

      val expected = mapOf(sent.name to "sent", "memos/1" to "edited", "memos/web" to "from the web")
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
      val sent = device.memos.createMemo("sent")
      device.memos.updateMemo("memos/1", "edited")
      server.memos += memo("memos/web", "from the web")
      server.beforeUpdateReturns = { device.memos.updateMemo("memos/web", "unsent change") }
      server.listFailure = { RuntimeException("connection lost").takeIf { server.acceptedWrites.isNotEmpty() } }

      val result = assertIs<SyncResult.Error>(device.engine.performSync())

      val expected = mapOf(sent.name to "sent", "memos/1" to "edited", "memos/web" to "unsent change")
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
  fun `when an old memo was edited here and deleted on the server then Keep local keeps its create time`() =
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
      assertEquals(listOf("local text" to longAgo), success.syncedMemos.map { it.content to it.createTime })
      assertEquals(listOf(longAgo), device.memos.cachedMemos().map { it.createTime })
      assertEquals(listOf(longAgo), server.memos.map { it.createTime })
      assertEquals(listOf(longAgo), SyncDevice(server).syncedMemos().map { it.createTime })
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
  fun `when a memo missing on the server was edited and then deleted then Keep local for another memo only deletes it`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"), memo("memos/2", "conflicting"))
      val device = SyncDevice(server)
      device.engine.performSync()
      device.memos.updateMemo("memos/1", "edited")
      device.memos.deleteMemo("memos/1")
      device.memos.updateMemo("memos/2", "kept text")
      server.memos.clear()
      assertEquals(listOf("memos/2"), device.conflicts().map { it.operation.memoName })

      val result = assertIs<SyncResult.Success>(device.engine.forceLocalSync())

      assertEquals(listOf("DELETE memos/1", "CREATE kept text"), server.acceptedWrites)
      assertEquals(listOf("kept text"), result.syncedMemos.map { it.content })
      assertEquals(listOf("kept text"), device.cache.readMemos().map { it.content })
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
  fun `when a new memo is edited while its CREATE waits for another operation then the next sync sends the edit`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("first")
      val waiting = device.memos.createMemo("second")
      server.beforeCreateReturns = { device.memos.updateMemo(waiting.name, "second, edited") }

      val result = assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(listOf("CREATE first", "CREATE second"), server.acceptedWrites)
      assertEquals(setOf("first", "second, edited"), result.syncedMemos.texts())
      assertEquals(setOf("first", "second, edited"), device.memos.cachedMemos().texts())
      assertEquals(listOf("second, edited"), device.queue.getPendingOperations().map { it.content })

      assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(listOf("CREATE first", "CREATE second", "UPDATE ${waiting.name} second, edited"), server.acceptedWrites)
      assertEquals(setOf("first", "second, edited"), server.memos.texts())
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

      assertEquals(listOf("last text"), result.memos?.map { it.content })
      assertEquals(result.memos, device.memos.cachedMemos())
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
  fun `when Keep server is chosen for an UPDATE of a memo the server lacks then the card goes whether it is cached or not`() =
    runTest {
      listOf(emptyList(), listOf(memo("memos/1", "note"))).forEach { cachedMemos ->
        val server = FakeMemosServer()
        val device = SyncDevice(server, FakeMemoCache(cachedMemos))
        device.memos.updateMemo("memos/1", "edited")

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
      val rejected = device.createRejectedNote(server)
      repeat(2) {
        assertEquals(setOf("note", "rejected note"), device.syncedMemos().texts())
        assertEquals(setOf("note", "rejected note"), device.memos.cachedMemos().texts())
      }

      device.memos.deleteMemo(rejected.name)

      assertEquals(setOf("note"), device.memos.cachedMemos().texts())
      assertEquals(setOf("note"), device.syncedMemos().texts())
      assertEquals(emptyList(), device.queue.getAllOperations())
      assertEquals(setOf("note"), device.syncedMemos().texts())
    }

  @Test
  fun `when a CREATE is rejected after the note was deleted then the next sync leaves neither a card nor an operation`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      val note = device.memos.createMemo("note")
      var attempts = 0
      server.writeFailure = {
        attempts += 1
        if (attempts == ATTEMPTS_PER_SYNC) device.memos.deleteMemo(note.name)
        MemosHttpException(BAD_REQUEST)
      }

      val rejected = assertIs<SyncResult.Error>(device.engine.performSync())
      assertEquals(emptyList(), rejected.memos)
      assertEquals(
        listOf(SyncOperationType.CREATE to SyncOperationStatus.FAILED, SyncOperationType.DELETE to SyncOperationStatus.PENDING),
        device.queue.getAllOperations().map { it.type to it.status },
      )

      server.writeFailure = { null }
      assertEquals(emptyList(), device.syncedMemos())
      assertEquals(emptyList(), device.queue.getAllOperations())
      assertEquals(emptyList(), device.cache.readMemos())
    }

  @Test
  fun `when a rejected note was edited then Keep server leaves neither a card nor an operation`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      val rejected = device.createRejectedNote(server)
      device.memos.updateMemo(rejected.name, "edited")

      val result = assertIs<SyncResult.Success>(device.keepServer())

      assertEquals(setOf("note"), result.syncedMemos.texts())
      assertEquals(setOf("note"), device.cache.readMemos().texts())
      assertEquals(emptyList(), device.queue.getAllOperations())
      assertEquals(emptyList(), server.acceptedWrites)
    }

  @Test
  fun `when a rejected note was edited then Keep local leaves one card with the edited text`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      val rejected = device.createRejectedNote(server)
      device.memos.updateMemo(rejected.name, "edited")
      assertIs<SyncResult.Conflict>(device.engine.performSync())

      val result = assertIs<SyncResult.Success>(device.engine.forceLocalSync())

      assertEquals(listOf("edited", "note"), result.syncedMemos.map { it.content }.sorted())
      assertEquals(listOf("edited", "note"), device.syncedMemos().map { it.content }.sorted())
      assertEquals(listOf("CREATE edited"), server.acceptedWrites)
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a CREATE arrived but its retry was refused then after Keep server and a failed fetch the view has the server version`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      val note = device.memos.createMemo("note")
      server.beforeCreateReturns = {
        server.writeFailure = { MemosHttpException(BAD_REQUEST) }
        throw RuntimeException("answer lost")
      }
      assertIs<SyncResult.Error>(device.engine.performSync())
      assertEquals(listOf(SyncOperationStatus.FAILED), device.queue.getAllOperations().map { it.status })
      device.memos.updateMemo(note.name, "edited here")
      server.memos[0] = editedInTheWeb(note.name, "edited in the web")
      val conflicting = device.conflictingOperations()
      server.listFailure = { RuntimeException("offline") }

      val result = assertIs<SyncResult.Error>(device.engine.forceServerSync(conflicting))

      assertEquals(server.memos.toList(), result.memos)
      assertEquals(server.memos.toList(), device.cache.readMemos())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  // ========== The name and the dates of a new memo ==========

  @Test
  fun `when a mark is made while the CREATE of the day is sent then after the next sync the server has both marks`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.mark("a")
      server.beforeCreateReturns = { device.mark("b") }

      assertEquals(listOf("ab"), device.syncedMemos().marks())
      assertEquals(listOf("ab"), device.syncedMemos().marks())

      assertEquals(listOf("ab"), server.memos.marks())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a note is deleted while its CREATE is sent then it is gone from the result and after the next sync from the server`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      val note = device.memos.createMemo("note")
      server.beforeCreateReturns = { device.memos.deleteMemo(note.name) }

      assertEquals(emptyList(), device.syncedMemos())
      assertEquals(emptyList(), device.syncedMemos())

      assertEquals(emptyList(), server.memos.toList())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a note was synced while its editor was open then the text is saved to the same memo`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      val opened = device.memos.createMemo("note")
      device.syncedMemos()

      device.memos.updateMemo(opened.name, "saved in the editor")

      assertEquals(listOf("saved in the editor"), device.memos.cachedMemos().map { it.content })
      assertEquals(listOf("saved in the editor"), device.syncedMemos().map { it.content })
      assertEquals(listOf("saved in the editor"), server.memos.map { it.content })
    }

  @Test
  fun `when a note was synced while its editor was open then a delete in the editor deletes it on the server`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      val opened = device.memos.createMemo("note")
      device.syncedMemos()

      device.memos.deleteMemo(opened.name)

      assertEquals(emptyList(), device.memos.cachedMemos())
      assertEquals(emptyList(), device.syncedMemos())
      assertEquals(emptyList(), server.memos.toList())
    }

  @Test
  fun `when the answer to a CREATE is lost then a retry in the same sync leaves one memo`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("note")
      server.beforeCreateReturns = { throw RuntimeException("answer lost") }

      assertEquals(listOf("note"), device.syncedMemos().map { it.content })

      assertEquals(listOf("CREATE note"), server.acceptedWrites)
      assertEquals(listOf("note"), server.memos.map { it.content })
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a note is edited after the answer to its CREATE was lost then a retry leaves one memo and the next sync sends the edit`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      val note = device.memos.createMemo("note")
      server.beforeCreateReturns = {
        device.memos.updateMemo(note.name, "edited")
        throw RuntimeException("answer lost")
      }

      assertEquals(listOf("edited"), device.syncedMemos().map { it.content })
      assertEquals(listOf("CREATE note"), server.acceptedWrites)

      assertEquals(listOf("edited"), device.syncedMemos().map { it.content })
      assertEquals(listOf("edited"), server.memos.map { it.content })
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when the answer to a CREATE is lost and the sync ends there then after a new start the server has one memo`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("note")
      device.loseAnswerAndEndSync(server)

      val restarted = device.restarted()

      assertEquals(listOf("note"), restarted.syncedMemos().map { it.content })
      assertEquals(listOf("note"), server.memos.map { it.content })
      assertEquals(emptyList(), restarted.queue.getAllOperations())
    }

  @Test
  fun `when a note is edited after a sync ended with a lost answer then after a new start the server has one memo with the edit`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      val note = device.memos.createMemo("note")
      device.loseAnswerAndEndSync(server)
      device.memos.updateMemo(note.name, "edited")

      val restarted = device.restarted()

      assertEquals(listOf("edited"), restarted.syncedMemos().map { it.content })
      assertEquals(listOf("edited"), server.memos.map { it.content })
      assertEquals(emptyList(), restarted.queue.getAllOperations())
    }

  @Test
  fun `when the answer to a CREATE is lost and the second fetch of the sync fails then the view has the text of this device`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("note")
      server.beforeCreateReturns = { throw RuntimeException("answer lost") }
      server.failSecondFetch()

      val result = assertIs<SyncResult.Error>(device.engine.performSync())

      assertEquals("connection lost", result.exception?.message)
      assertEquals(listOf(SyncOperationStatus.SYNCED), device.queue.getAllOperations().map { it.status })
      assertEquals(listOf("note"), device.cache.readMemos().map { it.content })
      assertEquals(listOf("note"), result.memos?.map { it.content })
      assertEquals(listOf("CREATE note"), server.acceptedWrites)
    }

  @Test
  fun `when another device changed a memo whose CREATE got no answer then the view has its text although the second fetch fails`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("note")
      device.loseAnswerAndEndSync(server)
      val other = SyncDevice(server)
      other.memos.updateMemo(other.syncedMemos().single().name, "from the other device")
      other.syncedMemos()
      server.failSecondFetch()

      val result = assertIs<SyncResult.Error>(device.engine.performSync())

      assertEquals(listOf("from the other device"), result.memos?.map { it.content })
      assertEquals(listOf("from the other device"), device.memos.cachedMemos().map { it.content })
      assertEquals(listOf("from the other device"), server.memos.map { it.content })
    }

  @Test
  fun `when the connection breaks between the CREATE and the edit of a note then the next sync sends the edit`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      val written = Instant.parse("2026-11-02T10:00:00Z")
      device.queue.addOperation(operation("op-create", SyncOperationType.CREATE, "memos/note", "note").copy(createdAt = written))
      device.queue.addOperation(
        operation("op-update", SyncOperationType.UPDATE, "memos/note", "edited").copy(createdAt = written + 1.minutes),
      )
      server.writeFailure = { write -> RuntimeException("connection lost").takeIf { write.startsWith("UPDATE") } }

      assertIs<SyncResult.Error>(device.engine.performSync())
      assertEquals(listOf("note"), server.memos.map { it.content })
      assertEquals(listOf("edited"), device.queue.getPendingOperations().map { it.content })

      server.writeFailure = { null }
      assertEquals(listOf("edited"), device.syncedMemos().map { it.content })
      assertEquals(listOf("edited"), server.memos.map { it.content })
    }

  @Test
  fun `when a note is created and deleted offline then only a DELETE is sent`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      val note = device.memos.createMemo("note")
      device.memos.deleteMemo(note.name)
      assertEquals(emptyList(), device.memos.cachedMemos())

      assertEquals(emptyList(), device.syncedMemos())

      assertEquals(listOf("DELETE ${note.name}"), server.acceptedWrites)
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a new note is edited and deleted while an earlier operation is sent then the next sync has no conflict`() =
    assertEditedAndDeletedNoteIsGone { this }

  @Test
  fun `when a new note is edited and deleted while an earlier operation is sent then a sync after a restart has no conflict`() =
    assertEditedAndDeletedNoteIsGone { restarted() }

  private fun assertEditedAndDeletedNoteIsGone(next: SyncDevice.() -> SyncDevice) =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("earlier")
      val note = device.memos.createMemo("note")
      server.beforeCreateReturns = {
        device.memos.updateMemo(note.name, "edited")
        device.memos.deleteMemo(note.name)
      }
      assertEquals(listOf("earlier"), device.syncedMemos().map { it.content })

      val nextDevice = device.next()

      assertEquals(listOf("earlier"), nextDevice.syncedMemos().map { it.content })
      assertEquals(listOf("earlier"), server.memos.map { it.content })
      assertEquals(emptyList(), nextDevice.queue.getAllOperations())
    }

  @Test
  fun `when marks are set, all removed and set again before the first sync then the server has one memo of the day`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.mark("a")
      device.unmark("a")
      device.mark("b")

      assertEquals(listOf("b"), device.syncedMemos().marks())

      assertEquals(listOf("b"), server.memos.marks())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a memo is synced on another day than it was created then it has the date of its creation everywhere`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      val create = operation("op-1", SyncOperationType.CREATE, "memos/note", "note")
      device.queue.addOperation(create.copy(createdAt = Instant.parse("2026-11-02T23:59:58.987Z")))

      val synced = device.syncedMemos()

      val expected = listOf(Instant.parse("2026-11-02T23:59:58Z"))
      assertEquals(expected, server.memos.map { it.createTime })
      assertEquals(expected, synced.map { it.createTime })
      assertEquals(expected, device.memos.cachedMemos().map { it.createTime })
      assertEquals(expected, SyncDevice(server).syncedMemos().map { it.createTime })
    }

  @Test
  fun `when Keep local is chosen while a new memo with an edit waits then only the missing memo gets a new name`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "local text")
      val new = device.memos.createMemo("new")
      device.memos.updateMemo(new.name, "new, edited")
      server.memos.clear()
      assertEquals(listOf("memos/1"), device.conflicts().map { it.operation.memoName })

      val result = assertIs<SyncResult.Success>(device.engine.forceLocalSync())

      assertEquals("new, edited", result.syncedMemos.textsByName()[new.name])
      val recreated = result.syncedMemos.single { it.name != new.name }
      assertEquals("local text", recreated.content)
      assertNotEquals("memos/1", recreated.name)
      assertEquals(result.syncedMemos.toSet(), server.memos.toSet())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when the missing memo is only archived on the server then Keep local sends its text as a new memo`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "local text")
      server.archived += server.memos
      server.memos.clear()
      assertIs<SyncResult.Conflict>(device.engine.performSync())

      val result = assertIs<SyncResult.Success>(device.engine.forceLocalSync())

      assertEquals(listOf("local text"), result.syncedMemos.map { it.content })
      assertEquals(listOf("local text"), server.memos.map { it.content })
      assertEquals(listOf("note"), server.archived.map { it.content })
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when Keep server is chosen for an edit of a memo whose CREATE got no answer then the CREATE is dropped too`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      val note = device.memos.createMemo("text A")
      device.loseAnswerAndEndSync(server)
      device.memos.updateMemo(note.name, "text B")
      val stored = server.memos.single()
      server.memos[0] = editedInTheWeb(stored.name, "text C")
      val requests = mutableListOf<String>()
      server.writeFailure = { write ->
        requests += write
        RuntimeException("offline")
      }

      val result = assertIs<SyncResult.Success>(device.keepServer())

      assertEquals(listOf("text C"), result.syncedMemos.map { it.content })
      assertEquals(listOf("text C"), device.memos.cachedMemos().map { it.content })
      assertEquals(emptyList(), requests)
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a memo was changed in the web between two edits here then the sync asks before the text of the web is lost`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      val ten = Instant.parse("2026-12-10T10:00:00Z")
      device.queue.addOperation(operation("op-1", SyncOperationType.UPDATE, "memos/1", "here, 10:00").copy(createdAt = ten))
      device.queue.addOperation(operation("op-2", SyncOperationType.UPDATE, "memos/1", "here, 11:00").copy(createdAt = ten + 1.hours))
      server.memos[0] = memo("memos/1", "web, 10:30").copy(updateTime = ten + 30.minutes)

      val conflict = device.conflicts().single()

      assertEquals("here, 11:00" to "web, 10:30", conflict.localMemo?.content to conflict.serverMemo?.content)
      assertEquals(emptyList(), server.acceptedWrites)

      assertEquals(listOf("web, 10:30"), assertIs<SyncResult.Success>(device.keepServer()).syncedMemos.map { it.content })
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a clearing is refused while a CREATE waits for its answer then the CREATE is acknowledged and not sent again`() =
    runTest {
      val server = FakeMemosServer()
      val attempts = server.recordAttempts()
      val device = SyncDevice(server)
      device.memos.createMemo("note")
      server.beforeCreateReturns = { assertFalse(device.offlineFirst.clearOnlineDataIfSent(afterwards = {})) }

      assertEquals(setOf("note"), assertIs<SyncResult.Success>(device.engine.performSync()).syncedMemos.texts())
      assertEquals(listOf("CREATE note"), attempts)
      assertEquals(emptyList(), device.queue.getAllOperations())
      assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(listOf("CREATE note"), attempts)
      assertEquals(setOf("note"), device.memos.cachedMemos().texts())
    }

  /** Every write the server is asked for, also one it refuses or has stored already. */
  private fun FakeMemosServer.recordAttempts(): List<String> {
    val attempts = mutableListOf<String>()
    writeFailure = { write ->
      attempts += write
      null
    }
    return attempts
  }

  /** The server stores the memo, the answer does not arrive, and the retries do not reach the server. */
  private suspend fun SyncDevice.loseAnswerAndEndSync(server: FakeMemosServer) {
    server.beforeCreateReturns = {
      server.writeFailure = { RuntimeException("offline") }
      throw RuntimeException("answer lost")
    }
    assertIs<SyncResult.Error>(engine.performSync())
    val create = queue.getAllOperations().single()
    assertEquals(SyncOperationType.CREATE to SyncOperationStatus.PENDING, create.type to create.status)
    assertEquals(1, server.memos.size)
    server.writeFailure = { null }
  }

  private fun FakeMemosServer.failSecondFetch() {
    beforeListReturns = { listFailure = { RuntimeException("connection lost") } }
  }

  /** The server has refused the note, and its card is shown. */
  private suspend fun SyncDevice.createRejectedNote(server: FakeMemosServer): Memo {
    val note = memos.createMemo("rejected note")
    server.writeFailure = { MemosHttpException(BAD_REQUEST) }
    val result = assertIs<SyncResult.Error>(engine.performSync())
    assertEquals(setOf("note", "rejected note"), result.memos?.texts())
    assertEquals(listOf(SyncOperationStatus.FAILED), queue.getAllOperations().map { it.status })
    server.writeFailure = { null }
    return note
  }

  private suspend fun SyncDevice.syncedMemos(): List<Memo> = assertIs<SyncResult.Success>(engine.performSync()).syncedMemos

  /** The choice "Keep server" for every conflict the sync finds. */
  private suspend fun SyncDevice.keepServer(): SyncResult = engine.forceServerSync(conflictingOperations())

  private suspend fun SyncDevice.conflictingOperations(): Set<String> = conflicts().map { it.operation.id }.toSet()

  private suspend fun SyncDevice.conflicts(): List<SyncConflict> = assertIs<SyncResult.Conflict>(engine.performSync()).conflicts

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

  private suspend fun SyncDevice.mark(habit: String) = habits(day, mapOf("#habits/$habit" to true), isDeleteConfirmed = false)

  private suspend fun SyncDevice.unmark(habit: String) = habits(day, mapOf("#habits/$habit" to false), isDeleteConfirmed = true)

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
