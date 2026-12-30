package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

private const val DAILY = "memos/daily"

/** The two answers of the user to refused changes. */
class RefusalAnswerScenarioTest {
  private fun noteAndDay() = FakeMemosServer(memo("memos/1", "note"), dailyMemo("a"))

  // ========== Send again ==========

  @Test
  fun `when a refused change is sent again and the server takes it then it is there and the queue is empty`() =
    runTest {
      listOf<Pair<Set<String>, suspend SyncDevice.() -> Unit>>(
        setOf("edited", dailyText("a")) to { memos.updateMemo("memos/1", "edited") },
        setOf("note", "new", dailyText("a")) to { memos.createMemo("new") },
        setOf(dailyText("a")) to { memos.deleteMemo("memos/1") },
        setOf("note", dailyText("ab")) to { mark("b") },
      ).forEach { (expected, change) ->
        val server = noteAndDay()
        val device = deviceWithRefused(server, change = change)

        assertEquals(expected, device.sendAgain().settledMemos().texts())

        device.assertSettledWith(server, *expected.toTypedArray())
        assertEquals(1, server.triedWrites.size)
      }
    }

  @Test
  fun `when the server still refuses a change that is sent again then it is refused again and nothing else changes`() =
    runTest {
      val server = noteAndDay()
      val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
      val queued = device.queue.getAllOperations()
      server.refuse()

      assertEquals(setOf("refused text", dailyText("a")), device.sendAgain().settledMemos().texts())

      assertEquals(listOf("UPDATE memos/1 refused text"), server.triedWrites)
      assertEquals(queued, device.queue.getAllOperations())
      assertEquals(setOf("note", dailyText("a")), server.memos.texts())
    }

  @Test
  fun `when the other device changed the memo of a refused change then sending it again asks`() =
    runTest {
      val server = noteAndDay()
      val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
      server.memos[0] = memo("memos/1", "from the phone")

      val questions = assertIs<SyncResult.Success>(device.sendAgain()).conflicts

      assertEquals(listOf("refused text" to "from the phone"), questions.map { it.localMemo?.content to it.serverMemo?.content })
      assertEquals(emptyList(), server.triedWrites)
      device.keepLocal(questions).settledMemos()
      device.assertSettledWith(server, "refused text", dailyText("a"))
    }

  @Test
  fun `when a refused text and its refused correction are sent again then both arrive in their order`() =
    runTest {
      val server = FakeMemosServer()
      val device = deviceWithRefused(server) { memos.createMemo("refused note") }
      device.refusedAgain(server) { memos.updateMemo(memos.cachedMemos().single().name, "corrected") }

      device.sendAgain().settledMemos()

      device.assertSettledWith(server, "corrected")
      assertEquals(listOf("CREATE", "UPDATE"), server.triedWrites.kinds())
    }

  // ========== Discard ==========

  @Test
  fun `when a refused change is discarded then this sync has the memos of the server without a write even when its list fails`() =
    runTest {
      listOf<suspend SyncDevice.() -> Unit>(
        { memos.updateMemo("memos/1", "refused text") },
        { memos.createMemo("refused note") },
        { memos.deleteMemo("memos/1") },
        { mark("b") },
        { unmark("a") },
        { mark("b", NEXT_DAY) },
      ).forEach { change ->
        listOf(false, true).forEach { listFails ->
          val server = noteAndDay()
          val device = deviceWithRefused(server, change = change)
          if (listFails) server.listFailure = { RuntimeException("offline") }

          val result = device.discard()

          val memos = if (listFails) assertIs<SyncResult.Error>(result).memos else result.settledMemos()
          assertEquals(server.memos.toSet(), memos?.toSet())
          assertEquals(server.memos.toSet(), assertNotNull(device.cache.readMemos()).toSet())
          assertEquals(emptyList(), device.queue.getAllOperations())
          assertEquals(emptyList(), server.triedWrites)
        }
      }
    }

