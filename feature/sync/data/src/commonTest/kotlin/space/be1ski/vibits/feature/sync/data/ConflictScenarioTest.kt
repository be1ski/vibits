package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private const val BAD_REQUEST = 400
private const val NOT_FOUND = 404
private const val UNAVAILABLE = 503
private const val DAILY = "memos/daily"
private val LONG_AGO = Instant.parse("2026-02-01T00:00:00Z")
private val HERE = dailyText("a") + "slept well\n"
private val HERE_LATER = dailyText("a") + "slept well, woke up early\n"
private val ON_THE_PHONE = dailyText("a") + "slept badly\n"

/** Questions of a sync and their two answers. "desktop" and "phone" are two devices with one server. */
class ConflictScenarioTest {
  @Test
  fun `when one memo is in conflict then the changes of two others arrive with the same sync`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "one"), memo("memos/2", "two"), memo("memos/3", "three"))
      val (desktop, phone) = server.twoDevices()
      phone.memos.updateMemo("memos/1", "one, phone")
      phone.syncedMemos()
      desktop.memos.updateMemo("memos/1", "one, desktop")
      desktop.memos.updateMemo("memos/2", "two, desktop")
      desktop.memos.deleteMemo("memos/3")

      assertEquals(listOf("memos/1"), desktop.questions().map { it.operation.memoName })

      assertEquals(mapOf("memos/1" to "one, phone", "memos/2" to "two, desktop"), server.memos.textsByName())
      assertEquals(listOf("one, desktop"), desktop.queue.getAllOperations().map { it.content })
      assertEquals(setOf("one, desktop", "two, desktop"), desktop.memos.cachedMemos().texts())
    }

  @Test
  fun `when a day is in conflict then its marks wait and the marks of another day arrive`() =
    runTest {
      val (server, desktop, _) = dayChangedOnBothDevices()
      desktop.mark("b")
      desktop.mark("d", NEXT_DAY)

      assertEquals(listOf(DAILY), desktop.questions().map { it.operation.memoName })

      assertEquals(setOf(ON_THE_PHONE, dailyText("d", NEXT_DAY)), server.memos.texts())
      assertEquals(setOf(HERE + "#habits/b\n", dailyText("d", NEXT_DAY)), desktop.memos.cachedMemos().texts())
    }

  @Test
  fun `when only a waiting edit makes the memo of a question daily then the marks of that day wait too`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val (desktop, phone) = server.twoDevices()
      phone.memos.updateMemo("memos/1", "from the phone")
      phone.syncedMemos()
      desktop.memos.updateMemo("memos/1", "edited")
      desktop.memos.updateMemo("memos/1", dailyText("a"))
      desktop.mark("b")
      server.triedWrites.clear()

      assertEquals(listOf("edited"), desktop.questions().map { it.localMemo?.content })

      assertEquals(emptyList(), server.triedWrites)
      assertEquals(listOf("ab"), desktop.memos.cachedMemos().marks())
    }

  @Test
  fun `when the other device moved a memo whose delete is held to another day then the marks of that day wait too`() =
    runTest {
      val changed = memo("memos/1", dailyText("a"))
      val moved = memo("memos/2", dailyText("b")).copy(createTime = SERVER_TIME + 1.minutes)
      val server = FakeMemosServer(changed, moved)
      val (desktop, phone) = server.twoDevices()
      desktop.memos.deleteMemo(changed.name)
      desktop.memos.deleteMemo(moved.name)
      desktop.mark("c", NEXT_DAY)
      phone.memos.updateMemo(changed.name, dailyText("a") + "slept badly\n")
      phone.memos.updateMemo(moved.name, dailyText("b", NEXT_DAY))
      phone.syncedMemos()
      server.triedWrites.clear()

      val aboutChanged = desktop.questions()

      assertEquals(listOf(changed.name), aboutChanged.map { it.operation.memoName })
      assertEquals(emptyList(), server.triedWrites)
      assertEquals(listOf("c"), desktop.memos.cachedMemos().marks())
      val aboutMoved = assertIs<SyncResult.Success>(desktop.keepLocal(aboutChanged)).conflicts
      assertEquals(listOf(moved.name), aboutMoved.map { it.operation.memoName })
      assertEquals(listOf(dailyText("c", NEXT_DAY)), desktop.keepLocal(aboutMoved).settledMemos().map { it.content })
      assertEquals(listOf(dailyText("c", NEXT_DAY)), server.memos.map { it.content })
      assertEquals(emptyList(), desktop.queue.getAllOperations())
    }

  @Test
  fun `when a delete of today is taken back by an edit of tomorrow then a question about today holds neither the edit nor its day`() =
    runTest {
      val x = memo("memos/x", dailyText("a", NEXT_DAY))
      val asked = memo("memos/y", dailyText("c")).copy(createTime = SERVER_TIME + 1.minutes)
      val server = FakeMemosServer(x, asked)
      val (desktop, phone) = server.twoDevices()
      phone.memos.updateMemo(x.name, dailyText("a"))
      phone.syncedMemos()
      desktop.syncedMemos()
      phone.memos.updateMemo(x.name, x.content)
      phone.memos.updateMemo(asked.name, dailyText("c") + "from the phone\n")
      phone.syncedMemos()
      desktop.memos.updateMemo(asked.name, dailyText("c") + "slept well\n")
      desktop.memos.deleteMemo(x.name)
      desktop.memos.updateMemo(x, x.content + "slept well\n")
      desktop.mark("d", NEXT_DAY)

      assertEquals(listOf<String?>(asked.name), desktop.questions().map { it.operation.memoName })

      val expected = mapOf(x.name to x.content + "slept well\n#habits/d\n", asked.name to dailyText("c") + "from the phone\n")
      assertEquals(expected, server.memos.textsByName())
      assertEquals(listOf<String?>(asked.name), desktop.queue.getAllOperations().map { it.memoName })
    }

  // ========== Changes made on top of held marks ==========

  @Test
  fun `when a deleted day is in conflict and was started anew then the edit of the new card waits with its marks`() =
    runTest {
      val (server, desktop) = deletedDayStartedAnew()
      val card = desktop.memos.cachedMemos().single()
      desktop.memos.updateMemo(card.name, dailyText("c") + "slept well\n")
      server.triedWrites.clear()

      val question = desktop.questions().single()

      val (delete, marks, update) = desktop.queue.getAllOperations()
      assertEquals(DAILY to setOf(delete.id), question.operation.memoName to question.operationIds)
      assertEquals(listOf(SyncOperationType.MARKS, SyncOperationType.UPDATE), listOf(marks.type, update.type))
      assertEquals(emptyList(), server.triedWrites)

      val expected = mapOf(card.name to dailyText("c") + "slept well\n")
      assertEquals(expected, desktop.keepLocal(listOf(question)).settledMemos().textsByName())
      assertEquals(expected, server.memos.textsByName())
      assertEquals(emptyList(), desktop.queue.getAllOperations())
    }

  @Test
  fun `when a deleted day is in conflict, was started anew and deleted again then after Keep local no memo of the day is left`() =
    runTest {
      val (server, desktop) = deletedDayStartedAnew()
      desktop.memos.deleteMemo(
        desktop.memos
          .cachedMemos()
          .single()
          .name,
      )

      assertEquals(emptyList(), desktop.keepLocal(desktop.questions()).settledMemos())

      assertEquals(emptyList(), server.memos.toList())
      assertEquals(emptyList(), desktop.queue.getAllOperations())
      assertEquals(emptyList(), desktop.syncedMemos())
    }

  @Test
  fun `when Keep server keeps a deleted day that was started anew then the marks go to it and the edit of the new card asks`() =
    runTest {
      val (server, desktop) = deletedDayStartedAnew()
      val card = desktop.memos.cachedMemos().single()
      val edited = dailyText("c") + "slept well\n"
      desktop.memos.updateMemo(card.name, edited)

      val result = assertIs<SyncResult.Success>(desktop.keepServer(desktop.questions()))

      assertEquals(mapOf(DAILY to ON_THE_PHONE + "#habits/c\n"), server.memos.textsByName())
      assertEquals(listOf(card.name to null), result.conflicts.map { it.operation.memoName to it.serverMemo })
      assertEquals(listOf(edited), result.conflicts.map { it.localMemo?.content })
      assertEquals(listOf(edited), desktop.queue.getAllOperations().map { it.content })
    }

  @Test
  fun `when a day is written by hand after a mark that waits behind a question was cleared then the new memo keeps its mark`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("b"))
      val (desktop, phone) = server.twoDevices()
      phone.memos.updateMemo(DAILY, ON_THE_PHONE)
      phone.syncedMemos()
      desktop.memos.updateMemo(DAILY, dailyText("b") + "slept well\n")
      desktop.unmark("b")
      val anew = desktop.memos.createMemo(dailyText("b"))

      desktop.keepServer(desktop.questions()).settledMemos()

      assertEquals(dailyText("b"), server.memos.textsByName()[anew.name])
      assertEquals(emptyList(), desktop.queue.getAllOperations())
    }

  @Test
  fun `when a day is written anew after its marked memo was deleted behind a question then the new memo keeps its mark`() =
    runTest {
      val x = memo("memos/x", dailyText("a"))
      val asked = memo("memos/y", dailyText("c")).copy(createTime = SERVER_TIME + 1.minutes)
      val server = FakeMemosServer(x, asked)
      val (desktop, phone) = server.twoDevices()
      phone.memos.updateMemo(asked.name, dailyText("c") + "from the phone\n")
      phone.syncedMemos()
      desktop.mark("b")
      desktop.memos.updateMemo(asked.name, dailyText("c") + "slept well\n")
      desktop.memos.deleteMemo(x.name)
      val anew = desktop.memos.createMemo(dailyText("b"))
      val question = desktop.questions().single()
      assertEquals(asked.name, question.operation.memoName)

      val expected = mapOf(asked.name to dailyText("c") + "from the phone\n", anew.name to dailyText("b"))
      assertEquals(expected, desktop.keepServer(listOf(question)).settledMemos().textsByName())

      assertEquals(expected, server.memos.textsByName())
      assertEquals(emptyList(), desktop.queue.getAllOperations())
    }

  private suspend fun deletedDayStartedAnew(): Pair<FakeMemosServer, SyncDevice> {
    val server = FakeMemosServer(dailyMemo("a"))
    val (desktop, phone) = server.twoDevices()
    phone.memos.updateMemo(DAILY, ON_THE_PHONE)
    phone.syncedMemos()
    desktop.memos.deleteMemo(DAILY)
    desktop.mark("c")
    return server to desktop
  }

  // ========== Keep local ==========

  @Test
  fun `when an edit is behind the question then Keep local sends both and asks nothing more`() =
    assertAfterKeepLocal(expected = HERE_LATER, writes = listOf("UPDATE", "UPDATE")) { memos.updateMemo(DAILY, HERE_LATER) }

  @Test
  fun `when a delete is behind the question then Keep local sends both and asks nothing more`() =
    assertAfterKeepLocal(expected = null, writes = listOf("UPDATE", "DELETE")) { memos.deleteMemo(DAILY) }

  @Test
  fun `when a delete that an edit takes back is behind the question then Keep local sends both edits`() =
    assertAfterKeepLocal(expected = HERE_LATER, writes = listOf("UPDATE", "UPDATE")) { deleteDayAndTakeItBack() }

  @Test
  fun `when a sync has removed the delete that an edit takes back then Keep local to a new question sends both edits`() =
    assertAfterKeepLocal(expected = HERE_LATER, writes = listOf("UPDATE", "UPDATE")) { takeDeleteBackAndSync() }

  @Test
  fun `when marks are behind the question then Keep local sends both and asks nothing more`() =
    assertAfterKeepLocal(expected = HERE + "#habits/b\n", writes = listOf("UPDATE", "UPDATE")) { mark("b") }

  private fun assertAfterKeepLocal(
    expected: String?,
    writes: List<String>,
    later: suspend SyncDevice.() -> Unit,
  ) = runTest {
    val (server, desktop, _) = dayChangedOnBothDevices()
    desktop.later()
    val questions = desktop.questions()
    server.acceptedWrites.clear()

    val result = desktop.keepLocal(questions).settledMemos()

    assertEquals(listOfNotNull(expected), result.map { it.content })
    assertEquals(listOfNotNull(expected), server.memos.map { it.content })
    assertEquals(writes, server.acceptedWrites.kinds())
    assertEquals(emptyList(), desktop.queue.getAllOperations())
  }

  @Test
  fun `when the memo is missing then Keep local makes one memo with a new name and the old date that has the later changes`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a").copy(createTime = LONG_AGO))
      val device = SyncDevice(server)
      device.syncedMemos()
      server.memos.clear()
      device.memos.updateMemo(DAILY, HERE)
      device.memos.updateMemo(DAILY, HERE_LATER)
      device.mark("b")
      val questions = device.questions()
      val expected = listOf(HERE_LATER + "#habits/b\n" to LONG_AGO)
      assertEquals(expected, device.memos.cachedMemos().textsAndDates())
      server.listFailure = { RuntimeException("offline") }

      val failed = assertIs<SyncResult.Error>(device.keepLocal(questions))

      assertEquals(expected, failed.memos?.textsAndDates())
      assertNotEquals(DAILY, failed.memos?.single()?.name)
      assertEquals(failed.memos, device.memos.cachedMemos())
      val restarted = device.restarted()
      assertEquals(failed.memos, restarted.memos.cachedMemos())

      server.listFailure = { null }
      assertEquals(expected, restarted.syncedMemos().textsAndDates())
      assertEquals(expected, server.memos.textsAndDates())
      assertEquals(failed.memos?.map { it.name }, server.memos.map { it.name })
      assertEquals(emptyList(), restarted.queue.getAllOperations())
    }

  @Test
  fun `when marks behind the question emptied the card then Keep local sends the old date and leaves no memo`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a").copy(createTime = LONG_AGO))
      val device = SyncDevice(server)
      device.syncedMemos()
      server.memos.clear()
      device.memos.updateMemo(DAILY, dailyText("ab"))
      device.unmark("a")
      device.unmark("b")
      assertEquals(emptyList(), device.memos.cachedMemos())
      val questions = device.questions()
      assertEquals(listOf(dailyText("ab")), questions.map { it.localMemo?.content })
      server.listFailure = { RuntimeException("offline") }

      assertEquals(emptyList(), assertIs<SyncResult.Error>(device.keepLocal(questions)).memos)

      val create = device.queue.getAllOperations().first()
      assertEquals(SyncOperationType.CREATE to LONG_AGO, create.type to create.createdAt)
      server.listFailure = { null }
      var created: Memo? = null
      server.beforeCreateReturns = { created = server.memos.single() }
      assertEquals(emptyList(), device.syncedMemos())
      assertEquals(dailyText("ab") to LONG_AGO, created?.content to created?.createTime)
      assertEquals(emptyList(), server.memos.toList())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  // ========== The screen still has the old name after Keep local ==========

  @Test
  fun `when the card of a missing memo is deleted during the list request behind Keep local then the memo is gone in the end`() =
    runTest {
      val (server, device, questions) = questionAboutAMissingMemo()
      val card = device.memos.cachedMemos().single()
      var shownName = ""
      var deletedName = ""
      server.beforeListReturns = {
        shownName =
          device.memos
            .cachedMemos()
            .single()
            .name
        deletedName = device.memos.deleteMemo(card)
      }

      assertEquals(emptyList(), device.keepLocal(questions).settledMemos())

      assertNotEquals(card.name, shownName)
      assertEquals(shownName, deletedName)

      assertEquals(emptyList(), device.syncedMemos())
      assertEquals(emptyList(), server.memos.toList())
      assertEquals(emptyList(), device.cache.readMemos())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when the card of a missing memo is edited during the list request behind Keep local then there is one memo with the last text`() =
    runTest {
      val (server, device, questions) = questionAboutAMissingMemo()
      val card = device.memos.cachedMemos().single()
      server.beforeListReturns = { device.memos.updateMemo(card, "last text") }

      assertEquals(listOf("last text" to LONG_AGO), device.keepLocal(questions).settledMemos().textsAndDates())

      assertEquals(listOf("last text" to LONG_AGO), server.memos.textsAndDates())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when an editor stays open while its memo gets a new name twice then saving it changes the one memo and asks nothing`() =
    runTest {
      val (server, device, questions) = questionAboutAMissingMemo()
      device.keepLocal(questions).settledMemos()
      server.memos.clear()
      val second = device.memos.cachedMemos().single()
      device.memos.updateMemo(second, "edited, second name")
      device.keepLocal(device.questions()).settledMemos()
      val third = device.memos.cachedMemos().single()
      assertNotEquals(second.name, third.name)

      device.memos.updateMemo(third.copy(name = "memos/1"), "last text")

      assertEquals(mapOf(third.name to "last text"), device.syncedMemos().textsByName())
      assertEquals(mapOf(third.name to "last text"), server.memos.textsByName())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when an answered question about a missing memo comes back from an earlier sync then a second answer changes nothing`() =
    runTest {
      ConflictChoice.entries.forEach { choice ->
        val (server, device, questions) = questionAboutAMissingMemo()
        server.listFailure = { RuntimeException("offline") }
        assertIs<SyncResult.Error>(device.keepLocal(questions))
        val answered = device.queue.getAllOperations()
        assertEquals(listOf(SyncOperationType.CREATE, SyncOperationType.UPDATE), answered.map { it.type })

        assertIs<SyncResult.Error>(device.engine.resolveConflicts(questions, choice))

        assertEquals(answered, device.queue.getAllOperations(), choice.name)
        server.listFailure = { null }
        assertEquals(listOf("edited again" to LONG_AGO), device.syncedMemos().textsAndDates(), choice.name)
        assertEquals(listOf("edited again" to LONG_AGO), server.memos.textsAndDates(), choice.name)
      }
    }

  private suspend fun questionAboutAMissingMemo(): Triple<FakeMemosServer, SyncDevice, List<SyncConflict>> {
    val server = FakeMemosServer(memo("memos/1", "note").copy(createTime = LONG_AGO))
    val device = SyncDevice(server)
    device.syncedMemos()
    server.memos.clear()
    device.memos.updateMemo("memos/1", "edited")
    device.memos.updateMemo("memos/1", "edited again")
    return Triple(server, device, device.questions())
  }

  // ========== Keep server ==========

  @Test
  fun `when an edit is behind the question then Keep server drops both`() =
    assertAfterKeepServer(expected = ON_THE_PHONE) { memos.updateMemo(DAILY, HERE_LATER) }

  @Test
  fun `when a delete is behind the question then Keep server drops both`() =
    assertAfterKeepServer(expected = ON_THE_PHONE) { memos.deleteMemo(DAILY) }

  @Test
  fun `when a delete that an edit takes back is behind the question then Keep server drops them all`() =
    assertAfterKeepServer(expected = ON_THE_PHONE) { deleteDayAndTakeItBack() }

  @Test
  fun `when a sync has removed the delete that an edit takes back then Keep server to a new question drops both edits`() =
    assertAfterKeepServer(expected = ON_THE_PHONE) { takeDeleteBackAndSync() }

  private suspend fun SyncDevice.deleteDayAndTakeItBack() {
    val opened = memos.cachedMemos().single()
    memos.deleteMemo(opened)
    memos.updateMemo(opened, HERE_LATER)
  }

  /** The first question still has the ID of the delete, the next one has not. */
  private suspend fun SyncDevice.takeDeleteBackAndSync() {
    deleteDayAndTakeItBack()
    assertEquals(listOf(3, 2), listOf(questions(), questions()).map { it.single().operationIds.size })
  }

  @Test
  fun `when a delete of an open question is taken back and a sync runs before the answer then both answers count for that question`() =
    runTest {
      listOf(ConflictChoice.KEEP_LOCAL, ConflictChoice.KEEP_SERVER).forEach { choice ->
        val (server, desktop, _) = dayChangedOnBothDevices()
        val opened = desktop.memos.cachedMemos().single()
        desktop.memos.deleteMemo(opened)
        val questions = desktop.questions()
        assertEquals(2, questions.single().operationIds.size)
        desktop.memos.updateMemo(opened, HERE_LATER)
        desktop.questions()

        val result = assertIs<SyncResult.Success>(desktop.engine.resolveConflicts(questions, choice))

        val isLocal = choice == ConflictChoice.KEEP_LOCAL
        assertEquals(if (isLocal) emptyList() else listOf<String?>(HERE_LATER), result.conflicts.map { it.localMemo?.content })
        assertEquals(listOf(if (isLocal) HERE_LATER else ON_THE_PHONE), server.memos.map { it.content })
        assertEquals(if (isLocal) emptyList() else listOf<String?>(HERE_LATER), desktop.queue.getAllOperations().map { it.content })
      }
    }

  @Test
  fun `when marks are behind the question then after Keep server they are on the server version`() =
    assertAfterKeepServer(expected = ON_THE_PHONE + "#habits/b\n") { mark("b") }

  private fun assertAfterKeepServer(
    expected: String,
    later: suspend SyncDevice.() -> Unit,
  ) = runTest {
    val (server, desktop, _) = dayChangedOnBothDevices()
    desktop.later()

    val result = desktop.keepServer(desktop.questions()).settledMemos()

    assertEquals(listOf(expected), result.map { it.content })
    assertEquals(listOf(expected), server.memos.map { it.content })
    assertEquals(emptyList(), desktop.queue.getAllOperations())
  }

  @Test
  fun `when the memo is missing then after Keep server its card is gone at once although the list cannot be read`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      server.memos.clear()
      device.memos.updateMemo("memos/1", "edited")
      device.memos.updateMemo("memos/1", "edited again")
      val questions = device.questions()
      server.listFailure = { RuntimeException("offline") }

      val result = assertIs<SyncResult.Error>(device.keepServer(questions))

      assertEquals(emptyList(), result.memos)
      assertEquals(emptyList(), device.memos.cachedMemos())
      assertEquals(emptyList(), device.cache.readMemos())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a missing memo was edited after the question then Keep server asks about that edit and Keep local has the old date`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note").copy(createTime = LONG_AGO))
      val device = SyncDevice(server)
      device.syncedMemos()
      server.memos.clear()
      device.memos.updateMemo("memos/1", "edited")
      val firstQuestions = device.questions()
      device.memos.updateMemo("memos/1", "edited again")
      server.listFailure = { RuntimeException("offline") }
      assertIs<SyncResult.Error>(device.keepServer(firstQuestions))
      server.listFailure = { null }
      assertEquals(listOf("edited again"), device.queue.getAllOperations().map { it.content })

      val questions = device.questions()
      assertEquals(listOf("edited again" to LONG_AGO), questions.map { it.localMemo?.content to it.localMemo?.createTime })

      assertEquals(listOf("edited again" to LONG_AGO), device.keepLocal(questions).settledMemos().textsAndDates())
      assertEquals(listOf("edited again" to LONG_AGO), server.memos.textsAndDates())
    }

  // ========== The answer is stored before the list is read ==========

  @Test
  fun `when the list cannot be read after Keep local then a plain sync goes on from the answer`() =
    runTest {
      val (server, desktop, _) = dayChangedOnBothDevices()
      val questions = desktop.questions()
      server.listFailure = { RuntimeException("offline") }
      assertIs<SyncResult.Error>(desktop.keepLocal(questions))
      server.listFailure = { null }

      assertEquals(setOf(HERE), desktop.syncedMemos().texts())
      assertEquals(setOf(HERE), server.memos.texts())
    }

  @Test
  fun `when the other device changes the memo after Keep local was stored then the next sync asks again`() =
    runTest {
      val (server, desktop, phone) = dayChangedOnBothDevices()
      val questions = desktop.questions()
      server.listFailure = { RuntimeException("offline") }
      assertIs<SyncResult.Error>(desktop.keepLocal(questions))
      server.listFailure = { null }
      val changedAgain = ON_THE_PHONE + "and not long\n"
      phone.memos.updateMemo(DAILY, changedAgain)
      phone.syncedMemos()

      assertEquals(listOf(HERE to changedAgain), desktop.questions().map { it.localMemo?.content to it.serverMemo?.content })
      assertEquals(setOf(changedAgain), server.memos.texts())
    }

  @Test
  fun `when the server gets the same text between the question and Keep local then no rejected operation is left`() =
    assertNoRejectedOperationIsLeft { keepLocal(it) }

  @Test
  fun `when the server gets the same text between the question and Keep server then no rejected operation is left`() =
    assertNoRejectedOperationIsLeft { keepServer(it) }

  private fun assertNoRejectedOperationIsLeft(answer: suspend SyncDevice.(List<SyncConflict>) -> SyncResult) =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val (desktop, phone) = server.twoDevices()
      desktop.memos.updateMemo("memos/1", "rejected")
      server.writeFailure = { MemosHttpException(BAD_REQUEST) }
      assertIs<SyncResult.Error>(desktop.engine.performSync())
      server.writeFailure = { null }
      assertEquals(setOf("note"), desktop.syncedMemos().texts())
      phone.memos.updateMemo("memos/1", "from the phone")
      phone.syncedMemos()
      desktop.memos.updateMemo("memos/1", "the same text")
      val questions = desktop.questions()
      phone.memos.updateMemo("memos/1", "the same text")
      phone.syncedMemos()

      assertEquals(setOf("the same text"), desktop.answer(questions).settledMemos().texts())

      assertEquals(emptyList(), desktop.queue.getAllOperations())
    }

  // ========== A question and a failure ==========

  @Test
  fun `when one memo is in conflict and another fails then the error has the question`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "one"), memo("memos/2", "two"))
      val (desktop, phone) = server.twoDevices()
      phone.memos.updateMemo("memos/1", "one, phone")
      phone.syncedMemos()
      desktop.memos.updateMemo("memos/1", "one, desktop")
      desktop.memos.updateMemo("memos/2", "two, desktop")
      server.writeFailure = { MemosHttpException(UNAVAILABLE) }

      val result = assertIs<SyncResult.Error>(desktop.engine.performSync())

      assertEquals(UNAVAILABLE, assertIs<MemosHttpException>(result.exception).statusCode)
      assertEquals(listOf("one, phone"), result.conflicts?.map { it.serverMemo?.content })
      assertEquals(setOf("one, desktop", "two, desktop"), result.memos?.texts())
    }

  @Test
  fun `when the other device deletes a memo between the list and the PATCH then the sync fails and the next one asks`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "edited")
      server.beforeListReturns = { server.memos.clear() }

      assertIs<SyncResult.Error>(device.engine.performSync())
      assertEquals(listOf(SyncOperationStatus.PENDING), device.queue.getAllOperations().map { it.status })
      assertEquals(1, server.triedWrites.size)

      assertEquals(listOf("edited" to null), device.questions().map { it.localMemo?.content to it.serverMemo })
    }

  @Test
  fun `when the other device deletes a day between the list and the PATCH then the next sync makes a new memo with the marks`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.mark("b")
      server.beforeListReturns = { server.memos.clear() }

      assertIs<SyncResult.Error>(device.engine.performSync())
      assertEquals(listOf(SyncOperationStatus.PENDING), device.queue.getAllOperations().map { it.status })

      assertEquals(listOf("b"), device.syncedMemos().marks())
      assertEquals(listOf("b"), server.memos.marks())
    }

  @Test
  fun `when a PATCH gets a 404 that does not name the memo then the operation is rejected`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "edited")
      server.writeFailure = { MemosHttpException(NOT_FOUND) }

      assertIs<SyncResult.Error>(device.engine.performSync())

      assertEquals(listOf(SyncOperationStatus.FAILED), device.queue.getAllOperations().map { it.status })
    }

  private suspend fun dayChangedOnBothDevices(): Triple<FakeMemosServer, SyncDevice, SyncDevice> {
    val server = FakeMemosServer(dailyMemo("a"))
    val (desktop, phone) = server.twoDevices()
    phone.memos.updateMemo(DAILY, ON_THE_PHONE)
    phone.syncedMemos()
    desktop.memos.updateMemo(DAILY, HERE)
    return Triple(server, desktop, phone)
  }

  private fun List<Memo>.textsAndDates(): List<Pair<String, Instant?>> = map { it.content to it.createTime }
}
