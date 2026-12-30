package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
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
  @Test
  fun `when a mark is queued offline then after a start the next mark builds on it and the server gets all marks`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      device.syncedMemos()
      server.listFailure = { RuntimeException("offline") }
      device.mark("b")
      assertIs<SyncResult.Error>(device.engine.performSync())

      server.listFailure = { null }
      val restarted = device.restarted()
      restarted.syncedMemos()
      restarted.mark("c")
      restarted.syncedMemos()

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
      restarted.syncedMemos()
      restarted.mark("b")
      restarted.syncedMemos()

      assertEquals(listOf("ab"), server.memos.marks())
    }

  @Test
  fun `when a note is created offline then after a start one sync sends it once and the next sync adds nothing`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("offline note")

      val restarted = device.restarted()
      restarted.syncedMemos()
      assertEquals(listOf("CREATE offline note"), server.triedWrites)

      restarted.syncedMemos()
      assertEquals(listOf("CREATE offline note"), server.triedWrites)
      assertEquals(listOf("offline note"), server.memos.map { it.content })
    }

  @Test
  fun `when a mark is made while an update is sent then it is in the result and in the view and the next sync sends it`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.mark("b")
      server.beforeUpdateReturns = { device.mark("c") }

      val result = device.syncedMemos()

      assertEquals(listOf("abc"), result.marks())
      assertEquals(listOf("abc"), device.memos.cachedMemos().marks())
      assertEquals(listOf("ab"), server.memos.marks())
      assertEquals(1, device.queue.getPendingOperations().size)

      device.syncedMemos()
      assertEquals(listOf("abc"), server.memos.marks())
    }

  @Test
  fun `when a note is created during a sync then it is in the result of that sync`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("first")
      server.beforeCreateReturns = { device.memos.createMemo("second") }

      val result = device.syncedMemos()

      assertEquals(setOf("first", "second"), result.texts())
    }

  @Test
  fun `when a DELETE is queued then a refresh does not bring the memo back`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.deleteMemo("memos/1")
      server.writeFailure = { RuntimeException("offline") }
      assertIs<SyncResult.Error>(device.engine.performSync())
      assertEquals(emptyList(), device.memos.cachedMemos())

      server.writeFailure = { null }
      val result = device.syncedMemos()

      assertEquals(emptyList(), result)
      assertEquals(emptyList(), server.memos.toList())
    }

  @Test
  fun `when a note is changed during the first fetch then the change is in the result`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      server.beforeListReturns = { device.memos.updateMemo("memos/1", "edited") }

      val result = device.syncedMemos()

      assertEquals(setOf("edited"), result.texts())
      assertEquals(setOf("edited"), server.memos.texts())
    }

  @Test
  fun `when notes are changed while another one is sent then the changes are in the result and stay queued`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.createMemo("sent")
      server.beforeCreateReturns = {
        device.memos.updateMemo("memos/1", "edited")
        device.memos.createMemo("late")
      }

      val result = device.syncedMemos()

      assertEquals(setOf("edited", "sent", "late"), result.texts())
      assertEquals(listOf("edited", "late"), device.queue.getPendingOperations().map { it.content })
      device.syncedMemos()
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
      device.syncedMemos()
      assertEquals(listOf("abc"), server.memos.marks())
    }

  @Test
  fun `when the first operation is accepted and the second fails then the view has both and the new memos of the server`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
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
  fun `when all operations are accepted then the view has them and the unsent change without a second list`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      val sent = device.memos.createMemo("sent")
      device.memos.updateMemo("memos/1", "edited")
      server.memos += memo("memos/web", "from the web")
      server.beforeUpdateReturns = { device.memos.updateMemo("memos/web", "unsent change") }
      val fetchesBefore = server.fetches

      val result = device.syncedMemos()

      val expected = mapOf(sent.name to "sent", "memos/1" to "edited", "memos/web" to "unsent change")
      assertEquals(1, server.fetches - fetchesBefore)
      assertEquals(expected, result.textsByName())
      assertEquals(expected, device.memos.cachedMemos().textsByName())
      assertEquals(listOf("unsent change"), device.queue.getPendingOperations().map { it.content })
    }

  @Test
  fun `when a conflict is found then the view has the new memos of the server and the local text`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "local text")
      server.memos.clear()
      server.memos += listOf(editedInTheWeb("memos/1", "web text"), memo("memos/web", "from the web"))

      val result = assertIs<SyncResult.Success>(device.engine.performSync())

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
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "local text")
      server.memos.clear()
      server.memos += memo("memos/web", "from the web")
      val questions = device.questions()
      server.writeFailure = { RuntimeException("connection lost") }

      val result = assertIs<SyncResult.Error>(device.keepLocal(questions))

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
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "local text")
      server.memos.clear()

      val result = device.keepServer(device.questions()).settledMemos()

      assertEquals(emptyList(), result)
      assertEquals(emptyList(), device.memos.cachedMemos())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when an old memo was edited here and deleted on the server then Keep local keeps its create time`() =
    runTest {
      val longAgo = Instant.parse("2026-02-01T00:00:00Z")
      val server = FakeMemosServer(memo("memos/1", "note").copy(createTime = longAgo))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "local text")
      server.memos.clear()

      val asked = assertIs<SyncResult.Success>(device.engine.performSync())
      assertEquals(listOf(longAgo), asked.memos.map { it.createTime })

      server.writeFailure = { RuntimeException("connection lost") }
      val error = assertIs<SyncResult.Error>(device.keepLocal(asked.conflicts))
      assertEquals(listOf(longAgo), error.memos?.map { it.createTime })
      assertEquals(listOf(longAgo), device.memos.cachedMemos().map { it.createTime })

      server.writeFailure = { null }
      val success = device.syncedMemos()
      assertEquals(listOf("local text" to longAgo), success.map { it.content to it.createTime })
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

      device.keepServer(conflicting).settledMemos()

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

      device.keepServer(conflicting).settledMemos()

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

      val result = assertIs<SyncResult.Error>(device.keepServer(conflicting))

      assertEquals(server.memos.toList(), result.memos)
      assertEquals(server.memos.toList(), device.memos.cachedMemos())
      assertEquals(emptyList(), device.queue.getAllOperations())
      assertEquals(emptyList(), server.acceptedWrites)

      server.listFailure = { null }
      assertEquals(listOf("ad"), device.syncedMemos().marks())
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

      val result = assertIs<SyncResult.Error>(device.keepServer(conflicting))

      assertEquals(listOf("acd"), result.memos?.marks())
      assertEquals(listOf("acd"), device.memos.cachedMemos().marks())
      assertEquals(emptyList(), server.acceptedWrites)

      device.syncedMemos()
      assertEquals(listOf("acd"), server.memos.marks())
    }

  @Test
  fun `when a memo missing on the server was deleted and then edited then Keep local sends the text`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.deleteMemo("memos/1")
      device.memos.updateMemo(memo("memos/1", "note"), "edited")
      server.memos.clear()

      val result = device.keepLocal(device.questions()).settledMemos()

      assertEquals(listOf("CREATE edited"), server.acceptedWrites)
      assertEquals(listOf("edited"), result.map { it.content })
    }

  @Test
  fun `when a memo missing on the server was edited and then deleted then only another memo asks and Keep local sends that one`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"), memo("memos/2", "conflicting"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "edited")
      device.memos.deleteMemo("memos/1")
      device.memos.updateMemo("memos/2", "kept text")
      server.memos.clear()
      val questions = device.questions()
      assertEquals(listOf("memos/2"), questions.map { it.operation.memoName })

      val result = device.keepLocal(questions).settledMemos()

      assertEquals(listOf("CREATE kept text"), server.acceptedWrites)
      assertEquals(listOf("kept text"), result.map { it.content })
      assertEquals(listOf("kept text"), device.cache.readMemos().map { it.content })
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a DELETE and then an edit were queued before the sync then only the edit is sent`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.deleteMemo("memos/1")
      device.memos.updateMemo(memo("memos/1", "note"), "edited")

      val result = device.syncedMemos()

      assertEquals(listOf("UPDATE memos/1 edited"), server.acceptedWrites)
      assertEquals(mapOf("memos/1" to "edited"), result.textsByName())
    }

  @Test
  fun `when a memo with a waiting DELETE is edited while another operation is sent then the DELETE is not sent`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.createMemo("another")
      device.memos.deleteMemo("memos/1")
      server.beforeCreateReturns = { device.memos.updateMemo(memo("memos/1", "note"), "edited") }

      val result = device.syncedMemos()
      assertEquals(listOf("CREATE another"), server.acceptedWrites)
      assertEquals(setOf("another", "edited"), result.texts())

      device.syncedMemos()
      assertEquals(listOf("CREATE another", "UPDATE memos/1 edited"), server.acceptedWrites)
    }

  @Test
  fun `when a memo is edited while its DELETE waits for a retry then the DELETE is not sent again and the next operation is`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.deleteMemo("memos/1")
      device.memos.createMemo("next")
      var attempts = 0
      server.writeFailure = { write ->
        RuntimeException("connection lost").takeUnless { write.startsWith("CREATE") }?.also { attempts += 1 }
      }
      launch {
        delay(100.milliseconds)
        assertEquals(1, attempts)
        device.memos.updateMemo(memo("memos/1", "note"), "last edit")
      }

      assertEquals(setOf("last edit", "next"), device.syncedMemos().texts())

      assertEquals(1, attempts)
      assertEquals(listOf("CREATE next"), server.acceptedWrites)
      assertEquals(listOf("last edit"), device.queue.getAllOperations().map { it.content })

      server.writeFailure = { null }
      assertEquals(setOf("last edit", "next"), device.syncedMemos().texts())
      assertEquals(setOf("last edit", "next"), server.memos.texts())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a new memo is edited while its CREATE waits for another operation then the next sync sends the edit`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("first")
      val waiting = device.memos.createMemo("second")
      server.beforeCreateReturns = { device.memos.updateMemo(waiting.name, "second, edited") }

      val result = device.syncedMemos()

      assertEquals(listOf("CREATE first", "CREATE second"), server.acceptedWrites)
      assertEquals(setOf("first", "second, edited"), result.texts())
      assertEquals(setOf("first", "second, edited"), device.memos.cachedMemos().texts())
      assertEquals(listOf("second, edited"), device.queue.getPendingOperations().map { it.content })

      device.syncedMemos()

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

      val result = device.syncedMemos()

      assertEquals(listOf("CREATE first"), server.acceptedWrites)
      assertEquals(setOf("first"), result.texts())
    }

  @Test
  fun `when Keep local re-created a missing memo and the edit behind it fails then there is one card with the last text`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "first text")
      device.memos.updateMemo("memos/1", "last text")
      server.memos.clear()
      val questions = device.questions()
      server.writeFailure = { write -> RuntimeException("connection lost").takeIf { write.startsWith("UPDATE") } }

      val result = assertIs<SyncResult.Error>(device.keepLocal(questions))

      assertEquals(listOf("CREATE first text"), server.acceptedWrites)
      assertEquals(listOf("last text"), result.memos?.map { it.content })
      assertEquals(result.memos, device.memos.cachedMemos())
    }

  @Test
  fun `when Keep server is chosen for an UPDATE after a DELETE of the same memo then neither is sent`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.deleteMemo("memos/1")
      device.memos.updateMemo(memo("memos/1", "note"), "local text")
      server.memos[0] = editedInTheWeb("memos/1", "web text")

      val result = device.keepServer(device.questions()).settledMemos()

      assertEquals(emptyList(), server.acceptedWrites)
      assertEquals(mapOf("memos/1" to "web text"), result.textsByName())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when Keep server is chosen for an UPDATE of a memo the server lacks then the card goes whether it is cached or not`() =
    runTest {
      listOf(emptyList(), listOf(memo("memos/1", "note"))).forEach { cachedMemos ->
        val server = FakeMemosServer()
        val device = SyncDevice(server, FakeMemoCache(cachedMemos))
        device.memos.updateMemo(memo("memos/1", "note"), "edited")

        val result = device.keepServer(device.questions()).settledMemos()

        assertEquals(emptyList(), result)
        assertEquals(emptyList(), device.memos.cachedMemos())
        assertEquals(emptyList(), server.acceptedWrites)
      }
    }

  @Test
  fun `when a load began before a change was sent then it cannot put the old text back`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      lateinit var send: Deferred<SyncResult>
      server.beforeListReturns = {
        device.memos.updateMemo("memos/1", "edited")
        send = async { device.engine.performSync() }
        yield()
      }

      val load = device.syncedMemos()

      assertEquals(setOf("edited"), load.texts())
      assertEquals(setOf("edited"), send.await().settledMemos().texts())
      assertEquals(setOf("edited"), device.memos.cachedMemos().texts())
      assertEquals(listOf("UPDATE memos/1 edited"), server.acceptedWrites)
    }

  @Test
  fun `when an UPDATE is rejected then its text stays in the view until the next server list`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "rejected text")
      server.writeFailure = { MemosHttpException(BAD_REQUEST) }

      val result = assertIs<SyncResult.Error>(device.engine.performSync())
      assertEquals(setOf("rejected text"), result.memos?.texts())
      assertEquals(setOf("rejected text"), device.memos.cachedMemos().texts())

      assertEquals(setOf("note"), device.syncedMemos().texts())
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

      val result = device.keepServer(device.questions()).settledMemos()

      assertEquals(setOf("note"), result.texts())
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

      val result = device.keepLocal(device.questions()).settledMemos()

      assertEquals(listOf("edited", "note"), result.map { it.content }.sorted())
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
      val conflicting = device.questions()
      server.listFailure = { RuntimeException("offline") }

      val result = assertIs<SyncResult.Error>(device.keepServer(conflicting))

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

      device.memos.updateMemo(opened, "saved in the editor")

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

      device.memos.deleteMemo(opened)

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
      assertEquals(listOf("note"), device.cache.readMemos().map { it.content })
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
  fun `when another device changed a memo whose CREATE got no answer then the view has its text`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("note")
      device.loseAnswerAndEndSync(server)
      val other = SyncDevice(server)
      other.memos.updateMemo(other.syncedMemos().single().name, "from the other device")
      other.syncedMemos()

      assertEquals(listOf("from the other device"), device.syncedMemos().map { it.content })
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
      val questions = device.questions()
      assertEquals(listOf("memos/1"), questions.map { it.operation.memoName })

      val result = device.keepLocal(questions).settledMemos()

      assertEquals("new, edited", result.textsByName()[new.name])
      val recreated = result.single { it.name != new.name }
      assertEquals("local text", recreated.content)
      assertNotEquals("memos/1", recreated.name)
      assertEquals(result.toSet(), server.memos.toSet())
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

      val result = device.keepLocal(device.questions()).settledMemos()

      assertEquals(listOf("local text"), result.map { it.content })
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

      val result = device.keepServer(device.questions()).settledMemos()

      assertEquals(listOf("text C"), result.map { it.content })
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

      val questions = device.questions()

      assertEquals(listOf("here, 10:00" to "web, 10:30"), questions.map { it.localMemo?.content to it.serverMemo?.content })
      assertEquals(emptyList(), server.acceptedWrites)

      assertEquals(listOf("web, 10:30"), device.keepServer(questions).settledMemos().map { it.content })
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a clearing is refused while a CREATE waits for its answer then the CREATE is acknowledged and not sent again`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("note")
      server.beforeCreateReturns = { assertFalse(device.offlineFirst.clearOnlineDataIfSent(afterwards = {})) }

      assertEquals(setOf("note"), device.syncedMemos().texts())
      assertEquals(listOf("CREATE note"), server.triedWrites)
      assertEquals(emptyList(), device.queue.getAllOperations())
      device.syncedMemos()

      assertEquals(listOf("CREATE note"), server.triedWrites)
      assertEquals(setOf("note"), device.memos.cachedMemos().texts())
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

  /** Changed here two hours ago by an older version of the app and in the web an hour ago. */
  private suspend fun SyncDevice.changeDailyMemoOnBothSides(
    server: FakeMemosServer,
    type: SyncOperationType,
    content: String?,
    serverMarks: String,
  ): List<SyncConflict> {
    engine.performSync()
    val now = Clock.System.now()
    queue.addOperation(operation("op-1", type, "memos/daily", content).copy(createdAt = now - 2.hours))
    server.memos.clear()
    server.memos += dailyMemo(serverMarks).copy(updateTime = now - 1.hours)
    return questions()
  }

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
}