  @Test
  fun `when the other device deleted the memo of a discarded change then the memo is gone after the next list`() =
    runTest {
      listOf<suspend SyncDevice.() -> Unit>(
        { memos.updateMemo("memos/1", "refused text") },
        { memos.deleteMemo("memos/1") },
      ).forEach { change ->
        val server = noteAndDay()
        val device = deviceWithRefused(server, change = change)
        server.memos.removeAt(0)
        device.syncedMemos()

        assertEquals(setOf(dailyText("a")), device.discard().settledMemos().texts())

        assertEquals(setOf(dailyText("a")), assertNotNull(device.cache.readMemos()).texts())
        assertEquals(emptyList(), server.triedWrites)
      }
    }

  @Test
  fun `when marks deleted the memo of a refused edit and the edit is discarded then no empty card is shown when the list fails`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"), dailyMemo("b"))
      val device = deviceWithRefused(server) { unmark("b") }
      val marks = device.refused()
      device.refusedAgain(server) { memos.updateMemo("memos/1", "refused text") }
      server.memos.clear()
      server.memos += memo("memos/1", dailyText("b"))
      val afterMarks = device.engine.answerRefused(marks, RefusalChoice.SEND_AGAIN).settledMemos()
      assertEquals(setOf("refused text"), afterMarks.texts())
      assertEquals(emptyList(), server.memos.toList())
      server.listFailure = { RuntimeException("connection lost") }

      val result = assertIs<SyncResult.Error>(device.discard())

