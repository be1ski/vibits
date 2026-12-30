package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.domain.model.ExceededLimit
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.model.dayMarks
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

private const val TOO_MANY_REQUESTS = 429
private const val UNAVAILABLE = 503
private const val WRITES_WITH_RETRIES = 4
private const val MEMO_LIMIT = 8192
private const val DAILY = "memos/daily"
private val LONG_AGO = Instant.parse("2026-02-01T00:00:00Z")

/** Changes that the server does not take, before the user answers. */
class RefusalScenarioTest {
  // ========== A refused change stays ==========

  @Test
  fun `when an UPDATE is refused then its text stays in the view and it is sent only once`() =
    assertStaysRefused { memos.updateMemo("memos/1", "refused text") }

  @Test
  fun `when a CREATE is refused then its card stays in the view and it is sent only once`() =
    assertStaysRefused { memos.createMemo("refused note") }

  @Test
  fun `when a DELETE is refused then the memo stays out of the view and it is sent only once`() =
    assertStaysRefused { memos.deleteMemo("memos/1") }

  @Test
  fun `when MARKS are refused then they stay in the view and are sent only once`() = assertStaysRefused { mark("b") }

  @Test
  fun `when MARKS that empty the day are refused then its card stays away and they are sent only once`() =
    assertStaysRefused { unmark("a") }

  private fun assertStaysRefused(change: suspend SyncDevice.() -> Unit) =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"), dailyMemo("a"))
      val onServer = server.memos.toList()
      val device = SyncDevice(server)
      device.syncedMemos()
      device.change()
      val shown = device.memos.cachedMemos().toSet()
      server.refuse()

      repeat(3) { assertEquals(shown, device.syncedMemos().toSet()) }

