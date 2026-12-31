package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.habits.domain.model.SaveConfigMemoResult
import space.be1ski.vibits.feature.habits.domain.usecase.SaveHabitsConfigMemoUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

private const val UNAVAILABLE = 503

/** Edits and deletes of memos on two devices, "desktop" and "phone", with one server. */
class TextChangeScenarioTest {
  @Test
  fun `when a load brings a change of the other device under an open editor then saving asks`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val (desktop, phone) = server.twoDevices()
      phone.memos.updateMemo("memos/1", "from the phone")
      phone.syncedMemos()
      desktop.syncedMemos()
      desktop.memos.updateMemo(memo("memos/1", "note"), "from the desktop")

      val question = desktop.questions().single()

      assertEquals("from the desktop" to "from the phone", question.localMemo?.content to question.serverMemo?.content)
      assertEquals(setOf("from the phone"), server.memos.texts())
    }

  @Test
  fun `when nobody else changed the memo under an open editor then saving does not ask`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val (desktop, _) = server.twoDevices()
      desktop.syncedMemos()
      desktop.memos.updateMemo(memo("memos/1", "note"), "from the desktop")

      assertEquals(setOf("from the desktop"), desktop.syncedMemos().texts())
      assertEquals(setOf("from the desktop"), server.memos.texts())
    }

  @Test
  fun `when two devices edit the same habit settings from the same old text then the second one asks`() =
    runTest {
      val settings = memo("memos/settings", "#habits/config\n\nRun | #habits/run\n").copy(createTime = Clock.System.now())
      val server = FakeMemosServer(settings)
      val (desktop, phone) = server.twoDevices()
      val withSwim = settings.content + "Swim | #habits/swim\n"
      val withRead = settings.content + "Read | #habits/read\n"
      assertIs<SaveConfigMemoResult.Updated>(SaveHabitsConfigMemoUseCase(phone.memos)(withSwim, settings))
      phone.syncedMemos()
      assertIs<SaveConfigMemoResult.Updated>(SaveHabitsConfigMemoUseCase(desktop.memos)(withRead, settings))

      val question = desktop.questions().single()

      assertEquals(withRead to withSwim, question.localMemo?.content to question.serverMemo?.content)
      assertEquals(setOf(withSwim), server.memos.texts())
    }

  @Test
  fun `when a load replaced the settings of today under the open settings by others then saving asks and leaves the others alone`() =
    runTest {
      val settings = memo("memos/settings", "#habits/config\n\nRun | #habits/run\n").copy(createTime = Clock.System.now())
      val server = FakeMemosServer(settings)
      val (desktop, phone) = server.twoDevices()
      phone.memos.deleteMemo(settings.name)
      phone.memos.createMemo("#habits/config\n\nSwim | #habits/swim\n")
      phone.syncedMemos()
      desktop.syncedMemos()
      val withRead = settings.content + "Read | #habits/read\n"
      assertIs<SaveConfigMemoResult.Updated>(SaveHabitsConfigMemoUseCase(desktop.memos)(withRead, settings))

      val question = desktop.questions().single()

      assertEquals(listOf(settings.name, withRead, null), question.localMemo.let { listOf(it?.name, it?.content, question.serverMemo) })
      assertEquals(setOf("#habits/config\n\nSwim | #habits/swim\n"), server.memos.texts())
    }

  @Test
  fun `when a load brings a newer list under the open settings then saving asks and leaves that list on the server`() =
    runTest {
      val settings = memo("memos/settings", "#habits/config\n\nRun | #habits/run\n").copy(createTime = Clock.System.now())
      val server = FakeMemosServer(settings)
      val (desktop, phone) = server.twoDevices()
      val withSwim = settings.content + "Swim | #habits/swim\n"
      val withRead = settings.content + "Read | #habits/read\n"
      phone.memos.updateMemo(settings.name, withSwim)
      phone.syncedMemos()
      desktop.syncedMemos()
      assertIs<SaveConfigMemoResult.Updated>(SaveHabitsConfigMemoUseCase(desktop.memos)(withRead, settings))

      val question = desktop.questions().single()

      assertEquals(withRead to withSwim, question.localMemo?.content to question.serverMemo?.content)
      assertEquals(setOf(withSwim), server.memos.texts())
    }

  @Test
  fun `when a load brings the first settings of today under the open settings then saving asks and leaves them on the server`() =
    runTest {
      val server = FakeMemosServer()
      val (desktop, phone) = server.twoDevices()
      val ofThePhone = phone.memos.createMemo("#habits/config\n\nSwim | #habits/swim\n")
      phone.syncedMemos()
      desktop.syncedMemos()
      val withRead = "#habits/config\n\nRead | #habits/read\n"
      assertIs<SaveConfigMemoResult.Updated>(SaveHabitsConfigMemoUseCase(desktop.memos)(withRead, openedMemo = null))

      val question = desktop.questions().single()

      assertEquals(withRead to ofThePhone.content, question.localMemo?.content to question.serverMemo?.content)
      assertEquals(setOf(ofThePhone.content), server.memos.texts())
    }

  @Test
  fun `when a load brings no change under the open settings then saving does not ask`() =
    runTest {
      val settings = memo("memos/settings", "#habits/config\n\nRun | #habits/run\n").copy(createTime = Clock.System.now())
      val server = FakeMemosServer(settings)
      val (desktop, _) = server.twoDevices()
      desktop.syncedMemos()
      val withRead = settings.content + "Read | #habits/read\n"
      SaveHabitsConfigMemoUseCase(desktop.memos)(withRead, settings)

      assertEquals(setOf(withRead), desktop.syncedMemos().texts())
      assertEquals(setOf(withRead), server.memos.texts())
    }

  @Test
  fun `when the settings are saved and opened anew and saved again before a sync then nothing is asked and the last list wins`() =
    runTest {
      val settings = memo("memos/settings", "#habits/config\n\nRun | #habits/run\n").copy(createTime = Clock.System.now())
      val server = FakeMemosServer(settings)
      val device = SyncDevice(server)
      device.syncedMemos()
      val saveSettings = SaveHabitsConfigMemoUseCase(device.memos)
      val withSwim = settings.content + "Swim | #habits/swim\n"
      val withRead = settings.content + "Read | #habits/read\n"
      assertIs<SaveConfigMemoResult.Updated>(saveSettings(withSwim, device.memos.cachedMemos().single()))
      val openedAnew = device.memos.cachedMemos().single()
      assertEquals(withSwim, openedAnew.content)
      saveSettings(withRead, openedAnew)

      assertEquals(setOf(withRead), device.syncedMemos().texts())
      assertEquals(setOf(withRead), server.memos.texts())
    }

  @Test
  fun `when the opened settings of yesterday are gone and the other device made some today then saving makes a new memo`() =
    runTest {
      val yesterday = Clock.System.now() - 1.days
      val settings = memo("memos/settings", "#habits/config\n\nRun | #habits/run\n").copy(createTime = yesterday)
      val server = FakeMemosServer(settings)
      val (desktop, phone) = server.twoDevices()
      phone.memos.deleteMemo(settings.name)
      val ofThePhone = phone.memos.createMemo("#habits/config\n\nSwim | #habits/swim\n")
      phone.syncedMemos()
      desktop.syncedMemos()
      val withRead = settings.content + "Read | #habits/read\n"
      assertIs<SaveConfigMemoResult.Created>(SaveHabitsConfigMemoUseCase(desktop.memos)(withRead, settings))

      assertEquals(setOf(ofThePhone.content, withRead), desktop.syncedMemos().texts())
      assertEquals(ofThePhone.content, server.memos.textsByName()[ofThePhone.name])
    }

  // ========== A load removes the memo under its open editor ==========

  @Test
  fun `when a load removed a memo under its open editor then saving shows it with its date and Keep local after a restart keeps that`() =
    assertDateIsKept(beforeSaving = {})

  @Test
  fun `when a memo that a load removed is deleted here and then saved from its open editor then it has its date all the same`() =
    assertDateIsKept(beforeSaving = { memos.deleteMemo(it) })

  private fun assertDateIsKept(beforeSaving: suspend SyncDevice.(Memo) -> Unit) =
    runTest {
      val longAgo = Instant.parse("2026-02-01T00:00:00Z")
      val opened = memo("memos/1", "note").copy(createTime = longAgo)
      val server = FakeMemosServer(opened)
      val device = SyncDevice(server)
      device.syncedMemos()
      server.memos.clear()
      assertEquals(emptyList(), device.syncedMemos())
      device.beforeSaving(opened)

      val saved = device.memos.updateMemo(opened, "edited")

      assertEquals("edited" to longAgo, saved.content to saved.createTime)
      assertEquals(listOf(saved), device.memos.cachedMemos())
      assertEquals(listOf("edited" to null), device.questions().map { it.localMemo?.content to it.serverMemo })
      val restarted = device.restarted()
      val result = restarted.keepLocal(restarted.questions()).settledMemos()
      assertEquals(listOf("edited" to longAgo), result.map { it.content to it.createTime })
      assertEquals(listOf("edited" to longAgo), server.memos.map { it.content to it.createTime })
      assertEquals(emptyList(), restarted.queue.getAllOperations())
    }

  // ========== Deletes ==========

  @Test
  fun `when a memo changed on the other device is deleted then the sync asks`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val (desktop, phone) = server.twoDevices()

      val question = desktop.deleteAfterAChangeOn(phone).single()

      assertEquals(null to "from the phone", question.localMemo to question.serverMemo?.content)
      assertEquals(setOf("from the phone"), server.memos.texts())
    }

  @Test
  fun `when Keep local answers a question about a delete then the memo is deleted`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val (desktop, phone) = server.twoDevices()

      val result = desktop.keepLocal(desktop.deleteAfterAChangeOn(phone)).settledMemos()

      assertEquals(emptyList(), result)
      assertEquals(emptyList(), server.memos.toList())
      assertEquals(emptyList(), desktop.queue.getAllOperations())
    }

  @Test
  fun `when Keep server answers a question about a delete then the text of the other device is back`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val (desktop, phone) = server.twoDevices()

      val result = desktop.keepServer(desktop.deleteAfterAChangeOn(phone)).settledMemos()

      assertEquals(setOf("from the phone"), result.texts())
      assertEquals(setOf("from the phone"), server.memos.texts())
      assertEquals(emptyList(), desktop.queue.getAllOperations())
    }

  private suspend fun SyncDevice.deleteAfterAChangeOn(phone: SyncDevice) =
    run {
      phone.memos.updateMemo("memos/1", "from the phone")
      phone.syncedMemos()
      memos.deleteMemo("memos/1")
      questions()
    }

  @Test
  fun `when a load brings a mark while the editor of the day is open then deleting the day asks`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val (desktop, phone) = server.twoDevices()
      phone.mark("b")
      phone.syncedMemos()
      desktop.syncedMemos()
      desktop.memos.deleteMemo(dailyMemo("a"))

      assertEquals(listOf(dailyText("ab")), desktop.questions().map { it.serverMemo?.content })
      assertEquals(listOf("ab"), server.memos.marks())
    }

  @Test
  fun `when a memo was changed and archived on the other device then deleting it sends nothing`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val (desktop, _) = server.twoDevices()
      server.memos.clear()
      server.archived += memo("memos/1", "from the phone")
      desktop.memos.deleteMemo("memos/1")

      assertEquals(emptyList(), desktop.syncedMemos())

      assertEquals(emptyList(), server.triedWrites)
      assertEquals(listOf("from the phone"), server.archived.map { it.content })
      assertEquals(emptyList(), desktop.queue.getAllOperations())
      assertEquals(emptyList(), desktop.cache.readMemos())
    }

  // ========== The answer to a text change is lost ==========

  @Test
  fun `when the answer to an UPDATE is lost then the next sync asks nothing and tries no write`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "first edit")
      device.loseAnswerAndEndSync(server)

      assertEquals(setOf("first edit"), device.syncedMemos().texts())

      assertEquals(emptyList(), server.triedWrites)
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when an UPDATE got no answer and the memo is edited after that sync then the last text arrives without a question`() =
    LostAnswer.entries.forEach { assertLastTextArrives(LostChange.UPDATE, editedDuringRequest = false, it) }

  @Test
  fun `when an UPDATE got no answer and the memo was edited during the request then the last text arrives without a question`() =
    LostAnswer.entries.forEach { assertLastTextArrives(LostChange.UPDATE, editedDuringRequest = true, it) }

  @Test
  fun `when a CREATE got no answer and the note is edited after that sync then the last text arrives without a question`() =
    LostAnswer.entries.forEach { assertLastTextArrives(LostChange.CREATE, editedDuringRequest = false, it) }

  @Test
  fun `when a CREATE got no answer and the note was edited during the request then the last text arrives without a question`() =
    LostAnswer.entries.forEach { assertLastTextArrives(LostChange.CREATE, editedDuringRequest = true, it) }

  private enum class LostChange { CREATE, UPDATE }

  /** What happens between the sync without an answer and the last one. */
  private enum class LostAnswer(
    val listFails: Boolean,
    val writeFails: Boolean,
  ) {
    THEN_A_SYNC(listFails = false, writeFails = false),
    THEN_A_FAILED_LIST(listFails = true, writeFails = false),
    THEN_A_FAILED_WRITE(listFails = false, writeFails = true),
  }

  private fun assertLastTextArrives(
    change: LostChange,
    editedDuringRequest: Boolean,
    case: LostAnswer,
  ) = runTest {
    val server = FakeMemosServer(memo("memos/1", "note"))
    val device = SyncDevice(server)
    device.syncedMemos()
    val name =
      when (change) {
        LostChange.CREATE -> device.memos.createMemo("first text").name
        LostChange.UPDATE -> device.memos.updateMemo("memos/1", "first text").name
      }
    if (editedDuringRequest) {
      device.loseAnswerAndEndSync(server) { device.memos.updateMemo(name, "last text") }
    } else {
      device.loseAnswerAndEndSync(server)
      device.memos.updateMemo(name, "last text")
    }
    if (case.listFails) server.listFailure = { RuntimeException("offline") }
    if (case.writeFails) server.writeFailure = { RuntimeException("offline") }
    if (case.listFails || case.writeFails) assertIs<SyncResult.Error>(device.engine.performSync(), case.name)
    server.listFailure = { null }
    server.writeFailure = { null }

    assertEquals("last text", device.syncedMemos().textsByName()[name], case.name)

    assertEquals("last text", server.memos.textsByName()[name], case.name)
    assertEquals(emptyList(), device.queue.getAllOperations(), case.name)
  }

  @Test
  fun `when a note is deleted during a CREATE without an answer then it is gone from the server after the next sync`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      val note = device.memos.createMemo("note")
      device.loseAnswerAndEndSync(server) { device.memos.deleteMemo(note.name) }

      assertEquals(emptyList(), device.syncedMemos())

      assertEquals(emptyList(), server.memos.toList())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when the note of a lost CREATE was changed and archived on the other device then an edit asks and leaves the archive alone`() =
    assertEditOfArchivedNoteAsks(tries = listOf("CREATE note")) { null }

  @Test
  fun `when the note of a lost CREATE was changed and archived and the first try of the next sync fails then an edit asks all the same`() =
    assertEditOfArchivedNoteAsks(tries = listOf("CREATE note", "CREATE note")) { server ->
      MemosHttpException(UNAVAILABLE).takeIf { server.triedWrites.size == 1 }
    }

  private fun assertEditOfArchivedNoteAsks(
    tries: List<String>,
    writeFailure: (FakeMemosServer) -> Exception?,
  ) = runTest {
    val (server, desktop, note) = archivedNoteOfALostCreate()
    desktop.memos.updateMemo(note.name, "edited")
    server.writeFailure = { writeFailure(server) }
    val expected = listOf(Triple("edited", note.createTime?.inMilliseconds(), null))

    assertEquals(expected, desktop.questions().map { Triple(it.localMemo?.content, it.localMemo?.createTime, it.serverMemo) })

    assertEquals(tries, server.triedWrites)
    assertEquals(listOf("from the phone"), server.archived.map { it.content })
    assertEquals(listOf("edited"), desktop.queue.getAllOperations().map { it.content })
    val questionAfterStart = desktop.restarted().questions()
    assertEquals(expected, questionAfterStart.map { Triple(it.localMemo?.content, it.localMemo?.createTime, it.serverMemo) })
  }

  @Test
  fun `when the note of a lost CREATE was archived on the other device and not edited here then its card and its cached row go`() =
    runTest {
      val (server, desktop, _) = archivedNoteOfALostCreate()

      assertEquals(emptyList(), desktop.syncedMemos())

      assertEquals(emptyList(), desktop.cache.readMemos())
      assertEquals(emptyList(), desktop.queue.getAllOperations())
      assertEquals(listOf("from the phone"), server.archived.map { it.content })
    }

  @Test
  fun `when the archived note of a lost CREATE is still cached and not edited here then its cached row goes too`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("note")
      device.loseAnswerAndEndSync(server)
      val row = server.memos.single()
      device.cache.upsertMemo(row)
      server.archived += row
      server.memos.clear()

      assertEquals(emptyList(), device.syncedMemos())

      assertEquals(emptyList(), device.cache.readMemos())
    }

  @Test
  fun `when the other device changes a note between its CREATE without an answer and the retry then the edit behind it asks`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.syncedMemos()
      val note = device.memos.createMemo("note")
      device.memos.updateMemo(note.name, "edited")
      server.beforeCreateReturns = {
        server.memos[0] = server.memos.single().copy(content = "from the phone")
        throw RuntimeException("answer lost")
      }

      assertEquals(listOf("edited" to "from the phone"), device.questions().map { it.localMemo?.content to it.serverMemo?.content })

      assertEquals(setOf("from the phone"), server.memos.texts())
    }

  @Test
  fun `when the list cannot be read again after a CREATE without an answer then the CREATE waits and the next sync ends clean`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.memos.createMemo("note")
      server.beforeCreateReturns = { throw RuntimeException("answer lost") }
      server.failSecondFetch()

      assertIs<SyncResult.Error>(device.engine.performSync())
      assertEquals(
        listOf(SyncOperationType.CREATE to SyncOperationStatus.PENDING),
        device.queue.getAllOperations().map { it.type to it.status },
      )
      server.listFailure = { null }

      assertEquals(setOf("note"), device.syncedMemos().texts())
      assertEquals(setOf("note"), server.memos.texts())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  private suspend fun archivedNoteOfALostCreate(): Triple<FakeMemosServer, SyncDevice, Memo> {
    val server = FakeMemosServer()
    val (desktop, phone) = server.twoDevices()
    val note = desktop.memos.createMemo("note")
    desktop.loseAnswerAndEndSync(server)
    phone.syncedMemos()
    phone.memos.updateMemo(note.name, "from the phone")
    phone.syncedMemos()
    server.archived += server.memos
    server.memos.clear()
    server.triedWrites.clear()
    return Triple(server, desktop, note)
  }

  // ========== Deleted before the first sync ==========

  @Test
  fun `when a note is written and edited and deleted before the first sync then nothing is sent`() =
    assertNothingIsSent(FakeMemosServer()) {
      val note = memos.createMemo("note")
      memos.updateMemo(note.name, "edited")
      memos.deleteMemo(note.name)
    }

  @Test
  fun `when a new day is marked and deleted before the first sync then no memo is left`() =
    assertNoMemoIsLeft(FakeMemosServer()) {
      mark("a")
      memos.deleteMemo(memos.cachedMemos().single().name)
    }

  @Test
  fun `when a new day is marked and edited and marked and moved to tomorrow and deleted before the first sync then no memo is left`() =
    assertNoMemoIsLeft(FakeMemosServer()) {
      mark("a")
      val day = memos.cachedMemos().single()
      memos.updateMemo(day.name, dailyText("a") + "slept well\n")
      mark("b")
      memos.updateMemo(day.name, dailyText("ab", NEXT_DAY) + "slept well\n")
      memos.deleteMemo(day.name)
    }

  @Test
  fun `when a new day is written as text and marked and deleted before the first sync then no memo is left`() =
    assertNoMemoIsLeft(FakeMemosServer()) {
      val day = memos.createMemo(dailyText("a"))
      mark("b")
      memos.deleteMemo(day.name)
    }

  @Test
  fun `when a day that the other device deleted is edited and marked and deleted here then nothing is asked and one memo has the mark`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      device.syncedMemos()
      server.memos.clear()
      device.memos.updateMemo("memos/daily", dailyText("a") + "slept well\n")
      device.mark("b")
      device.memos.deleteMemo("memos/daily")

      assertEquals(listOf(dailyText("b")), device.syncedMemos().map { it.content })

      assertEquals(listOf(dailyText("b")), server.memos.map { it.content })
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when both devices delete a day without waiting marks then nothing is sent and nothing asked`() =
    assertNothingIsSent(FakeMemosServer(dailyMemo("a")), beforeTheChanges = { it.memos.clear() }) { memos.deleteMemo("memos/daily") }

  @Test
  fun `when a memo that the other device deleted is edited and deleted here then nothing is sent and nothing asked`() =
    assertNothingIsSent(FakeMemosServer(memo("memos/1", "note")), beforeTheChanges = { it.memos.clear() }) {
      memos.updateMemo("memos/1", "edited")
      memos.deleteMemo("memos/1")
    }

  private fun assertNothingIsSent(
    server: FakeMemosServer,
    beforeTheChanges: (FakeMemosServer) -> Unit = {},
    changes: suspend SyncDevice.() -> Unit,
  ) = runTest {
    server.syncChangesThatLeaveNoMemo(beforeTheChanges, changes)
    assertEquals(emptyList(), server.triedWrites)
  }

  private fun assertNoMemoIsLeft(
    server: FakeMemosServer,
    beforeTheChanges: (FakeMemosServer) -> Unit = {},
    changes: suspend SyncDevice.() -> Unit,
  ) = runTest { server.syncChangesThatLeaveNoMemo(beforeTheChanges, changes) }

  private suspend fun FakeMemosServer.syncChangesThatLeaveNoMemo(
    beforeTheChanges: (FakeMemosServer) -> Unit,
    changes: suspend SyncDevice.() -> Unit,
  ) {
    val device = SyncDevice(this)
    device.syncedMemos()
    beforeTheChanges(this)
    device.changes()

    assertEquals(emptyList(), device.syncedMemos())

    assertEquals(emptyList(), memos.toList())
    assertEquals(emptyList(), device.queue.getAllOperations())
    assertEquals(emptyList(), device.cache.readMemos())
  }

  // ========== A delete that the user takes back ==========

  @Test
  fun `when a new day is marked and deleted and then saved from an open editor then there is one memo with the text`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.syncedMemos()
      device.mark("a")
      val opened = device.memos.cachedMemos().single()
      device.memos.deleteMemo(opened.name)
      device.memos.updateMemo(opened, opened.content + "slept well\n")

      assertEquals(listOf(dailyText("a") + "slept well\n"), device.syncedMemos().map { it.content })

      assertEquals(listOf(dailyText("a") + "slept well\n"), server.memos.map { it.content })
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a memo is deleted and saved from an open editor and gone on the server then Keep local after a restart keeps its date`() =
    runTest {
      val longAgo = Instant.parse("2026-02-01T00:00:00Z")
      val server = FakeMemosServer(memo("memos/1", "note").copy(createTime = longAgo))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.deleteMemo("memos/1")
      device.memos.updateMemo(memo("memos/1", "note"), "edited")
      server.memos.clear()
      assertEquals(listOf("edited" to null), device.questions().map { it.localMemo?.content to it.serverMemo })

      val restarted = device.restarted()
      val result = restarted.keepLocal(restarted.questions()).settledMemos()

      assertEquals(listOf("edited" to longAgo), result.map { it.content to it.createTime })
      assertEquals(listOf("edited" to longAgo), server.memos.map { it.content to it.createTime })
      assertEquals(emptyList(), restarted.queue.getAllOperations())
    }

  @Test
  fun `when a day is deleted and marked anew and saved from an open editor and deleted again then the server has what the view showed`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      val opened = device.syncedMemos().single()
      device.memos.deleteMemo(opened)
      device.mark("a")
      val saved = device.memos.updateMemo(opened, opened.content + "slept well\n")
      device.memos.deleteMemo(saved)
      val shown = device.memos.cachedMemos().texts()

      assertEquals(shown, device.syncedMemos().texts())

      assertEquals(shown, server.memos.texts())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a second memo of a new day is deleted and saved from an open editor then the marks of the first one stay in view`() =
    runTest {
      val server = FakeMemosServer()
      val device = SyncDevice(server)
      device.syncedMemos()
      device.mark("b")
      val second = device.memos.createMemo(dailyText("c"))
      device.memos.deleteMemo(second)
      device.memos.updateMemo(second, dailyText("c") + "slept well\n")

      val expected = setOf(dailyText("b"), dailyText("c") + "slept well\n")
      assertEquals(expected, device.memos.cachedMemos().texts())
      assertEquals(expected, device.syncedMemos().texts())
      assertEquals(expected, server.memos.texts())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a mark stands between a delete and a save from an open editor then the save asks and no answer loses it silently`() =
    runTest {
      mapOf(
        ConflictChoice.KEEP_LOCAL to dailyText("a") + "slept well\n",
        ConflictChoice.KEEP_SERVER to dailyText("ac"),
      ).forEach { (choice, expected) ->
        val server = FakeMemosServer(dailyMemo("a"))
        val device = SyncDevice(server)
        val opened = device.syncedMemos().single()
        device.memos.deleteMemo(opened)
        device.mark("c")
        device.memos.updateMemo(opened, opened.content + "slept well\n")

        val question = device.questions().single()

        assertEquals(dailyText("ac"), question.serverMemo?.content)
        val answered = device.engine.resolveConflicts(listOf(question), choice)
        assertEquals(listOf(expected), answered.settledMemos().map { it.content }, choice.name)
        assertEquals(listOf(expected), server.memos.map { it.content }, choice.name)
        assertEquals(emptyList(), device.queue.getAllOperations(), choice.name)
      }
    }

  // ========== The delete arrives while a save from an open editor waits ==========

  @Test
  fun `when the last mark is cleared before a save from an open editor then Keep local keeps the date of the day`() =
    assertClearedDayKeepsItsDate { this }

  @Test
  fun `when the last mark is cleared before a save from an open editor then Keep local after a restart keeps the date of the day`() =
    assertClearedDayKeepsItsDate { restarted() }

  private fun assertClearedDayKeepsItsDate(next: SyncDevice.() -> SyncDevice) =
    runTest {
      val (server, device, saved) = clearedDaySavedFromAnOpenEditor()

      val questions = device.questions()

      assertEquals(listOf("DELETE memos/daily"), server.acceptedWrites)
      assertEquals(listOf(saved to null), questions.map { it.localMemo to it.serverMemo })
      assertEquals(listOf(saved), device.memos.cachedMemos())
      val answering = device.next()
      val result = answering.keepLocal(questions).settledMemos()
      assertEquals(listOf(saved.content to saved.createTime), result.map { it.content to it.createTime })
      assertEquals(listOf(saved.content to saved.createTime), server.memos.map { it.content to it.createTime })
      assertEquals(emptyList(), answering.queue.getAllOperations())
    }

  @Test
  fun `when the last mark is cleared before a save from an open editor then Keep server leaves neither a card nor a cached row`() =
    runTest {
      val (server, device, _) = clearedDaySavedFromAnOpenEditor()

      assertEquals(emptyList(), device.keepServer(device.questions()).settledMemos())

      assertEquals(emptyList(), server.memos.toList())
      assertEquals(emptyList(), device.cache.readMemos())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  private suspend fun clearedDaySavedFromAnOpenEditor(): Triple<FakeMemosServer, SyncDevice, Memo> {
    val server = FakeMemosServer(dailyMemo("a"))
    val device = SyncDevice(server)
    val opened = device.syncedMemos().single()
    device.unmark("a")
    val saved = device.memos.updateMemo(opened, opened.content + "slept well\n")
    assertEquals(opened.createTime, saved.createTime)
    assertEquals(listOf(saved), device.memos.cachedMemos())
    return Triple(server, device, saved)
  }

  @Test
  fun `when the last mark is cleared and nothing waits behind it then no cached row is left`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.unmark("a")

      assertEquals(emptyList(), device.syncedMemos())

      assertEquals(emptyList(), device.cache.readMemos())
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a memo is saved from an open editor while its DELETE is sent then Keep local keeps its date`() =
    runTest {
      val server = FakeMemosServer(memo("memos/1", "note"))
      val device = SyncDevice(server)
      val opened = device.syncedMemos().single()
      device.memos.deleteMemo(opened)
      server.writeFailure = {
        device.memos.updateMemo(opened, "edited")
        null
      }

      assertEquals(listOf("edited" to opened.createTime), device.syncedMemos().map { it.content to it.createTime })

      server.writeFailure = { null }
      assertEquals(listOf("DELETE memos/1"), server.acceptedWrites)
      val result = device.keepLocal(device.questions()).settledMemos()
      assertEquals(listOf("edited" to opened.createTime), result.map { it.content to it.createTime })
      assertEquals(listOf("edited" to opened.createTime), server.memos.map { it.content to it.createTime })
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  @Test
  fun `when a cleared day was started anew and saved from an open editor then a new mark stays on the same memo`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      val opened = device.syncedMemos().single()
      device.unmark("a")
      val anew = device.memos.createMemo(dailyText("b"))
      device.memos.updateMemo(opened, opened.content + "slept well\n")
      device.mark("c")
      val expected = mapOf(opened.name to opened.content + "slept well\n#habits/c\n", anew.name to anew.content)
      assertEquals(expected, device.memos.cachedMemos().textsByName())
      server.writeFailure = { write -> RuntimeException("connection lost").takeIf { write.startsWith("CREATE") } }

      val failed = assertIs<SyncResult.Error>(device.engine.performSync())

      assertEquals(listOf("DELETE memos/daily"), server.acceptedWrites)
      assertEquals(expected, failed.memos?.textsByName())
      server.writeFailure = { null }
      device.questions()
      assertEquals(expected, device.memos.cachedMemos().textsByName())
    }

  @Test
  fun `when a mark set during the delete of a day waits before a save from an open editor then it stays in view`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      val opened = device.syncedMemos().single()
      device.unmark("a")
      var shown = emptySet<String>()
      server.writeFailure = { write ->
        if (write.startsWith("DELETE")) {
          device.mark("b")
          device.memos.updateMemo(opened, opened.content + "slept well\n")
          shown = device.memos.cachedMemos().texts()
        }
        null
      }

      val synced = device.syncedMemos().texts()

      assertEquals(setOf(dailyText("b"), opened.content + "slept well\n"), shown)
      assertEquals(shown, synced)
      device.questions()
      assertEquals(shown, device.memos.cachedMemos().texts())
    }

  // ========== Marks and an edit of the same day ==========

  @Test
  fun `when a day is marked and then its text edited before a sync then the server has the text of the view`() =
    assertServerHasTheView {
      mark("b")
      memos.updateMemo("memos/daily", memos.cachedMemos().single().content + "slept well\n")
    }

  @Test
  fun `when the text of a day is edited and then the day marked before a sync then the server has the text of the view`() =
    assertServerHasTheView {
      memos.updateMemo("memos/daily", dailyText("a") + "slept well\n")
      mark("b")
    }

  private fun assertServerHasTheView(changes: suspend SyncDevice.() -> Unit) =
    runTest {
      val server = FakeMemosServer(dailyMemo("a"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.changes()
      val shown = device.memos.cachedMemos().textsByName()

      assertEquals(shown, device.syncedMemos().textsByName())

      assertEquals(shown, server.memos.textsByName())
      assertEquals(listOf("ab"), server.memos.marks())
      assertEquals(true, "slept well" in shown.getValue("memos/daily"))
      assertEquals(emptyList(), device.queue.getAllOperations())
    }

  /** The queue keeps whole milliseconds, the clock of the JVM gives more. */
  private fun Instant.inMilliseconds() = Instant.fromEpochMilliseconds(toEpochMilliseconds())
}