      assertEquals(emptyList(), result.memos)
    }

  @Test
  fun `when a refused note and its refused correction are discarded then nothing of the note is left`() =
    runTest {
      val server = noteAndDay()
      val device = deviceWithRefused(server) { memos.createMemo("refused note") }
      device.refusedAgain(server) { memos.updateMemo(memos.cachedMemos().first { it.content == "refused note" }.name, "corrected") }

      assertEquals(setOf("note", dailyText("a")), device.discard().settledMemos().texts())

      assertEquals(server.memos.toList(), device.cache.readMemos())
      device.assertSettledWith(server, "note", dailyText("a"))
      assertEquals(emptyList(), server.triedWrites)
    }

  @Test
  fun `when a refused note was deleted and saved from its open editor and refused again then a discard leaves nothing of it`() =
    runTest {
      val server = noteAndDay()
      val device = deviceWithRefused(server) { memos.createMemo("refused note") }
      val opened = device.memos.cachedMemos().first { it.content == "refused note" }
      device.memos.deleteMemo(opened)
      device.refusedAgain(server) { memos.updateMemo(opened, "saved in the editor") }
      assertEquals(setOf("note", dailyText("a")), device.discard().settledMemos().texts())

      assertEquals(server.memos.toList(), device.cache.readMemos())
      device.assertSettledWith(server, "note", dailyText("a"))
      assertEquals(emptyList(), server.triedWrites)
    }

  // ========== The queue has changed since the dialog opened ==========

  @Test
  fun `when a change is refused after the dialog opened then either answer leaves it alone`() =
    runTest {
      RefusalChoice.entries.forEach { choice ->
        val server = noteAndDay()
        val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
        val shown = device.refused()
        device.refusedAgain(server) { memos.createMemo("refused later") }

        device.engine.answerRefused(shown, choice).settledMemos()

        assertEquals(
          listOf("refused later" to SyncOperationStatus.FAILED),
          device.queue.getAllOperations().map { it.content to it.status },
          "$choice",
        )
      }
    }

  @Test
  fun `when a shown change has arrived by now then either answer changes nothing`() =
    runTest {
      RefusalChoice.entries.forEach { choice ->
        val server = noteAndDay()
        val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
        val shown = device.refused()
        device.sendAgain().settledMemos()
        server.triedWrites.clear()

        assertEquals(
          setOf("refused text", dailyText("a")),
          device.engine
            .answerRefused(shown, choice)
            .settledMemos()
            .texts(),
          "$choice",
        )

        device.assertSettledWith(server, "refused text", dailyText("a"))
        assertEquals(emptyList(), server.triedWrites, "$choice")
      }
    }

  @Test
  fun `when a change is discarded while it is sent again and refused again then it is gone`() =
    runTest {
      val server = noteAndDay()
      val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
      val shown = device.refused()
      lateinit var discard: Deferred<SyncResult>
      server.writeFailure = {
        discard = async { device.engine.answerRefused(shown, RefusalChoice.DISCARD) }
        yield()
        MemosHttpException(BAD_REQUEST)
      }

      assertEquals(setOf("refused text", dailyText("a")), device.sendAgain().settledMemos().texts())

      assertEquals(setOf("note", dailyText("a")), discard.await().settledMemos().texts())
      assertEquals(emptyList(), device.queue.getAllOperations())
      assertEquals(listOf("UPDATE memos/1 refused text"), server.triedWrites)
    }

  // ========== What waited behind a refused change ==========

  @Test
  fun `when an edit was made on another text and the refused one is sent again then the edit asks`() =
    runTest {
      val server = noteAndDay()
      val device = deviceWithAnEditOnAnotherText(server)

      val questions = assertIs<SyncResult.Success>(device.sendAgain()).conflicts

      assertEquals(listOf("from an open editor" to "refused text"), questions.map { it.localMemo?.content to it.serverMemo?.content })
      assertEquals(listOf("UPDATE memos/1 refused text"), server.triedWrites)
    }

  @Test
  fun `when an edit was made on another text and the refused one is discarded then the edit is sent if its base is there`() =
    runTest {
      val server = noteAndDay()
      val device = deviceWithAnEditOnAnotherText(server)

      device.discard().settledMemos()

      device.assertSettledWith(server, "from an open editor", dailyText("a"))
      assertEquals(listOf("UPDATE memos/1 from an open editor"), server.triedWrites)
    }

  @Test
  fun `when an edit was made on another text and the refused one is discarded then the edit asks if its base is gone`() =
    runTest {
      val server = noteAndDay()
      val device = deviceWithAnEditOnAnotherText(server)
      server.memos[0] = memo("memos/1", "from the phone")

      val questions = assertIs<SyncResult.Success>(device.discard()).conflicts

      assertEquals(
        listOf("from an open editor" to "from the phone"),
        questions.map { it.localMemo?.content to it.serverMemo?.content },
      )
      assertEquals(emptyList(), server.triedWrites)
    }

  private suspend fun deviceWithAnEditOnAnotherText(server: FakeMemosServer): SyncDevice {
    val device = deviceWithRefused(server) { memos.updateMemo("memos/1", "refused text") }
    device.memos.updateMemo(memo("memos/1", "note"), "from an open editor")
    return device
  }

  @Test
  fun `when a refused mark was taken back then after either answer it is off on the server`() =
    runTest {
      RefusalChoice.entries.forEach { choice ->
        listOf("c", "ca").forEach { marksOnServer ->
          val server = FakeMemosServer(dailyMemo("c"))
          val device = deviceWithRefused(server) { mark("a") }
          device.unmark("a")
          server.memos[0] = dailyMemo(marksOnServer)

          assertEquals(listOf("c"), device.answerRefused(choice).settledMemos().marks(), "$choice, $marksOnServer")

          device.assertSettledWith(server, dailyText("c"))
        }
      }
    }

  @Test
  fun `when marks waited behind a refused delete or text of their day then they are on the version that was chosen`() =
    runTest {
      val refusedText = dailyText("a") + "refused\n"
      val refuseDelete: suspend SyncDevice.() -> Unit = { memos.deleteMemo(DAILY) }
      val refuseText: suspend SyncDevice.() -> Unit = { memos.updateMemo(DAILY, refusedText) }
      listOf(
        Triple(refuseDelete, RefusalChoice.SEND_AGAIN, dailyText("b")),
        Triple(refuseDelete, RefusalChoice.DISCARD, dailyText("ab")),
        Triple(refuseText, RefusalChoice.SEND_AGAIN, "$refusedText#habits/b\n"),
        Triple(refuseText, RefusalChoice.DISCARD, dailyText("ab")),
      ).forEach { (change, choice, expected) ->
        val server = FakeMemosServer(dailyMemo("a"))
        val device = deviceWithRefused(server, change = change)
        device.mark("b")

        assertEquals(setOf(expected), device.answerRefused(choice).settledMemos().texts(), "$choice")

        device.assertSettledWith(server, expected)
      }
    }

  // ========== A day is deleted behind a refused change ==========

  @Test
  fun `when a day of this device alone with refused marks was deleted then Send again makes and deletes it and Discard writes nothing`() =
    runTest {
      mapOf(RefusalChoice.SEND_AGAIN to listOf("CREATE", "DELETE"), RefusalChoice.DISCARD to emptyList()).forEach { (choice, writes) ->
        val server = FakeMemosServer()
        val device = deviceWithRefused(server) { mark("b") }
        device.deleteTheDay()

        assertEquals(emptyList(), device.answerRefused(choice).settledMemos(), "$choice")

        device.assertSettledWith(server)
        assertEquals(writes, server.triedWrites.kinds(), "$choice")
      }
    }

  @Test
  fun `when a day of the server with refused marks was deleted and they are sent again then it is deleted there`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = deviceWithDeletedDay(server)

      assertEquals(emptyList(), device.sendAgain().settledMemos())

      device.assertSettledWith(server)
    }

  @Test
  fun `when a day of the server with refused marks was deleted and they are discarded then it asks and each answer does what it says`() =
    runTest {
      listOf<Pair<List<String>, suspend SyncDevice.() -> SyncResult>>(
        emptyList<String>() to { keepLocal(questionsAfterDiscard()) },
        listOf(dailyText("a")) to { keepServer(questionsAfterDiscard()) },
      ).forEach { (expected, answer) ->
        val server = FakeMemosServer(dailyMemo("a"))
        val device = deviceWithDeletedDay(server)

        assertEquals(expected, device.answer().settledMemos().map { it.content })

        device.assertSettledWith(server, *expected.toTypedArray())
      }
    }

  private suspend fun SyncDevice.questionsAfterDiscard() =
    assertIs<SyncResult.Success>(discard()).conflicts.also { questions ->
      assertEquals(listOf(null to dailyText("a")), questions.map { it.localMemo to it.serverMemo?.content })
    }

  private suspend fun deviceWithDeletedDay(server: FakeMemosServer): SyncDevice {
    val device = deviceWithRefused(server) { mark("b") }
    device.memos.deleteMemo(DAILY)
    return device
  }

  /** As without a refusal: marks are never passed over, and without their memo they go where marks of the day go then. */
  @Test
  fun `when the other device deleted or started the day then its deleted marks are there after Send again and go with Discard`() =
    runTest {
      val ofThePhone = memo("memos/phone", dailyText("c"))
      listOf(
        AnswersToADeletedDay(dailyMemo("a"), changedTo = null, sentAgain = listOf("b"), discarded = emptyList()),
        AnswersToADeletedDay(dailyMemo("a"), changedTo = ofThePhone, sentAgain = listOf("bc"), discarded = listOf("c")),
        AnswersToADeletedDay(day = null, changedTo = ofThePhone, sentAgain = listOf("bc"), discarded = listOf("c")),
      ).forEach { case ->
        mapOf(RefusalChoice.SEND_AGAIN to case.sentAgain, RefusalChoice.DISCARD to case.discarded).forEach { (choice, expected) ->
          val server = FakeMemosServer(*listOfNotNull(case.day).toTypedArray())
          val device = deviceWithRefused(server) { mark("b") }
          device.deleteTheDay()
          server.memos.clear()
          case.changedTo?.let { server.memos += it }

          assertEquals(expected, device.answerRefused(choice).settledMemos().marks(), "$choice, $case")

          assertEquals(expected, server.memos.marks(), "$choice, $case")
          assertEquals(emptyList(), device.queue.getAllOperations(), "$choice, $case")
        }
      }
    }

  private data class AnswersToADeletedDay(
    val day: Memo?,
    val changedTo: Memo?,
    val sentAgain: List<String>,
    val discarded: List<String>,
  )

  @Test
  fun `when a refused mark was taken back and then the day deleted then after either answer it is deleted without a question`() =
    runTest {
      RefusalChoice.entries.forEach { choice ->
        val server = FakeMemosServer(dailyMemo("c"))
        val device = deviceWithRefused(server) { mark("a") }
        device.unmark("a")
        device.deleteTheDay()

        assertEquals(emptyList(), device.answerRefused(choice).settledMemos(), "$choice")

        device.assertSettledWith(server)
      }
    }

  @Test
  fun `when the other device deleted the day of a refused delete then after either answer only the marks behind it are there`() =
    runTest {
      RefusalChoice.entries.forEach { choice ->
        listOf(null, "a", "c").forEach { laterMark ->
          val server = FakeMemosServer(dailyMemo("a"))
          val device = deviceWithRefused(server) { deleteTheDay() }
          laterMark?.let { device.mark(it) }
          server.memos.clear()

          assertEquals(listOfNotNull(laterMark), device.answerRefused(choice).settledMemos().marks(), "$choice, $laterMark")

          assertEquals(listOfNotNull(laterMark), server.memos.marks(), "$choice, $laterMark")
          assertEquals(emptyList(), device.queue.getAllOperations(), "$choice, $laterMark")
        }
      }
    }

  @Test
  fun `when a refused new day was marked and deleted and is sent again then no memo of it is left`() =
    runTest {
      val server = FakeMemosServer()
      val device = deviceWithRefused(server) { memos.createMemo(dailyText("a")) }
      device.mark("b")
      device.deleteTheDay()

      assertEquals(emptyList(), device.sendAgain().settledMemos())

      device.assertSettledWith(server)
    }

  @Test
  fun `when a refused new day was corrected and marked and deleted then a second memo of the day is the only one after the next sync`() =
    runTest {
      val server = FakeMemosServer()
      val device = deviceWithRefused(server) { memos.createMemo(dailyText("a")) }
      val refused = device.memos.cachedMemos().single()
      device.memos.updateMemo(refused.name, dailyText("a") + "corrected\n")
      device.mark("b")
      device.memos.createMemo(dailyText("ac"))
      device.memos.deleteMemo(refused.name)
      assertEquals(setOf(dailyText("ac")), device.memos.cachedMemos().texts())

      assertEquals(setOf(dailyText("ac")), device.syncedMemos().texts())

      device.assertSettledWith(server, dailyText("ac"))
    }

  private suspend fun SyncDevice.deleteTheDay() = memos.deleteMemo(memos.cachedMemos().single())

  // ========== Leftovers of older versions ==========

  @Test
  fun `when leftovers are sent again then nothing changes and when they are discarded then they go`() =
    runTest {
      val leftovers =
        listOf(SyncOperationType.UPDATE to "old text", SyncOperationType.DELETE to null).map { (type, content) ->
          SyncOperation("op-$type", type, "memos/1", content, createdAt = SERVER_TIME, status = SyncOperationStatus.FAILED)
        }
      val server = noteAndDay()
      val device = SyncDevice(server)
      leftovers.forEach { device.queue.addOperation(it) }
      val onServer = setOf("note", dailyText("a"))

      assertEquals(onServer, device.sendAgain().settledMemos().texts())
      assertEquals(leftovers, device.queue.getAllOperations())

      assertEquals(onServer, device.discard().settledMemos().texts())
      assertEquals(emptyList(), device.queue.getAllOperations())
      assertEquals(emptyList(), server.triedWrites)
    }

  // ========== Steps ==========

  /** What the dialog shows when it opens now. */
  private suspend fun SyncDevice.refused(): List<SyncOperation> = queue.getAllOperations().filter { it.isRefused }

  private suspend fun SyncDevice.answerRefused(choice: RefusalChoice): SyncResult = engine.answerRefused(refused(), choice)

  private suspend fun SyncDevice.sendAgain(): SyncResult = answerRefused(RefusalChoice.SEND_AGAIN)

  private suspend fun SyncDevice.discard(): SyncResult = answerRefused(RefusalChoice.DISCARD)
}