      val restarted = device.restarted()
      assertEquals(shown, restarted.memos.cachedMemos().toSet())
      assertEquals(shown, restarted.syncedMemos().toSet())
      assertEquals(onServer, server.memos.toList())
      assertEquals(1, server.triedWrites.size)
      assertEquals(listOf(SyncOperationStatus.FAILED), device.statuses())
      assertEquals(5, server.fetches, "One list for each sync")
    }

  @Test
  fun `when the other device deletes the memo of a refused UPDATE then its text and its date stay in the view`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note").copy(createTime = LONG_AGO))
      val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
      server.memos.clear()

      repeat(2) { assertEquals(listOf("refused text" to LONG_AGO), device.syncedMemos().textsAndDates()) }

      assertEquals(listOf("refused text" to LONG_AGO), device.restarted().syncedMemos().textsAndDates())
      assertEquals(emptyList(), server.triedWrites)
    }

  // ========== A text that is too long ==========

  @Test
  fun `when a note is too long then the changes behind it arrive and the note shortened in the editor arrives with the next sync`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "one"), memo("memos/2", "two"))
      val tooLong = MemosHttpException(TOO_MANY_REQUESTS, ExceededLimit.MEMO_LENGTH)
      server.refuse(failure = { tooLong }) { it.encodeToByteArray().size > MEMO_LIMIT }
      val device = SyncDevice(server)
      device.syncedMemos()
      val longText = "я".repeat(MEMO_LIMIT)
      val note = device.memos.createMemo(longText)
      device.memos.updateMemo("memos/1", "one, edited")
      device.memos.deleteMemo("memos/2")

      assertEquals(setOf(longText, "one, edited"), device.syncedMemos().texts())

      assertEquals(setOf("one, edited"), server.memos.texts())
      assertEquals(listOf(SyncOperationStatus.TOO_LONG), device.statuses())
      val restarted = device.restarted()
      assertEquals(setOf(longText, "one, edited"), restarted.syncedMemos().texts())
      assertEquals(listOf(SyncOperationStatus.TOO_LONG), restarted.statuses())

      restarted.memos.updateMemo(note.name, "short text")

      assertEquals(setOf("short text", "one, edited"), restarted.syncedMemos().texts())
      assertEquals(setOf("short text", "one, edited"), server.memos.texts())
      assertEquals(emptyList(), restarted.queue.getAllOperations())
    }

  // ========== What a refusal is ==========

  @Test
  fun `when the answer is an exceeded limit then the change is refused at once and only that of the length is TOO_LONG`() =
    runTest {
      mapOf(
        ExceededLimit.MEMO_LENGTH to SyncOperationStatus.TOO_LONG,
        ExceededLimit.OTHER to SyncOperationStatus.FAILED,
      ).forEach { (limit, status) ->
        val server = FakeMemosServer(memo("memos/1", "note"))
        val device = SyncDevice(server)
        device.memos.createMemo("new")
        server.refuse(failure = { MemosHttpException(TOO_MANY_REQUESTS, limit) })

        assertEquals(setOf("note", "new"), device.syncedMemos().texts(), "$limit")

        assertEquals(listOf("CREATE new"), server.triedWrites, "$limit")
        assertEquals(listOf(status), device.statuses(), "$limit")
      }
    }

  @Test
  fun `when the answer is a rate limit or 503 then the change is tried four times and stays PENDING`() =
    runTest {
      listOf(TOO_MANY_REQUESTS, UNAVAILABLE).forEach { statusCode ->
        val server = FakeMemosServer(memo("memos/1", "note"))
        val device = SyncDevice(server)
        device.memos.createMemo("new")
        server.refuse(failure = { MemosHttpException(statusCode) })

        assertIs<SyncResult.Error>(device.engine.performSync(), "HTTP $statusCode")

        assertEquals(List(WRITES_WITH_RETRIES) { "CREATE new" }, server.triedWrites, "HTTP $statusCode")
        assertEquals(listOf(SyncOperationStatus.PENDING), device.statuses(), "HTTP $statusCode")
      }
    }

  // ========== What a refusal does not hold ==========

  @Test
  fun `when a change is refused then those of two other memos arrive with the same sync`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "one"), memo("memos/2", "two"), memo("memos/3", "three"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "one, refused")
      device.memos.updateMemo("memos/2", "two, edited")
      device.memos.deleteMemo("memos/3")
      server.refuse { "memos/1" in it }

      assertEquals(setOf("one, refused", "two, edited"), device.syncedMemos().texts())

      assertEquals(setOf("one", "two, edited"), server.memos.texts())
      assertEquals(listOf("one, refused"), device.queue.getAllOperations().map { it.content })
    }

  @Test
  fun `when a refusal is followed by a 503 on another memo then the sync fails and the refused change stays refused`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "one"), memo("memos/2", "two"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "one, refused")
      device.memos.updateMemo("memos/2", "two, edited")
      server.writeFailure = { MemosHttpException(if ("memos/1" in it) BAD_REQUEST else UNAVAILABLE) }

      val result = assertIs<SyncResult.Error>(device.engine.performSync())

      assertEquals(UNAVAILABLE, assertIs<MemosHttpException>(result.exception).statusCode)
      assertEquals(setOf("one, refused", "two, edited"), result.memos?.texts())
      assertEquals(listOf(SyncOperationStatus.FAILED, SyncOperationStatus.PENDING), device.statuses())
    }

  @Test
  fun `when a refusal cannot be stored then the sync fails and nothing behind it is sent and the next sync sends it again`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "one"), memo("memos/2", "two"))
      val queue = QueueWithoutRefusals()
      val device = SyncDevice(server, queue = queue)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "one, refused")
      device.memos.updateMemo("memos/2", "two, edited")
      server.refuse { "memos/1" in it }

      assertEquals("disk full", assertIs<SyncResult.Error>(device.engine.performSync()).message)

      assertEquals(listOf("UPDATE memos/1 one, refused"), server.triedWrites)
      assertEquals(listOf(SyncOperationStatus.IN_PROGRESS, SyncOperationStatus.PENDING), device.statuses())
      queue.canStoreRefusals = true
      assertEquals(setOf("one, refused", "two, edited"), device.syncedMemos().texts())
      assertEquals(listOf("UPDATE memos/1 one, refused", "UPDATE memos/1 one, refused", "UPDATE memos/2 two, edited"), server.triedWrites)
      assertEquals(listOf(SyncOperationStatus.FAILED), device.statuses())
    }

  private class QueueWithoutRefusals(
    private val queue: SyncQueueRepository = FakeSyncQueueRepository(),
  ) : SyncQueueRepository by queue {
    var canStoreRefusals = false

    override suspend fun updateStatus(
      id: String,
      status: SyncOperationStatus,
    ) {
      check(canStoreRefusals || status != SyncOperationStatus.FAILED) { "disk full" }
      queue.updateStatus(id, status)
    }
  }

  // ========== A correction of a refused text ==========

  @Test
  fun `when a refused UPDATE is corrected then the next sync sends the corrected text without a question`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
      device.memos.updateMemo("memos/1", "corrected")

      device.syncedMemos()

      device.assertSettledWith(server, "corrected")

      assertEquals(listOf("UPDATE memos/1 corrected"), server.triedWrites)
    }

  @Test
  fun `when a refused CREATE is corrected then the next sync makes one memo with the corrected text and the first date`() =
    runTest {
      val server = FakeMemosServer()
      val (device, note) = deviceWithRefusedNote(server)
      device.memos.updateMemo(note.name, "corrected")

      device.syncedMemos()

      device.assertSettledWith(server, "corrected")

      assertEquals(listOf("CREATE corrected"), server.triedWrites)
      assertEquals(listOf(note.name to LONG_AGO), server.memos.map { it.name to it.createTime })
      assertEquals(listOf(note.name to LONG_AGO), device.memos.cachedMemos().map { it.name to it.createTime })
    }

  @Test
  fun `when the correction of a refused UPDATE is refused too then its correction arrives`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
      device.refusedAgain(server) { memos.updateMemo("memos/1", "refused too") }
      assertEquals(setOf("refused too"), device.syncedMemos().texts())
      device.memos.updateMemo("memos/1", "corrected")

      device.syncedMemos()

      device.assertSettledWith(server, "corrected")

      assertEquals(listOf("UPDATE memos/1 corrected"), server.triedWrites)
    }

  @Test
  fun `when the correction of a refused CREATE is refused too then its correction arrives with the first date`() =
    runTest {
      val server = FakeMemosServer()
      val (device, note) = deviceWithRefusedNote(server)
      device.refusedAgain(server) { memos.updateMemo(note.name, "refused too") }
      assertEquals(listOf("refused too" to LONG_AGO), device.syncedMemos().textsAndDates())
      device.memos.updateMemo(note.name, "corrected")

      device.syncedMemos()

      device.assertSettledWith(server, "corrected")

      assertEquals(listOf("CREATE corrected"), server.triedWrites)
      assertEquals(listOf(LONG_AGO), server.memos.map { it.createTime })
    }

  @Test
  fun `when a correction and one made on it wait then one sync sends both`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
      device.memos.updateMemo("memos/1", "corrected")
      device.memos.updateMemo("memos/1", "corrected twice")

      device.syncedMemos()

      device.assertSettledWith(server, "corrected twice")

      assertEquals(listOf("UPDATE memos/1 corrected", "UPDATE memos/1 corrected twice"), server.triedWrites)
    }

  @Test
  fun `when a refused text and its correction wait before the first sync then this sync sends both`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      val note = device.memos.createMemo("refused note")
      device.memos.updateMemo(note.name, "corrected")
      server.refuse { it == "CREATE refused note" }

      device.syncedMemos()

      device.assertSettledWith(server, "corrected")

      assertEquals(listOf("CREATE refused note", "CREATE corrected"), server.triedWrites)
    }

  @Test
  fun `when a text is edited while the request with it is refused then the next sync sends the edit without a question`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "refused text")
      server.writeFailure = {
        device.memos.updateMemo("memos/1", "edited meanwhile")
        MemosHttpException(BAD_REQUEST)
      }
      assertEquals(setOf("edited meanwhile"), device.syncedMemos().texts())
      server.forgetRefusals()

      device.syncedMemos()

      device.assertSettledWith(server, "edited meanwhile")

      assertEquals(listOf("UPDATE memos/1 edited meanwhile"), server.triedWrites)
    }

  // ========== A refused text is deleted ==========

  @Test
  fun `when a refused new note is deleted then no write is tried and nothing is left`() =
    runTest {
      val server = FakeMemosServer()
      val (device, note) = deviceWithRefusedNote(server)
      device.memos.deleteMemo(note.name)

      device.syncedMemos()

      device.assertSettledWith(server)

      assertEquals(emptyList(), server.triedWrites)
      assertEquals(emptyList(), device.cache.readMemos())
    }

  @Test
  fun `when a memo with a refused text is deleted then it is deleted on the server`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
      device.memos.deleteMemo("memos/1")

      device.syncedMemos()

      device.assertSettledWith(server)

      assertEquals(listOf("DELETE memos/1"), server.triedWrites)
    }

  @Test
  fun `when a refused new note is deleted and then saved from an open editor then the note is there with the last text`() =
    runTest {
      val server = FakeMemosServer()
      val (device, note) = deviceWithRefusedNote(server)
      device.memos.deleteMemo(note.name)
      device.memos.updateMemo(note, "saved in the editor")

      device.syncedMemos()

      device.assertSettledWith(server, "saved in the editor")

      assertEquals(listOf("CREATE saved in the editor"), server.triedWrites)
      assertEquals(listOf(LONG_AGO), server.memos.map { it.createTime })
    }

  @Test
  fun `when a corrected note is deleted while the answer to its first try is lost then it is gone from the server`() =
    runTest {
      val server = FakeMemosServer()
      val (device, note) = deviceWithRefusedNote(server)
      device.memos.updateMemo(note.name, "corrected")
      server.beforeCreateReturns = {
        device.memos.deleteMemo(note.name)
        throw RuntimeException("answer lost")
      }

      assertEquals(emptyList(), device.syncedMemos())

      device.syncedMemos()

      device.assertSettledWith(server)
    }

  // ========== The first try arrived, its answer was lost and the retry refused ==========

  @Test
  fun `when a refused UPDATE had arrived then its correction arrives without a question`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = deviceWithRefused(server, hasArrived = true) { memos.updateMemo("memos/1", "refused text") }
      assertEquals(setOf("refused text"), server.memos.texts())
      device.memos.updateMemo("memos/1", "corrected")

      device.syncedMemos()

      device.assertSettledWith(server, "corrected")
    }

  @Test
  fun `when a refused CREATE had arrived then its correction arrives without a question`() =
    runTest {
      val server = FakeMemosServer()
      val (device, note) = deviceWithRefusedNote(server, hasArrived = true)
      device.memos.updateMemo(note.name, "corrected")

      device.syncedMemos()

      device.assertSettledWith(server, "corrected")

      assertEquals(listOf("UPDATE ${note.name} corrected"), server.triedWrites)
    }

  @Test
  fun `when a refused text had arrived and the memo is deleted then it is gone from the server`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = deviceWithRefused(server, hasArrived = true) { memos.updateMemo("memos/1", "refused text") }
      device.memos.deleteMemo("memos/1")
      device.syncedMemos()
      device.assertSettledWith(server)

      val emptyServer = FakeMemosServer()
      val (otherDevice, note) = deviceWithRefusedNote(emptyServer, hasArrived = true)
      otherDevice.memos.deleteMemo(note.name)
      otherDevice.syncedMemos()
      otherDevice.assertSettledWith(emptyServer)
    }

  @Test
  fun `when the first of two edits had arrived and the second sets the old text again then the same sync sends the second`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "edited")
      device.memos.updateMemo("memos/1", "note")
      server.loseAnswerAndRefuseRetry()

      assertEquals(setOf("note"), device.syncedMemos().texts())

      assertEquals(setOf("note"), server.memos.texts())
      assertEquals(emptyList(), device.queue.getAllOperations())
      assertEquals(listOf("UPDATE memos/1 edited", "UPDATE memos/1 edited", "UPDATE memos/1 note"), server.triedWrites)
    }

  @Test
  fun `when a new day had arrived then the marks and the delete behind it follow in the same sync`() =
    runTest {
      mapOf(false to listOf("ab"), true to emptyList()).forEach { (isDeleted, expected) ->
        val server = FakeMemosServer()
        val device = SyncDevice(server)
        device.memos.createMemo(dailyText("a"))
        device.mark("b")
        if (isDeleted) device.memos.deleteMemo(device.memos.cachedMemos().single())
        server.loseAnswerAndRefuseRetry()

        assertEquals(expected, device.syncedMemos().marks(), "deleted: $isDeleted")

        assertEquals(expected, server.memos.marks(), "deleted: $isDeleted")
        assertEquals(emptyList(), device.queue.getAllOperations(), "deleted: $isDeleted")
      }
    }

  @Test
  fun `when refused marks had arrived then the cache has the day of the server and the marks behind them follow without an answer`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.mark("b")
      server.loseAnswerAndRefuseRetry { device.mark("c") }

      assertEquals(listOf("abc"), device.syncedMemos().marks())

      assertEquals(listOf("ab"), server.memos.marks())
      assertEquals(listOf("ab"), device.cache.readMemos().marks())
      assertEquals(listOf(SyncOperationStatus.PENDING), device.statuses())
      server.triedWrites.clear()
      device.syncedMemos()
      device.assertSettledWith(server, dailyText("abc"))
      assertEquals(listOf("UPDATE"), server.triedWrites.kinds())
    }

  @Test
  fun `when a correction had arrived and its retry is refused then neither it nor the refused text is left after this sync`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
      device.memos.updateMemo("memos/1", "corrected")
      server.loseAnswerAndRefuseRetry()

      assertEquals(setOf("corrected"), device.syncedMemos().texts())

      assertEquals(setOf("corrected"), server.memos.texts())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when the list after such a refusal cannot be loaded then the sync fails and the refusal stays and nothing behind it is sent`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "one"), memo("memos/2", "two"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "one, edited")
      device.memos.updateMemo("memos/2", "two, edited")
      server.loseAnswerAndRefuseRetry { server.listFailure = { RuntimeException("connection lost") } }

      val result = assertIs<SyncResult.Error>(device.engine.performSync())

      assertEquals("connection lost", result.message)
      assertEquals(setOf("one, edited", "two, edited"), result.memos?.texts())
      assertEquals(listOf(SyncOperationStatus.FAILED, SyncOperationStatus.PENDING), device.statuses())
      assertEquals(listOf("UPDATE memos/1 one, edited", "UPDATE memos/1 one, edited"), server.triedWrites)
    }

  // ========== The user goes on with a memo whose delete was refused ==========

  @Test
  fun `when a memo is saved from its open editor behind its refused delete then the next sync sends its text without an answer`() =
    runTest {
      listOf("memos/1" to "saved in the editor", DAILY to dailyText("a") + "saved in the editor\n").forEach { (name, saved) ->
        val server = FakeMemosServer(memo("memos/1", "note"), dailyMemo("a"))
        val opened = server.memos.first { it.name == name }
        val device = deviceWithRefused(server) { memos.deleteMemo(name) }
        val other = server.memos.first { it.name != name }.content

        device.memos.updateMemo(opened, saved)

        assertEquals(setOf(saved, other), device.memos.cachedMemos().texts(), name)
        device.syncedMemos()
        device.assertSettledWith(server, saved, other)
        assertEquals(listOf("UPDATE $name $saved"), server.triedWrites, name)
      }
    }

  @Test
  fun `when such a memo was changed or deleted by the other device then the next sync asks and Keep local has the text`() =
    runTest {
      listOf("from the phone", null).forEach { ofThePhone ->
        val server = FakeMemosServer(memo("memos/1", "note"))
        val device = deviceWithRefused(server) { memos.deleteMemo("memos/1") }
        device.memos.updateMemo(memo("memos/1", "note"), "saved in the editor")
        server.memos.clear()
        ofThePhone?.let { server.memos += memo("memos/1", it) }

        val questions = device.questions()

        assertEquals(listOf("saved in the editor" to ofThePhone), questions.map { it.localMemo?.content to it.serverMemo?.content })
        assertEquals(listOf(SyncOperationStatus.PENDING), device.statuses())
        device.keepLocal(questions).settledMemos()
        device.assertSettledWith(server, "saved in the editor")
      }
    }

  @Test
  fun `when such a memo is deleted once more then the next sync deletes it on the server without an answer`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"), dailyMemo("a"))
      val device = deviceWithRefused(server) { memos.deleteMemo("memos/1") }
      device.memos.updateMemo(memo("memos/1", "note"), "saved in the editor")
      device.memos.deleteMemo("memos/1")
      assertEquals(setOf(dailyText("a")), device.memos.cachedMemos().texts())

      device.syncedMemos()

      device.assertSettledWith(server, dailyText("a"))
    }

  @Test
  fun `when a refused text and the refused delete behind it are followed by a save then what waited behind them arrives with it`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val refusedText = dailyText("a") + "refused\n"
      val device = deviceWithRefused(server) { memos.updateMemo(DAILY, refusedText) }
      device.refusedAgain(server) { memos.deleteMemo(DAILY) }
      device.memos.updateMemo(memo(DAILY, refusedText), dailyText("a") + "saved\n")
      device.mark("b")

      device.syncedMemos()

      device.assertSettledWith(server, dailyText("a") + "saved\n#habits/b\n")
    }

  // ========== The server has what a refused change asks for ==========

  @Test
  fun `when the other device made the refused change too then the next sync removes it without an answer or a write`() =
    runTest {
      val refusedText = dailyText("a") + "refused\n"
      listOf<Pair<List<Memo>, suspend SyncDevice.() -> Unit>>(
        listOf(memo(DAILY, refusedText)) to { memos.updateMemo(DAILY, refusedText) },
        emptyList<Memo>() to { memos.deleteMemo(DAILY) },
        listOf(dailyMemo("ab")) to { mark("b") },
      ).forEach { (onServer, change) ->
        val server = FakeMemosServer(dailyMemo("a"))
        val device = deviceWithRefused(server, change = change)
        server.memos.clear()
        server.memos += onServer

        device.syncedMemos()

        device.assertSettledWith(server, *onServer.map { it.content }.toTypedArray())

        assertEquals(emptyList(), server.triedWrites)
        assertEquals(onServer, device.cache.readMemos())
      }
    }

  @Test
  fun `when the server has only the second of two refused changes of a day then both wait for the answer`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("ab"))
      val device = deviceWithRefused(server) { unmark("b") }
      device.mark("b")
      val (_, marks) = device.queue.getAllOperations()
      device.queue.updateStatus(marks.id, SyncOperationStatus.FAILED)

      device.assertNothingIsSent(server)

      assertEquals(listOf("ab"), device.memos.cachedMemos().marks())
      device.engine.answerRefused(device.queue.getAllOperations(), RefusalChoice.SEND_AGAIN).settledMemos()
      device.assertSettledWith(server, dailyText("ab"))
      assertEquals(listOf("UPDATE", "UPDATE"), server.triedWrites.kinds())
    }

  // ========== The list lacks the memo of a refused CREATE, but its ID exists ==========

  @Test
  fun `when the ID of a corrected note exists and the new list has the refused text then the corrected one is sent in the same sync`() =
    runTest {
      val (server, device, note) = correctedNoteThatArrivesAfterTheList(onServer = "refused note")
      val fetchesBefore = server.fetches

      assertEquals(setOf("corrected"), device.syncedMemos().texts())

      assertEquals(listOf("CREATE corrected", "UPDATE ${note.name} corrected"), server.triedWrites)
      assertEquals(2, server.fetches - fetchesBefore)
      device.assertSettledWith(server, "corrected")
    }

  @Test
  fun `when the ID of a corrected note exists and the new list has the corrected text then the correction is done`() =
    runTest {
      val (server, device, _) = correctedNoteThatArrivesAfterTheList(onServer = "corrected")

      assertEquals(setOf("corrected"), device.syncedMemos().texts())

      assertEquals(listOf("CREATE corrected"), server.triedWrites)
      device.assertSettledWith(server, "corrected")
    }

  @Test
  fun `when the ID of a corrected note exists and the new list has another text then the correction asks and is PENDING`() =
    runTest {
      val (server, device, _) = correctedNoteThatArrivesAfterTheList(onServer = "from the phone")

      val question = device.questions().single()

      assertEquals("corrected" to "from the phone", question.localMemo?.content to question.serverMemo?.content)
      assertEquals(SyncOperationStatus.PENDING, question.operation.status)
      assertEquals(listOf("corrected" to SyncOperationStatus.PENDING), device.queue.getAllOperations().map { it.content to it.status })
      assertEquals(listOf("CREATE corrected"), server.triedWrites)
      device.keepLocal(listOf(question)).settledMemos()
      device.assertSettledWith(server, "corrected")
    }

  @Test
  fun `when the ID of a corrected note exists and the new list lacks it then the correction is refused with 409 in the log`() =
    runTest {
      val server = FakeMemosServer()
      val (device, note) = deviceWithRefusedNote(server)
      server.archived += memo(note.name, "from the phone")
      device.memos.updateMemo(note.name, "corrected")

      repeat(2) { assertEquals(setOf("corrected"), device.syncedMemos().texts()) }

      assertEquals(listOf("CREATE corrected"), server.triedWrites)
      assertEquals(listOf("from the phone"), server.archived.map { it.content })
      assertEquals(
        listOf("refused note" to SyncOperationStatus.FAILED, "corrected" to SyncOperationStatus.FAILED),
        device.queue.getAllOperations().map { it.content to it.status },
      )
      val correction = device.queue.getAllOperations().last()
      assertTrue(Log.logs.any { correction.id in it.message && "HTTP 409" in it.message })
    }

  /** The memo of the refused CREATE gets into the list only after the sync has read it. */
  private suspend fun correctedNoteThatArrivesAfterTheList(onServer: String): Triple<FakeMemosServer, SyncDevice, Memo> {
    val server = FakeMemosServer()
    val (device, note) = deviceWithRefusedNote(server)
    device.memos.updateMemo(note.name, "corrected")
    server.beforeListReturns = { server.memos += note.copy(content = onServer) }
    return Triple(server, device, note)
  }

  // ========== What waits behind a refused text ==========

  @Test
  fun `when marks stand between a refused text of their day and its correction then the correction waits even if they change nothing`() =
    runTest {
      val refusedText = dailyText("a") + "refused\n"
      listOf<suspend SyncDevice.() -> Unit>(
        { mark("b") },
        {
          mark("b")
          unmark("b")
        },
      ).forEach { marks ->
        val server = FakeMemosServer(dailyMemo("a"))
        val device = deviceWithRefused(server) { memos.updateMemo(DAILY, refusedText) }
        device.marks()
        device.memos.updateMemo(DAILY, dailyText("a") + "corrected\n")

        device.assertNothingIsSent(server)
      }
    }

  @Test
  fun `when an edit is made on another text than the refused one then it waits and the refused one stays`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
      device.memos.updateMemo(memo("memos/1", "note"), "from an open editor")

      device.assertNothingIsSent(server)

      assertEquals(listOf("refused text", "from an open editor"), device.queue.getAllOperations().map { it.content })
    }

  @Test
  fun `when a refused mark is taken back then the second mark waits`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("c"))
      val device = deviceWithRefused(server) { mark("a") }
      device.unmark("a")

      device.assertNothingIsSent(server)

      assertEquals(2, device.queue.getAllOperations().size)
    }

  @Test
  fun `when marks stand behind a refused change of their day then they wait and those of another day arrive`() =
    runTest {
      listOf<suspend SyncDevice.() -> Unit>(
        { memos.deleteMemo(DAILY) },
        { memos.updateMemo(DAILY, dailyText("a") + "refused\n") },
        { memos.updateMemo(DAILY, "no day any more") },
        { mark("c") },
      ).forEach { refused ->
        val server = FakeMemosServer(dailyMemo("a"))
        val device = deviceWithRefused(server, change = refused)
        device.mark("b")
        device.mark("d", NEXT_DAY)

        device.syncedMemos()

        assertEquals(listOf("CREATE ${dailyText("d", NEXT_DAY)}"), server.triedWrites)
        assertEquals(setOf(dailyText("a"), dailyText("d", NEXT_DAY)), server.memos.texts())
        assertEquals(listOf(SyncOperationStatus.FAILED, SyncOperationStatus.PENDING), device.statuses())
      }
    }

  @Test
  fun `when a day with refused marks is deleted then the delete waits`() =
    runTest {
      listOf(emptyList(), listOf(dailyMemo("a"))).forEach { memos ->
        val server = FakeMemosServer(*memos.toTypedArray())
        val device = deviceWithRefused(server) { mark("b") }
        device.memos.deleteMemo(device.memos.cachedMemos().single())

        device.assertNothingIsSent(server)
      }
    }

  @Test
  fun `when the other device moves a memo in conflict to the day of a refused CREATE then its correction waits for the answer`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = deviceWithRefused(server) { memos.createMemo(dailyText("b")) }
      val refused = device.queue.getAllOperations().single()
      assertEquals(SyncOperationType.CREATE to SyncOperationStatus.FAILED, refused.type to refused.status)
      device.memos.updateMemo("memos/1", "edited")
      device.memos.updateMemo(refused.memoName.orEmpty(), dailyText("b") + "corrected\n")
      server.memos[0] = memo("memos/1", dailyText("a"))

      val questions = device.questions()

      assertEquals(listOf("memos/1"), questions.map { it.operation.memoName })
      assertEquals(emptyList(), server.triedWrites)
      assertEquals(listOf(SyncOperationStatus.FAILED, SyncOperationStatus.PENDING, SyncOperationStatus.PENDING), device.statuses())
      device.keepServer(questions).settledMemos()
      device.assertSettledWith(server, dailyText("a"), dailyText("b") + "corrected\n")
      assertEquals(listOf("CREATE ${dailyText("b")}corrected\n"), server.triedWrites)
    }

  @Test
  fun `when the other device moves a memo in conflict to the day that a refused move leaves then its correction waits for the answer`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"), dailyMemo("a"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "edited")
      device.memos.updateMemo(DAILY, dailyText("a", NEXT_DAY) + "too long\n")
      server.memos[0] = memo("memos/1", "from the phone")
      server.refuse()
      device.questions()
      server.forgetRefusals()
      device.memos.updateMemo(DAILY, dailyText("a", NEXT_DAY) + "short\n")
      server.memos[0] = memo("memos/1", dailyText("c"))

      val questions = device.questions()

      assertEquals(listOf("memos/1"), questions.map { it.operation.memoName })
      assertEquals(emptyList(), server.triedWrites)
      assertEquals(listOf(SyncOperationStatus.PENDING, SyncOperationStatus.FAILED, SyncOperationStatus.PENDING), device.statuses())
      device.keepServer(questions).settledMemos()
      device.assertSettledWith(server, dailyText("c"), dailyText("a", NEXT_DAY) + "short\n")
      assertEquals(listOf("UPDATE $DAILY ${dailyText("a", NEXT_DAY)}short\n"), server.triedWrites)
    }

  @Test
  fun `when refused marks hold the day that a refused move leaves then the correction of the move waits for them too`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = deviceWithRefused(server) { mark("b") }
      device.memos.updateMemo(DAILY, dailyText("ab", NEXT_DAY) + "too long\n")
      val (_, move) = device.queue.getAllOperations()
      device.queue.updateStatus(move.id, SyncOperationStatus.TOO_LONG)
      device.memos.updateMemo(DAILY, dailyText("ab", NEXT_DAY) + "short\n")

      device.assertNothingIsSent(server)

      assertEquals(listOf(SyncOperationStatus.FAILED, SyncOperationStatus.TOO_LONG, SyncOperationStatus.PENDING), device.statuses())
      device.engine.answerRefused(device.queue.getAllOperations(), RefusalChoice.SEND_AGAIN).settledMemos()
      val writes = listOf(dailyText("ab"), dailyText("ab", NEXT_DAY) + "too long\n", dailyText("ab", NEXT_DAY) + "short\n")
      device.assertSettledWith(server, writes.last())
      assertEquals(writes.map { "UPDATE $DAILY $it" }, server.triedWrites)
    }

  @Test
  fun `when a refused edit moves a memo to another day then marks of either day in front of its correction make it wait`() =
    runTest {
      listOf(DAY, NEXT_DAY).forEach { date ->
        val server = FakeMemosServer(dailyMemo("a"))
        val device = deviceWithRefused(server) { memos.updateMemo(DAILY, dailyText("a", NEXT_DAY)) }
        device.mark("b", date)
        device.memos.updateMemo(DAILY, dailyText("ac", NEXT_DAY))

        device.assertNothingIsSent(server)
      }
    }

  @Test
  fun `when marks of the first day stand between two refused edits and a correction then it waits and the marks do too`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = deviceWithTwoRefusedEdits(server)
      device.mark("b")
      device.memos.updateMemo(DAILY, dailyText("acd", NEXT_DAY))

      device.assertNothingIsSent(server)
    }

  @Test
  fun `when a correction of two refused edits arrives then marks of the first day behind it follow in the same sync`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = deviceWithTwoRefusedEdits(server)
      device.memos.updateMemo(DAILY, dailyText("acd", NEXT_DAY))
      device.mark("b")

      device.syncedMemos()

      device.assertSettledWith(server, dailyText("acd", NEXT_DAY), dailyText("b"))

      assertEquals(listOf("UPDATE", "CREATE"), server.triedWrites.kinds())
    }

  /** Moved to the next day, and marked there by hand. */
  private suspend fun deviceWithTwoRefusedEdits(server: FakeMemosServer): SyncDevice {
    val device = deviceWithRefused(server) { memos.updateMemo(DAILY, dailyText("a", NEXT_DAY)) }
    device.refusedAgain(server) { memos.updateMemo(DAILY, dailyText("ac", NEXT_DAY)) }
    return device
  }

  @Test
  fun `when the other device makes the memo of a refused edit a memo of a day then marks of this day wait`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
      server.memos[0] = memo("memos/1", dailyText("a"))
      device.mark("b")

      device.assertNothingIsSent(server)
    }

  @Test
  fun `when the other device moved the memo of refused marks to another day then marks of that day do not wait for them`() =
    runTest {
      val server = FakeMemosServer()
      val device = deviceWithRefused(server, hasArrived = true) { mark("b") }
      val moved = server.memos.single().copy(content = dailyText("b", NEXT_DAY))
      server.memos[0] = moved
      device.mark("c", NEXT_DAY)

      device.syncedMemos()

      assertEquals(listOf("UPDATE ${moved.name} ${dailyText("bc", NEXT_DAY)}"), server.triedWrites)
      assertEquals(listOf(SyncOperationStatus.FAILED), device.statuses())
    }

  @Test
  fun `when the day of refused marks has another memo now then an edit of the moved one does not wait for them`() =
    runTest {
      val server = FakeMemosServer()
      val device = deviceWithRefused(server, hasArrived = true) { mark("b") }
      val moved = server.memos.single().copy(content = dailyText("b", NEXT_DAY))
      server.memos[0] = moved
      server.memos += dailyMemo("a")
      device.syncedMemos()
      device.memos.updateMemo(moved.name, dailyText("b", NEXT_DAY) + "edited\n")

      device.syncedMemos()

      assertEquals(setOf(dailyText("b", NEXT_DAY) + "edited\n", dailyText("a")), server.memos.texts())
      assertEquals(listOf(SyncOperationStatus.FAILED), device.statuses())
    }

  @Test
  fun `when only the second list of a sync shows that the memo of a held edit is of a day now then marks of this day wait`() =
    runTest {
      val refused: suspend SyncDevice.(FakeMemosServer) -> Unit = { server ->
        refusedAgain(server) { memos.updateMemo("memos/1", "edited") }
      }
      val inConflict: suspend SyncDevice.(FakeMemosServer) -> Unit = { server ->
        memos.updateMemo("memos/1", "edited")
        server.memos[0] = memo("memos/1", "from the phone")
      }
      mapOf(refused to SyncOperationStatus.FAILED, inConflict to SyncOperationStatus.PENDING).forEach { (change, status) ->
        val server = FakeMemosServer(memo("memos/1", "note"))
        val device = SyncDevice(server)
        device.syncedMemos()
        device.change(server)
        server.archived += device.memos.createMemo("archived on the phone")
        device.mark("b")
        server.beforeListReturns = { server.memos[0] = memo("memos/1", dailyText("a")) }

        assertIs<SyncResult.Success>(device.engine.performSync(), "$status")

        assertEquals(listOf("CREATE archived on the phone"), server.triedWrites, "$status")
        assertEquals(listOf("a"), server.memos.marks(), "$status")
        assertEquals(listOf(status, SyncOperationStatus.PENDING), device.statuses(), "$status")
      }
    }

  @Test
  fun `when the name of marks is taken and the new list shows that a refused edit holds them then they wait and take in the next mark`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
      device.mark("b")
      server.archived += device.memos.cachedMemos().first { it.name != "memos/1" }
      server.beforeListReturns = { server.memos[0] = memo("memos/1", dailyText("a")) }

      device.syncedMemos()

      assertEquals(listOf("CREATE ${dailyText("b")}"), server.triedWrites)
      assertEquals(listOf("a"), server.memos.marks())
      assertEquals(listOf(SyncOperationStatus.FAILED, SyncOperationStatus.PENDING), device.statuses())
      device.mark("c")
      val waiting = device.queue.getAllOperations().drop(1)
      assertEquals(listOf(mapOf("#habits/b" to true, "#habits/c" to true)), waiting.map { it.dayMarks()?.marks })
    }

  @Test
  fun `when the memo of a refused CREATE gets into the list during a sync then the marks and the edit behind it follow in this sync`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.syncedMemos()
      val day = device.memos.createMemo(dailyText("a"))
      device.mark("b")
      val archived = device.memos.createMemo("archived on the phone")
      server.archived += archived
      device.memos.updateMemo(day.name, dailyText("ab") + "slept well\n")
      server.loseAnswerAndRefuseRetry()

      assertEquals(setOf(dailyText("ab") + "slept well\n"), device.syncedMemos().texts())

      assertEquals(setOf(dailyText("ab") + "slept well\n"), server.memos.texts())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  // ========== The other device changed the memo of a refused text ==========

  @Test
  fun `when the other device changed the memo before the correction is sent then Keep local sends it and no refused change is left`() =
    assertAfterTheQuestion(expected = "corrected") { keepLocal(it) }

  @Test
  fun `when the other device changed the memo before the correction is sent then Keep server leaves no refused change`() =
    assertAfterTheQuestion(expected = "from the phone") { keepServer(it) }

  private fun assertAfterTheQuestion(
    expected: String,
    answer: suspend SyncDevice.(List<SyncConflict>) -> SyncResult,
  ) = runTest {
    val server = FakeMemosServer(memo("memos/1", "note"))
    val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
    server.memos[0] = memo("memos/1", "from the phone")
    device.memos.updateMemo("memos/1", "corrected")

    val questions = device.questions()

    assertEquals(listOf("corrected" to "from the phone"), questions.map { it.localMemo?.content to it.serverMemo?.content })
    assertEquals(emptyList(), server.triedWrites)
    assertEquals(setOf(expected), device.answer(questions).settledMemos().texts())
    device.assertSettledWith(server, expected)
  }

  @Test
  fun `when the other device deleted the memo then Keep local makes one memo with the corrected text and the old date`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note").copy(createTime = LONG_AGO))
      val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
      server.memos.clear()
      device.memos.updateMemo("memos/1", "corrected")

      val questions = device.questions()

      assertEquals(listOf("corrected" to null), questions.map { it.localMemo?.content to it.serverMemo })
      assertEquals(listOf("corrected" to LONG_AGO), device.keepLocal(questions).settledMemos().textsAndDates())
      device.assertSettledWith(server, "corrected")
    }

  // ========== Leftovers of older versions ==========

  @Test
  fun `when a refused change has no base then the view has the server text and a new edit is sent without a question`() =
    runTest {
      listOf(SyncOperationType.UPDATE to "old text", SyncOperationType.DELETE to null).forEach { (type, content) ->
        val leftover = withoutBase(type, content).copy(status = SyncOperationStatus.FAILED)
        val server = FakeMemosServer(memo("memos/1", "note"), dailyMemo("a"))
        val device = SyncDevice(server)
        device.queue.addOperation(leftover)

        assertEquals(setOf("note", dailyText("a")), device.syncedMemos().texts())
        device.memos.updateMemo("memos/1", "edited")

        assertEquals(setOf("edited", dailyText("a")), device.syncedMemos().texts())
        assertEquals(setOf("edited", dailyText("a")), server.memos.texts())
        assertEquals(listOf(leftover), device.queue.getAllOperations())
        device.memos.deleteMemo("memos/1")
        assertEquals(setOf(dailyText("a")), device.syncedMemos().texts())
        assertEquals(listOf(leftover), device.queue.getAllOperations())
      }
    }

  @Test
  fun `when an UPDATE without a base is refused then the edit behind it asks in the same sync`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.queue.addOperation(withoutBase(SyncOperationType.UPDATE, "old text"))
      device.memos.updateMemo("memos/1", "edited")
      server.refuse { it == "UPDATE memos/1 old text" }

      val questions = device.questions()

      assertEquals(listOf("edited" to "note"), questions.map { it.localMemo?.content to it.serverMemo?.content })
      assertEquals(listOf(SyncOperationStatus.FAILED, SyncOperationStatus.PENDING), device.statuses())
      assertEquals(setOf("note"), device.keepServer(questions).settledMemos().texts())
      assertEquals(listOf("old text"), device.queue.getAllOperations().map { it.content })
    }

  /** Written by an older version of the app, after the last change of the memo on the server. */
  private fun withoutBase(
    type: SyncOperationType,
    content: String?,
  ) = SyncOperation(id = "op-old", type = type, memoName = "memos/1", content = content, createdAt = SERVER_TIME + 1.hours)

  // ========== Steps ==========

  private suspend fun deviceWithRefusedNote(
    server: FakeMemosServer,
    hasArrived: Boolean = false,
  ): Pair<SyncDevice, Memo> {
    val name = newMemoName()
    val create = SyncOperation("op-new", SyncOperationType.CREATE, name, "refused note", createdAt = LONG_AGO)
    val device = deviceWithRefused(server, hasArrived) { queue.addOperation(create) }
    return device to device.memos.cachedMemos().first { it.name == name }
  }

  /** The next two syncs ask nothing, try no write and leave the view and the queue as they are. */
  private suspend fun SyncDevice.assertNothingIsSent(server: FakeMemosServer) {
    val shown = memos.cachedMemos().texts()
    val queued = queue.getAllOperations()
    val onServer = server.memos.toList()
    repeat(2) { assertEquals(shown, syncedMemos().texts()) }
    assertEquals(emptyList(), server.triedWrites)
    assertEquals(onServer, server.memos.toList())
    assertEquals(queued, queue.getAllOperations())
  }

  private fun List<Memo>.textsAndDates(): List<Pair<String, Instant?>> = map { it.content to it.createTime }
}
