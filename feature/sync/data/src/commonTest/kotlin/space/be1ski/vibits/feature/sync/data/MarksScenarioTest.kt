package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

private const val UNAVAILABLE = 503

/** Habit marks of two devices, "desktop" and "phone", on one server. */
class MarksScenarioTest {
  @Test
  fun `when another device marked a habit then a mark on the old copy joins it`() = assertMarksOfBothDevices(clockShift = Duration.ZERO)

  @Test
  fun `when the clock is an hour behind then a mark on the old copy joins that of the other device`() =
    assertMarksOfBothDevices(clockShift = -1.hours)

  @Test
  fun `when the clock is an hour ahead then a mark on the old copy joins that of the other device`() =
    assertMarksOfBothDevices(clockShift = 1.hours)

  private fun assertMarksOfBothDevices(clockShift: Duration) =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val (desktop, phone) = server.twoDevices()
      phone.mark("b")
      phone.syncedMemos()
      desktop.mark("c")
      desktop.queue.getAllOperations().forEach { desktop.queue.addOperation(it.copy(createdAt = it.createdAt + clockShift)) }

      assertEquals(listOf("abc"), desktop.syncedMemos().marks())
      assertEquals(listOf("abc"), server.memos.marks())
    }

  @Test
  fun `when a mark in an existing day is synced then the list is the one that was shown before`() =
    runTest {
      val device = SyncDevice(FakeMemosServer(dailyMemo("a"))).also { it.syncedMemos() }
      device.mark("b")
      val shown = device.memos.cachedMemos()

      assertEquals(listOf("ab"), shown.marks())
      assertEquals(shown, device.syncedMemos())
    }

  @Test
  fun `when another device cleared the only mark then a mark on the old copy stays alone`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val (desktop, phone) = server.twoDevices()
      phone.unmark("a")
      phone.syncedMemos()
      assertEquals(emptyList(), server.memos.toList())
      desktop.mark("c")

      assertEquals(listOf("c"), desktop.syncedMemos().marks())
      assertEquals(listOf("c"), server.memos.marks())
    }

  @Test
  fun `when both devices mark the same habit then it is there once and the second device sends nothing`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val (desktop, phone) = server.twoDevices()
      phone.mark("b")
      phone.syncedMemos()
      server.triedWrites.clear()
      desktop.mark("b")

      desktop.syncedMemos()

      assertEquals(listOf(dailyText("ab")), server.memos.map { it.content })
      assertEquals(emptyList(), server.triedWrites)
      assertEquals(emptyList(), desktop.queue.getAllOperations())
    }

  @Test
  fun `when another device changed the text of the day then a mark leaves its text and unknown tags and boxes as they are`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val (desktop, phone) = server.twoDevices()
      val text = "#habits/daily $DAY\n\n- [ ] #habit/old\nslept badly #mood\n- [x] #habits/a\n"
      phone.memos.updateMemo("memos/daily", text)
      phone.syncedMemos()
      desktop.mark("c")

      desktop.syncedMemos()

      assertEquals(listOf(text + "#habits/c\n"), server.memos.map { it.content })
    }

  @Test
  fun `when a mark is set and cleared here and another device set it meanwhile then it is off`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val (desktop, phone) = server.twoDevices()
      phone.mark("b")
      phone.syncedMemos()
      desktop.mark("b")
      desktop.unmark("b")

      assertEquals(listOf("a"), desktop.syncedMemos().marks())
      assertEquals(listOf("a"), server.memos.marks())
    }

  @Test
  fun `when a mark did not reach the server and is cleared then it is off although another device set it`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val (desktop, phone) = server.twoDevices()
      desktop.mark("b")
      server.writeFailure = { RuntimeException("offline") }
      assertIs<SyncResult.Error>(desktop.engine.performSync())
      server.writeFailure = { null }
      phone.mark("b")
      phone.syncedMemos()
      desktop.unmark("b")

      assertEquals(listOf("a"), desktop.syncedMemos().marks())
      assertEquals(listOf("a"), server.memos.marks())
    }

  @Test
  fun `when the last mark is cleared here and another device set one then the memo stays with that mark`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val (desktop, phone) = server.twoDevices()
      phone.mark("b")
      phone.syncedMemos()
      desktop.unmark("a")

      assertEquals(listOf("b"), desktop.syncedMemos().marks())
      assertEquals(listOf("memos/daily" to dailyText("b")), server.memos.map { it.name to it.content })
    }

  @Test
  fun `when another device deleted the day then clearing a mark on the old copy makes no memo and no request`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("ab"))
      val (desktop, phone) = server.twoDevices()
      phone.memos.deleteMemo("memos/daily")
      phone.syncedMemos()
      server.triedWrites.clear()
      desktop.unmark("b")

      assertEquals(emptyList(), desktop.syncedMemos())
      assertEquals(emptyList(), server.triedWrites)
      assertEquals(emptyList(), desktop.queue.getAllOperations())
    }

  @Test
  fun `when two devices make the first marks of a day then there is one memo with both`() =
    runTest {
      val server = FakeMemosServer()
      val (desktop, phone) = server.twoDevices()
      phone.mark("a")
      phone.syncedMemos()
      desktop.mark("b")

      assertEquals(listOf("ab"), desktop.syncedMemos().marks())
      assertEquals(listOf("ab"), server.memos.marks())
    }

  @Test
  fun `when another device started the day anew then a mark on the old copy goes to the new memo`() =
    assertChangeOfNewDay(oldMarks = "d", newMarks = "ab", expected = "abc") { mark("c") }

  @Test
  fun `when another device started the day anew then clearing a mark on the old copy goes to the new memo`() =
    assertChangeOfNewDay(oldMarks = "ad", newMarks = "ab", expected = "b") { unmark("a") }

  @Test
  fun `when another device started the day anew then clearing the last mark of the old copy goes to the new memo`() =
    assertChangeOfNewDay(oldMarks = "a", newMarks = "ab", expected = "b") { unmark("a") }

  private fun assertChangeOfNewDay(
    oldMarks: String,
    newMarks: String,
    expected: String,
    change: suspend SyncDevice.() -> Unit,
  ) = runTest {
    val server = FakeMemosServer(dailyMemo(oldMarks))
    val (desktop, phone) = server.twoDevices()
    phone.memos.deleteMemo("memos/daily")
    phone.syncedMemos()
    newMarks.forEach { phone.mark(it.toString()) }
    phone.syncedMemos()
    val newName = server.memos.single().name
    desktop.change()

    assertEquals(listOf(expected), desktop.syncedMemos().marks())
    assertEquals(mapOf(newName to dailyText(expected)), server.memos.textsByName())
    assertEquals(emptyList(), desktop.queue.getAllOperations())
  }

  @Test
  fun `when a list with a new mark arrives between a click and its write then both marks are on the server`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val (desktop, phone) = server.twoDevices()
      phone.mark("b")
      phone.syncedMemos()
      desktop.beforeChangeIsQueued = { desktop.syncedMemos() }

      desktop.mark("c")

      assertEquals(listOf("abc"), desktop.syncedMemos().marks())
      assertEquals(listOf("abc"), server.memos.marks())
    }

  @Test
  fun `when ten marks of a day that exists are made before a sync then one PATCH sends them`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("z"))
      val device = SyncDevice(server)
      device.syncedMemos()
      ('a'..'j').forEach { device.mark(it.toString()) }

      device.syncedMemos()

      assertEquals(listOf("abcdefghijz"), server.memos.marks())
      assertEquals(listOf("UPDATE"), server.triedWrites.kinds())
    }

  @Test
  fun `when ten marks of a new day are made before a sync then one POST sends them`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      ('a'..'j').forEach { device.mark(it.toString()) }

      device.syncedMemos()

      assertEquals(listOf("abcdefghij"), server.memos.marks())
      assertEquals(listOf("CREATE"), server.triedWrites.kinds())
    }

  // ========== The day has two memos on the server ==========

  @Test
  fun `when a day has two daily memos then every mark goes to the older one and the other stays as it was`() =
    runTest {
      val server = FakeMemosServer(older.copy(updateTime = SERVER_TIME + 2.minutes), newer)
      val device = SyncDevice(server)
      device.syncedMemos()

      device.mark("c")
      device.mark("d")
      val expected = mapOf("memos/1" to dailyText("abcd"), "memos/2" to dailyText("a"))
      assertEquals(expected, device.memos.cachedMemos().textsByName())
      device.syncedMemos()

      assertEquals(expected, server.memos.textsByName())
    }

  @Test
  fun `when both memos of the day have a mark then clearing it takes one PATCH for each and both stay`() =
    runTest {
      val server = FakeMemosServer(older, newer)
      val device = SyncDevice(server)
      device.syncedMemos()
      device.unmark("a")

      assertEquals(listOf("", "b"), device.syncedMemos().marks())

      assertEquals(listOf("b", ""), server.memos.marks())
      assertEquals(listOf("UPDATE", "UPDATE"), server.triedWrites.kinds())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a mark is cleared in two memos and the second PATCH gets no answer then the next sync ends it`() =
    listOf(true to emptyList(), false to listOf("UPDATE")).forEach { (hasArrived, writesOfTheNextSync) ->
      runTest {
        val server = FakeMemosServer(older, newer)
        val device = SyncDevice(server)
        device.syncedMemos()
        device.unmark("a")
        val cleared = mapOf("memos/1" to dailyText("b"), "memos/2" to dailyText(""))
        val goOffline = { server.writeFailure = { RuntimeException("offline") } }
        val loseAnswer =
          suspend {
            goOffline()
            throw RuntimeException("answer lost")
          }
        server.beforeUpdateReturns = { if (hasArrived) server.beforeUpdateReturns = loseAnswer else goOffline() }

        assertIs<SyncResult.Error>(device.engine.performSync())

        assertEquals(dailyText(if (hasArrived) "" else "a"), server.memos.textsByName()["memos/2"])
        assertEquals(cleared, device.memos.cachedMemos().textsByName())
        assertEquals(listOf(SyncOperationStatus.PENDING), device.queue.getAllOperations().map { it.status })

        server.writeFailure = { null }
        server.triedWrites.clear()
        assertEquals(cleared, device.syncedMemos().textsByName())

        assertEquals(cleared, server.memos.textsByName())
        assertEquals(writesOfTheNextSync, server.triedWrites.kinds())
        assertEquals(emptyList(), device.queue.getAllOperations())
      }
    }

  @Test
  fun `when one of two memos without a create time is edited here then a mark goes to the same memo in the view and on the server`() =
    listOf("memos/1", "memos/2").forEach { edited ->
      runTest {
        val server = FakeMemosServer(older.copy(createTime = null), newer.copy(createTime = null))
        val device = SyncDevice(server)
        device.syncedMemos()
        device.memos.updateMemo(edited, dailyText("a") + "slept well\n")
        device.mark("c")
        val shown = device.memos.cachedMemos().textsByName()

        device.syncedMemos()

        assertEquals(listOf("memos/1"), shown.filterValues { "#habits/c" in it }.keys.toList(), edited)
        assertEquals(shown, server.memos.textsByName(), edited)
      }
    }

  @Test
  fun `when the second memo of a day is deleted here and both on the other device then a mark made in the first one gets a new memo`() =
    runTest {
      listOf("a", "ac").forEach { marksOfSecond ->
        val server = FakeMemosServer(older, newer)
        val device = SyncDevice(server)
        device.syncedMemos()
        device.mark("c")
        device.memos.updateMemo(newer.name, dailyText(marksOfSecond))
        device.memos.deleteMemo(newer.name)
        server.memos.clear()

        assertEquals(listOf("c"), device.syncedMemos().marks(), marksOfSecond)

        assertEquals(listOf("c"), server.memos.marks(), marksOfSecond)
        assertEquals(emptyList(), device.queue.getAllOperations(), marksOfSecond)
      }
    }

  @Test
  fun `when a new day is marked and deleted here and the other device has started it then its memo stays with the marks of both`() =
    runTest {
      listOf("b" to "b\nslept well\n#habits/a", "a" to "a\nslept well").forEach { (markOfThePhone, expectedEnd) ->
        val server = FakeMemosServer()
        val (desktop, phone) = server.twoDevices()
        desktop.mark("a")
        desktop.deleteDay()
        phone.mark(markOfThePhone)
        phone.memos.updateMemo(phone.memos.cachedMemos().single(), dailyText(markOfThePhone) + "slept well\n")
        phone.syncedMemos()
        val expected = listOf("#habits/daily $DAY\n\n#habits/$expectedEnd\n")

        assertEquals(expected, desktop.syncedMemos().map { it.content }, markOfThePhone)

        assertEquals(expected, server.memos.map { it.content }, markOfThePhone)
        assertEquals(emptyList(), desktop.queue.getAllOperations(), markOfThePhone)
        desktop.assertDayCanBeDeleted(server)
      }
    }

  @Test
  fun `when a day is marked and deleted here and the other device deleted it too then a new memo has the mark`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val (desktop, phone) = server.twoDevices()
      desktop.mark("b")
      desktop.deleteDay()
      phone.deleteDay()
      phone.syncedMemos()

      assertEquals(listOf("b"), desktop.syncedMemos().marks())

      assertEquals(listOf("b"), server.memos.marks())
      assertEquals(emptyList(), desktop.queue.getAllOperations())
      desktop.assertDayCanBeDeleted(server)
    }

  private suspend fun SyncDevice.assertDayCanBeDeleted(server: FakeMemosServer) {
    deleteDay()
    assertEquals(emptyList(), syncedMemos())
    assertEquals(emptyList(), server.memos.toList())
    assertEquals(emptyList(), queue.getAllOperations())
  }

  @Test
  fun `when a mark is set and cleared and set again in a deleted day and the other device has a day with it then that day has it`() =
    runTest {
      val server = FakeMemosServer()
      val (desktop, phone) = server.twoDevices()
      desktop.mark("a")
      desktop.mark("b")
      desktop.unmark("b")
      desktop.memos.updateMemo(desktop.memos.cachedMemos().single(), dailyText("a") + "slept well\n")
      desktop.mark("b")
      desktop.deleteDay()
      phone.mark("b")
      phone.syncedMemos()

      assertEquals(listOf("ab"), desktop.syncedMemos().marks())

      assertEquals(listOf("ab"), server.memos.marks())
      assertEquals(emptyList(), desktop.queue.getAllOperations())
    }

  @Test
  fun `when a new day is marked and edited and marked again and deleted then a second memo with these marks is the only one`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.syncedMemos()
      device.mark("a")
      val first = device.memos.cachedMemos().single()
      device.memos.updateMemo(first, dailyText("a") + "slept well\n")
      device.mark("b")
      val second = device.memos.createMemo(dailyText("ab"))
      device.memos.deleteMemo(first.name)

      assertEquals(mapOf(second.name to dailyText("ab")), device.syncedMemos().textsByName())

      assertEquals(mapOf(second.name to dailyText("ab")), server.memos.textsByName())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a mark of a deleted day was written by hand into a second memo then that memo has its text and nothing is asked`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.syncedMemos()
      device.mark("a")
      device.makeWaitingChangesOlder()
      val first = device.memos.cachedMemos().single()
      val second = device.memos.createMemo(dailyText("a"))
      device.mark("b")
      assertEquals(mapOf(first.name to dailyText("ab"), second.name to dailyText("a")), device.memos.cachedMemos().textsByName())
      val edited = dailyText("ab") + "slept well\n"
      device.memos.updateMemo(second.name, edited)
      device.memos.deleteMemo(first.name)

      assertEquals(mapOf(second.name to edited), device.syncedMemos().textsByName())

      assertEquals(mapOf(second.name to edited), server.memos.textsByName())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a second memo of a new day is written by hand and deleted before the first sync then the marks of the day arrive`() =
    runTest {
      listOf("b", "ab").forEach { marksOfSecond ->
        val server = FakeMemosServer()
        val device = SyncDevice(server)
        device.syncedMemos()
        device.mark("a")
        val second = device.memos.createMemo(dailyText(marksOfSecond))
        device.memos.deleteMemo(second.name)

        assertEquals(listOf("a"), device.syncedMemos().marks(), marksOfSecond)

        assertEquals(listOf("a"), server.memos.marks(), marksOfSecond)
        assertEquals(emptyList(), device.queue.getAllOperations(), marksOfSecond)
      }
    }

  @Test
  fun `when a marked day was deleted and an earlier note cannot be sent then the day of the other device is shown as it will be sent`() =
    runTest {
      val server = FakeMemosServer()
      val (desktop, phone) = server.twoDevices()
      val note = desktop.memos.createMemo("note")
      desktop.mark("a")
      desktop.memos.deleteMemo(desktop.memos.cachedMemos().first { it.name != note.name })
      phone.mark("b")
      phone.syncedMemos()
      server.writeFailure = { RuntimeException("offline") }

      assertEquals(listOf("ab"), assertIs<SyncResult.Error>(desktop.engine.performSync()).memos?.marks())

      assertEquals(listOf("ab"), desktop.memos.cachedMemos().marks())
      server.writeFailure = { null }
      val day = desktop.memos.cachedMemos().first { it.name != note.name }
      desktop.memos.updateMemo(day, day.content + "slept well\n")
      val expected = setOf("note", dailyText("ba") + "slept well\n")
      assertEquals(expected, desktop.syncedMemos().texts())
      assertEquals(expected, server.memos.texts())
      assertEquals(emptyList(), desktop.queue.getAllOperations())
    }

  @Test
  fun `when a mark is cleared before a second memo of the day is deleted then it is off although another device set it`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val (desktop, phone) = server.twoDevices()
      phone.mark("b")
      phone.syncedMemos()
      desktop.mark("b")
      val second = desktop.memos.createMemo(dailyText("c"))
      desktop.unmark("b")
      desktop.memos.deleteMemo(second.name)

      assertEquals(listOf("a"), desktop.syncedMemos().marks())

      assertEquals(listOf("a"), server.memos.marks())
      assertEquals(emptyList(), desktop.queue.getAllOperations())
    }

  @Test
  fun `when a PATCH is tried again and the marked memo is gone then the other memo of the day has the mark`() =
    runTest {
      val x = memo("memos/x", dailyText("a"))
      val y = memo("memos/y", dailyText("bd")).copy(createTime = SERVER_TIME + 1.minutes)
      val server = FakeMemosServer(x, y)
      val device = SyncDevice(server)
      device.syncedMemos()
      device.habits(DAY, mapOf("#habits/c" to true, "#habits/b" to false), isDeleteConfirmed = false)
      device.memos.deleteMemo(x.name)
      server.memos.removeAll { it.name == x.name }
      server.writeFailure = {
        server.writeFailure = { null }
        MemosHttpException(UNAVAILABLE)
      }

      assertEquals(listOf("cd"), device.syncedMemos().marks())

      assertEquals(mapOf(y.name to dailyText("dc")), server.memos.textsByName())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a new day is deleted but a second memo of it has one of its marks then only that memo is left`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.syncedMemos()
      device.mark("a")
      device.mark("b")
      val first = device.memos.cachedMemos().single()
      val second = device.memos.createMemo(dailyText("b"))
      device.memos.deleteMemo(first.name)

      assertEquals(mapOf(second.name to dailyText("b")), device.syncedMemos().textsByName())

      assertEquals(mapOf(second.name to dailyText("b")), server.memos.textsByName())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a day written by hand is marked and deleted then a second memo of it has its text and nothing is asked`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.syncedMemos()
      val first = device.memos.createMemo(dailyText("a"))
      device.makeWaitingChangesOlder()
      val second = device.memos.createMemo(dailyText("c"))
      device.mark("b")
      assertEquals(mapOf(first.name to dailyText("ab"), second.name to dailyText("c")), device.memos.cachedMemos().textsByName())
      val edited = dailyText("c") + "slept well\n"
      device.memos.updateMemo(second.name, edited)
      device.memos.deleteMemo(first.name)

      assertEquals(mapOf(second.name to edited), device.syncedMemos().textsByName())

      assertEquals(mapOf(second.name to edited), server.memos.textsByName())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a mark was set and cleared before another memo of the day is deleted then a later mark of the other device stays`() =
    runTest {
      val x = memo("memos/x", dailyText("a"))
      val y = memo("memos/y", dailyText("c")).copy(createTime = SERVER_TIME + 1.minutes)
      val server = FakeMemosServer(x, y)
      val (desktop, phone) = server.twoDevices()
      desktop.mark("b")
      desktop.memos.updateMemo(x.name, dailyText("ab") + "slept well\n")
      desktop.unmark("b")
      desktop.memos.createMemo("note")
      desktop.memos.deleteMemo(y.name)
      server.writeFailure = { write -> RuntimeException("offline").takeIf { write.startsWith("CREATE") } }
      assertIs<SyncResult.Error>(desktop.engine.performSync())
      assertEquals(dailyText("a") + "slept well\n", server.memos.textsByName()[x.name])
      server.writeFailure = { null }
      phone.syncedMemos()
      phone.mark("b")
      phone.syncedMemos()

      desktop.syncedMemos()

      assertEquals(setOf(dailyText("a") + "slept well\n#habits/b\n", "note"), server.memos.texts())
      assertEquals(emptyList(), desktop.queue.getAllOperations())
    }

  @Test
  fun `when the day is deleted by both devices between two marks then both marks arrive and only the edit behind them asks`() =
    runTest {
      val x = memo("memos/x", dailyText("a"))
      val server = FakeMemosServer(x)
      val (desktop, phone) = server.twoDevices()
      phone.deleteDay()
      phone.syncedMemos()
      desktop.mark("b")
      desktop.makeWaitingChangesOlder()
      val y = desktop.memos.createMemo(dailyText("c"))
      desktop.memos.deleteMemo(x.name)
      desktop.mark("d")
      assertEquals(mapOf(y.name to dailyText("cd")), desktop.memos.cachedMemos().textsByName())
      val edited = dailyText("cd") + "slept well\n"
      desktop.memos.updateMemo(y.name, edited)

      val question = desktop.questions().single()

      assertEquals(y.name to dailyText("c"), question.operation.memoName to question.serverMemo?.content)
      assertEquals(setOf(dailyText("bd"), dailyText("c")), server.memos.texts())
      assertEquals(setOf(dailyText("bd"), edited), desktop.keepLocal(listOf(question)).settledMemos().texts())
      assertEquals(setOf(dailyText("bd"), edited), server.memos.texts())
      assertEquals(emptyList(), desktop.queue.getAllOperations())
    }

  private val older = memo("memos/1", dailyText("ab"))
  private val newer = memo("memos/2", dailyText("a")).copy(createTime = SERVER_TIME + 1.minutes, updateTime = SERVER_TIME + 1.minutes)

  // ========== The answer to the POST of marks is lost ==========

  @Test
  fun `when the answer to a POST of marks is lost then the next sync tries no write and there is one memo`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.mark("a")
      device.loseAnswerAndEndSync(server)

      assertEquals(listOf("a"), device.syncedMemos().marks())

      assertEquals(listOf("a"), server.memos.marks())
      assertEquals(emptyList(), server.triedWrites)
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a mark follows a POST without an answer then the next sync sends one PATCH`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.mark("a")
      device.loseAnswerAndEndSync(server)
      device.mark("b")

      assertEquals(listOf("ab"), device.syncedMemos().marks())

      assertEquals(listOf("ab"), server.memos.marks())
      assertEquals(listOf("UPDATE"), server.triedWrites.kinds())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a mark follows a POST without an answer and its PATCH fails then the sync after that sends it`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.mark("a")
      device.loseAnswerAndEndSync(server)
      device.mark("b")
      device.failWriting(server)
      assertEquals(listOf("ab"), device.memos.cachedMemos().marks())

      assertEquals(listOf("ab"), device.syncedMemos().marks())

      assertEquals(listOf("ab"), server.memos.marks())
      assertEquals(listOf("UPDATE"), server.acceptedWrites.kinds())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when the answer to a POST of marks is lost inside the retries of a sync then this sync leaves one memo and an empty queue`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.mark("a")
      server.beforeCreateReturns = { throw RuntimeException("answer lost") }

      assertEquals(listOf("a"), device.syncedMemos().marks())

      assertEquals(listOf("a"), server.memos.marks())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when the day is deleted during a POST of marks without an answer then no memo is left after the next sync`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.mark("a")
      server.beforeCreateReturns = {
        device.deleteDay()
        throw RuntimeException("answer lost")
      }

      assertEquals(emptyList(), device.syncedMemos())
      assertEquals(emptyList(), device.syncedMemos())

      assertEquals(emptyList(), server.memos.toList())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when the POST of marks was lost and the list cannot be read again then the day can be deleted and no memo is left`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.mark("a")
      server.beforeCreateReturns = { throw RuntimeException("answer lost") }
      server.failSecondFetch()

      assertIs<SyncResult.Error>(device.engine.performSync())
      assertEquals(listOf(SyncOperationStatus.PENDING), device.queue.getAllOperations().map { it.status })
      server.listFailure = { null }
      device.deleteDay()

      assertEquals(emptyList(), device.syncedMemos())
      assertEquals(emptyList(), server.memos.toList())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when the memo of an earlier POST appears after the list was made then the list is read again and one PATCH adds the later mark`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.mark("a")
      device.loseAnswerAndEndSync(server)
      val late = server.memos.single()
      server.memos.clear()
      server.beforeListReturns = { server.memos += late }
      device.mark("b")
      val fetchesBefore = server.fetches

      assertEquals(listOf("ab"), device.syncedMemos().marks())

      assertEquals(mapOf(late.name to dailyText("ab")), server.memos.textsByName())
      assertEquals(listOf("CREATE", "UPDATE"), server.triedWrites.kinds())
      assertEquals(listOf("UPDATE"), server.acceptedWrites.kinds())
      assertEquals(2, server.fetches - fetchesBefore)
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when the memo of a lost POST was archived then a new memo gets the marks and the edit behind them`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.mark("a")
      device.loseAnswerAndEndSync(server)

      device.assertArchivedDayIsMadeAnew(server, marks = "a")
    }

  @Test
  fun `when the archived memo of a lost POST is still in the cache then a new memo gets the marks and there is one card`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.mark("a")
      device.loseAnswerAndEndSync(server)
      device.mark("b")
      device.failWriting(server)
      assertEquals(listOf("a"), assertNotNull(device.cache.readMemos()).marks())

      device.assertArchivedDayIsMadeAnew(server, marks = "ab")
    }

  private suspend fun SyncDevice.assertArchivedDayIsMadeAnew(
    server: FakeMemosServer,
    marks: String,
  ) {
    val day = memos.cachedMemos().single()
    assertEquals(dailyText(marks), day.content)
    val archivedText = server.memos.single().content
    server.archived += server.memos
    server.memos.clear()
    val edited = day.content + "slept well\n"
    memos.updateMemo(day.name, edited)

    val shown = syncedMemos()

    assertEquals(listOf(edited), shown.map { it.content })
    assertEquals(shown, memos.cachedMemos())
    assertEquals(shown, restarted().memos.cachedMemos())
    assertEquals(shown.textsByName(), server.memos.textsByName())
    assertEquals(listOf(day.name to archivedText), server.archived.map { it.name to it.content })
    assertEquals(emptyList(), queue.getAllOperations())
  }

  @Test
  fun `when the day is deleted under the old name while the marks of an archived memo get a new one then no memo is left`() =
    runTest {
      val (server, device, day) = dayWhoseMarksGetANewName { device, day -> device.memos.deleteMemo(day) }

      assertEquals(emptyList(), device.syncedMemos())

      assertEquals(emptyList(), server.memos.toList())
      assertEquals(listOf(day.name), server.archived.map { it.name })
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when the day is edited under the old name while the marks of an archived memo get a new one then the new memo has the text`() =
    runTest {
      val edited = dailyText("a") + "slept well\n"
      val (server, device, _) = dayWhoseMarksGetANewName { device, day -> device.memos.updateMemo(day, edited) }

      assertEquals(listOf(edited), device.syncedMemos().map { it.content })

      assertEquals(listOf(edited), server.memos.map { it.content })
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  /** @param change made while the POST with the new name runs. The screen has the card with the old one. */
  private suspend fun dayWhoseMarksGetANewName(change: suspend (SyncDevice, Memo) -> Unit): Triple<FakeMemosServer, SyncDevice, Memo> {
    val server = FakeMemosServer()
    val device = SyncDevice(server)
    device.syncedMemos()
    device.mark("a")
    val day = device.memos.cachedMemos().single()
    device.loseAnswerAndEndSync(server)
    server.archived += server.memos
    server.memos.clear()
    server.beforeCreateReturns = { change(device, day) }
    device.syncedMemos()
    return Triple(server, device, day)
  }

  @Test
  fun `when the memo of a lost POST was moved to another date then a new memo gets the marks and the edit asks`() =
    runTest {
      val server = FakeMemosServer()
      val (desktop, phone) = server.twoDevices()
      desktop.mark("a")
      desktop.loseAnswerAndEndSync(server)
      val day = desktop.memos.cachedMemos().single()
      phone.syncedMemos()
      phone.memos.updateMemo(day.name, dailyText("a", NEXT_DAY))
      phone.syncedMemos()
      desktop.memos.updateMemo(day.name, dailyText("a") + "slept well\n")

      val question = desktop.questions().single()

      assertEquals(day.name, question.operation.memoName)
      assertEquals(dailyText("a", NEXT_DAY), question.serverMemo?.content)
      assertEquals(setOf(dailyText("a"), dailyText("a", NEXT_DAY)), server.memos.texts())
    }

  @Test
  fun `when another device replaced the memo of a lost POST then there is one card of the day`() =
    runTest {
      val server = FakeMemosServer()
      val (desktop, phone) = server.twoDevices()
      desktop.mark("a")
      desktop.loseAnswerAndEndSync(server)
      desktop.mark("b")
      desktop.failWriting(server)
      phone.syncedMemos()
      phone.deleteDay()
      phone.syncedMemos()
      phone.mark("c")
      phone.syncedMemos()

      assertEquals(listOf("abc"), desktop.syncedMemos().marks())

      assertEquals(listOf("abc"), desktop.memos.cachedMemos().marks())
      assertEquals(
        listOf("abc"),
        desktop
          .restarted()
          .memos
          .cachedMemos()
          .marks(),
      )
      assertEquals(listOf("abc"), server.memos.marks())
    }

  /** The server keeps whole seconds: a memo made in the same second is not the older one there. */
  private suspend fun SyncDevice.makeWaitingChangesOlder() =
    queue.getAllOperations().forEach { queue.addOperation(it.copy(createdAt = it.createdAt - 1.hours)) }

  private suspend fun SyncDevice.deleteDay() = memos.deleteMemo(memos.cachedMemos().single().name)

  /** The list arrives, no write does, and the one operation that waits stays as it was. */
  private suspend fun SyncDevice.failWriting(server: FakeMemosServer) {
    val waiting = queue.getAllOperations().single { it.isUnsent }
    server.writeFailure = { RuntimeException("offline") }
    assertIs<SyncResult.Error>(engine.performSync())
    val expected = listOf(Triple(waiting.id, SyncOperationType.MARKS, SyncOperationStatus.PENDING))
    assertEquals(expected, queue.getAllOperations().map { Triple(it.id, it.type, it.status) })
    server.writeFailure = { null }
    server.triedWrites.clear()
  }
}
