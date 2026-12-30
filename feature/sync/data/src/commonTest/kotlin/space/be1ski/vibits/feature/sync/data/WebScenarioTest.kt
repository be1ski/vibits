package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val UNAVAILABLE = 503

/**
 * What only the Web build has: a page that is loaded again without its list, tabs that share the queue, and a storage that
 * is full or damaged. The scenarios of the other classes run on the same stores.
 */
class WebScenarioTest {
  private val server = noteAndDay()

  private fun noteAndDay() = FakeMemosServer(memo("memos/1", "note"), dailyMemo("a"))

  // ========== A change is stored ==========

  @Test
  fun `when nothing waits then a sync has the memos of the server`() =
    runTest {
      assertEquals(server.memos.toSet(), SyncDevice(server).syncedMemos().toSet())
    }

  @Test
  fun `when a change of any kind is made then it is on the server after the sync`() =
    runTest {
      changesOfEveryKind().forEach { (expected, change) ->
        val server = noteAndDay()
        val device = SyncDevice(server)
        device.syncedMemos()
        device.change()

        device.syncedMemos()
        device.assertSettledWith(server, *expected.toTypedArray())
        assertEquals(1, server.triedWrites.size)
      }
    }

  @Test
  fun `when a memo is edited or a habit marked then the result of that has the new text`() =
    runTest {
      val device = SyncDevice(server)
      device.syncedMemos()

      val edited = device.memos.updateMemo("memos/1", "edited")
      val marked = device.mark("b")
      val markedNewDay = device.mark("c", NEXT_DAY)

      assertEquals("memos/1" to "edited", edited.name to edited.content)
      assertEquals(dailyText("ab"), assertIs<SaveDailyMemoResult.Updated>(marked.single()).memo.content)
      assertEquals(dailyText("c", NEXT_DAY), assertIs<SaveDailyMemoResult.Created>(markedNewDay.single()).memo.content)
    }

  @Test
  fun `when a habit is marked and the list cannot be loaded then the view stays the whole list with the mark`() =
    runTest {
      val device = SyncDevice(server)
      device.syncedMemos()
      device.mark("b")
      val shown = setOf("note", dailyText("ab"))
      assertEquals(shown, device.memos.cachedMemos().texts())
      server.goOffline()

      assertIs<SyncResult.Error>(device.engine.performSync())

      assertEquals(shown, device.memos.cachedMemos().texts())
      assertEquals(listOf(SyncOperationStatus.PENDING), device.statuses())
    }

  @Test
  fun `when the list is loaded and nothing can be sent then the failed sync has the list with the waiting changes`() =
    runTest {
      server.memos += memo("memos/2", "to delete")
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "edited")
      device.memos.deleteMemo("memos/2")
      server.memos += memo("memos/3", "from the phone")
      server.writeFailure = { MemosHttpException(UNAVAILABLE) }

      val result = assertIs<SyncResult.Error>(device.engine.performSync())

      assertEquals(setOf("edited", dailyText("a"), "from the phone"), result.memos?.texts())
    }

  @Test
  fun `when another account cannot be stored behind the clearing then a habit cleared on the old screen is off on the server`() =
    runTest {
      val server = FakeMemosServer(dailyMemo("ab"))
      val device = SyncDevice(server)
      device.syncedMemos()
      device.loseListBehindTheScreen()

      device.unmark("b")

      device.syncedMemos()
      device.assertSettledWith(server, dailyText("a"))
    }

  @Test
  fun `when another account cannot be stored behind the clearing then a memo edited on the old screen is new on the server`() =
    runTest {
      val device = SyncDevice(server)
      val shown = device.syncedMemos().first { it.name == "memos/1" }
      device.loseListBehindTheScreen()

      val edited = device.memos.updateMemo(shown, "edited")

      assertEquals("memos/1" to "edited", edited.name to edited.content)
      device.syncedMemos()
      device.assertSettledWith(server, "edited", dailyText("a"))
      assertEquals(listOf("UPDATE memos/1 edited"), server.triedWrites)
    }

  @Test
  fun `when another account cannot be stored behind the clearing then a memo deleted on the old screen is gone on the server`() =
    runTest {
      val device = SyncDevice(server)
      val shown = device.syncedMemos().first { it.name == "memos/1" }
      device.loseListBehindTheScreen()

      device.memos.deleteMemo(shown)

      device.syncedMemos()
      device.assertSettledWith(server, dailyText("a"))
      assertEquals(listOf("DELETE memos/1"), server.triedWrites)
    }

  private suspend fun SyncDevice.loseListBehindTheScreen() {
    assertFailsWith<IllegalStateException> { offlineFirst.clearOnlineData(afterwards = { error("The storage is full") }) }
    assertNull(cache.readMemos())
  }

  // ========== The page is loaded again ==========

  @Test
  fun `when the page is loaded without a network then it shows nothing until a retry has the list and then the mark arrives`() =
    runTest {
      val closed = SyncDevice(server)
      closed.syncedMemos()
      closed.mark("b")
      server.goOffline()
      val page = closed.reloaded()

      assertEquals(emptyList(), page.memos.cachedMemos())
      assertNull(assertIs<SyncResult.Error>(page.engine.performSync()).memos)
      assertEquals(emptyList(), page.memos.cachedMemos())

      server.listFailure = { null }
      page.syncedMemos()
      page.assertSettledWith(server, "note", dailyText("ab"))
    }

  @Test
  fun `when the list of the server is empty then a waiting note is shown over it`() =
    runTest {
      val server = FakeMemosServer()
      val closed = SyncDevice(server)
      closed.memos.createMemo("waiting")
      val page = closed.reloaded()
      server.writeFailure = { MemosHttpException(UNAVAILABLE) }

      assertEquals(setOf("waiting"), assertIs<SyncResult.Error>(page.engine.performSync()).memos?.texts())

      assertEquals(emptyList(), page.cache.readMemos())
      assertEquals(setOf("waiting"), page.memos.cachedMemos().texts())
    }

  @Test
  fun `when the page is closed during a request that does not arrive then the next page sends it`() =
    assertNextPageEndsTheRequest(hasArrived = false, tries = 2)

  @Test
  fun `when the page is closed before the answer of a request arrives then the next page tries no second one`() =
    assertNextPageEndsTheRequest(hasArrived = true, tries = 1)

  private fun assertNextPageEndsTheRequest(
    hasArrived: Boolean,
    tries: Int,
  ) = runTest {
    changesOfEveryKind().filterNot { (expected, _) -> expected == setOf(dailyText("a")) }.forEach { (expected, change) ->
      val server = noteAndDay()
      val closed = SyncDevice(server)
      closed.syncedMemos()
      closed.change()
      closeDuringRequest(closed, server, hasArrived)
      val page = closed.reloaded()

      page.syncedMemos()

      page.assertSettledWith(server, *expected.toTypedArray())
      assertEquals(1, server.acceptedWrites.size, "$expected")
      assertEquals(tries, server.triedWrites.size, "$expected")
    }
  }

  /** The page is closed while it waits for the server: from then on nothing of it runs. */
  @OptIn(ExperimentalCoroutinesApi::class)
  private suspend fun TestScope.closeDuringRequest(
    page: SyncDevice,
    server: FakeMemosServer,
    hasArrived: Boolean,
  ) {
    if (hasArrived) {
      server.beforeCreateReturns = { awaitCancellation() }
      server.beforeUpdateReturns = { awaitCancellation() }
    } else {
      server.writeFailure = { awaitCancellation() }
    }
    val sync = launch { page.engine.performSync() }
    runCurrent()
    assertEquals(1, server.triedWrites.size)
    sync.cancelAndJoin()
    assertEquals(listOf(SyncOperationStatus.IN_PROGRESS), page.statuses())
    server.beforeCreateReturns = {}
    server.beforeUpdateReturns = {}
    server.acceptAll()
  }

  @Test
  fun `when changes were refused before the page is loaded again then they are shown after its list and can be answered`() =
    runTest {
      val oneWriteOfEach = listOf("UPDATE memos/1 refused text", "CREATE refused note")
      listOf(
        Triple(RefusalChoice.SEND_AGAIN, setOf("refused text", "refused note", dailyText("a")), oneWriteOfEach),
        Triple(RefusalChoice.DISCARD, setOf("note", dailyText("a")), emptyList()),
      ).forEach { (choice, expected, writesOfTheAnswer) ->
        val server = noteAndDay()
        val closed = SyncDevice(server)
        closed.syncedMemos()
        closed.memos.updateMemo("memos/1", "refused text")
        closed.memos.createMemo("refused note")
        server.refuse()
        closed.syncedMemos()
        assertEquals(listOf(SyncOperationStatus.FAILED, SyncOperationStatus.FAILED), closed.statuses())
        val page = closed.reloaded()

        assertEquals(setOf("refused text", "refused note", dailyText("a")), page.syncedMemos().texts())

        assertEquals(oneWriteOfEach, server.triedWrites, "$choice")
        server.forgetRefusals()
        val refused = page.queue.getAllOperations()
        assertEquals(SyncStatus(refused = refused), page.queue.observeSyncStatus().first())
        assertEquals(
          expected,
          page.engine
            .answerRefused(refused, choice)
            .settledMemos()
            .texts(),
          "$choice",
        )
        assertEquals(writesOfTheAnswer, server.triedWrites, "$choice")
        page.assertSettledWith(server, *expected.toTypedArray())
      }
    }

  // ========== A memo that the list has lost ==========

  @Test
  fun `when an editor saves a memo that a refresh has removed and the server lacks it then the sync asks and Keep local sends it`() =
    runTest {
      val device = deviceWithAnEditOfARemovedMemo()

      val questions = device.questions()

      assertEquals(setOf("edited", dailyText("a")), device.memos.cachedMemos().texts())
      assertEquals(emptyList(), server.triedWrites)
      device.keepLocal(questions).settledMemos()
      device.assertSettledWith(server, "edited", dailyText("a"))
    }

  @Test
  fun `when an editor saves a memo that only the list of this page lacks then it is sent without a question`() =
    runTest {
      val device = deviceWithAnEditOfARemovedMemo()
      server.memos += memo("memos/1", "note")

      device.syncedMemos()

      device.assertSettledWith(server, "edited", dailyText("a"))
    }

  private suspend fun deviceWithAnEditOfARemovedMemo(): SyncDevice {
    val device = SyncDevice(server)
    val opened = device.syncedMemos().first { it.name == "memos/1" }
    server.memos.removeAll { it.name == "memos/1" }
    assertEquals(setOf(dailyText("a")), device.syncedMemos().texts())
    device.memos.updateMemo(opened, "edited")
    assertEquals(setOf("edited", dailyText("a")), device.memos.cachedMemos().texts())
    return device
  }

  // ========== Two tabs ==========

  @Test
  fun `when the other tab has sent a mark and the first one comes back and clears it then it is off on the server`() =
    runTest {
      val first = SyncDevice(server)
      first.syncedMemos()
      first.mark("b")
      server.goOffline()
      assertIs<SyncResult.Error>(first.engine.performSync())
      server.listFailure = { null }
      val live = first.otherTab()
      live.syncedMemos()
      live.assertSettledWith(server, "note", dailyText("ab"))

      val comingBack = first.reloaded()
      comingBack.syncedMemos()
      comingBack.unmark("b")

      comingBack.syncedMemos()
      comingBack.assertSettledWith(server, "note", dailyText("a"))
    }

  @Test
  fun `when the other tab gave a missing memo a new name and the first one comes back and deletes it then the server has none of them`() =
    runTest {
      val first = SyncDevice(server)
      first.syncedMemos()
      first.memos.updateMemo("memos/1", "edited")
      server.memos.removeAll { it.name == "memos/1" }
      val live = first.otherTab()
      live.keepLocal(live.questions()).settledMemos()
      val newName = server.memos.single { it.content == "edited" }.name
      assertNotEquals("memos/1", newName)
      val expected = mapOf(newName to "edited", "memos/daily" to dailyText("a"))
      assertEquals(expected, server.memos.textsByName())

      val comingBack = first.reloaded()
      assertEquals(expected, comingBack.syncedMemos().textsByName())
      comingBack.memos.deleteMemo(newName)

      comingBack.syncedMemos()
      comingBack.assertSettledWith(server, dailyText("a"))
    }

  @Test
  fun `when a tab writes a status over the mark that the other one has just added then only that mark is lost`() =
    runTest {
      val old = SyncDevice(server)
      old.syncedMemos()
      old.mark("b")
      val live = old.otherTab()
      live.syncedMemosWithoutSending(server)
      var shownAfterTheClick: List<String>? = null
      val clickInTheOtherTab =
        suspend {
          live.mark("c")
          shownAfterTheClick = live.memos.cachedMemos().marks()
        }
      server.beforeListReturns = {
        old.storage.beforeWrite(1) { launch(start = CoroutineStart.UNDISPATCHED) { clickInTheOtherTab() } }
      }

      old.syncedMemos()

      assertEquals(listOf("abc"), shownAfterTheClick)
      assertEquals(setOf("note", dailyText("ab")), server.memos.texts())
      live.syncedMemos()
      live.assertSettledWith(server, "note", dailyText("ab"))
      old.assertSettledWith(server, "note", dailyText("ab"))
    }

  private suspend fun SyncDevice.syncedMemosWithoutSending(server: FakeMemosServer) {
    server.writeFailure = { RuntimeException("offline") }
    assertIs<SyncResult.Error>(engine.performSync())
    assertNotNull(cache.readMemos())
    server.forgetRefusals()
  }

  @Test
  fun `when the answer to an edit comes after the other tab has closed it then a refused edit back to the old text stays`() =
    runTest {
      val old = SyncDevice(server)
      old.syncedMemos()
      old.memos.updateMemo("memos/1", "edited")
      val live = old.otherTab()
      server.beforeUpdateReturns = {
        live.syncedMemos()
        live.assertSettledWith(server, "edited", dailyText("a"))
        live.refusedAgain(server) { memos.updateMemo("memos/1", "note") }
      }

      old.syncedMemos()

      assertEquals(listOf("note" to SyncOperationStatus.FAILED), live.queue.getAllOperations().map { it.content to it.status })
      assertEquals(setOf("note", dailyText("a")), live.syncedMemos().texts())
      assertEquals(setOf("edited", dailyText("a")), server.memos.texts())
    }

  // ========== The storage ==========

  @Test
  fun `when the storage has no free character then a sync sends every waiting change and empties it`() =
    runTest {
      server.memos += memo("memos/2", "to delete")
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "edited")
      device.memos.createMemo("new")
      device.memos.deleteMemo("memos/2")
      device.mark("b")
      device.storage.limit = device.storage.size

      device.syncedMemos()

      device.assertSettledWith(server, "edited", "new", dailyText("ab"))

      assertEquals(emptyMap(), device.storage.entries.toMap())
    }

  @Test
  fun `when a sync ended with a 503 after its first change then the next one has removed that before it asks for the list`() =
    runTest {
      val device = SyncDevice(server)
      device.syncedMemos()
      device.memos.updateMemo("memos/1", "edited")
      device.mark("b")
      server.refuse(failure = { MemosHttpException(UNAVAILABLE) }) { "memos/daily" in it }
      assertIs<SyncResult.Error>(device.engine.performSync())
      assertEquals(listOf(SyncOperationStatus.SYNCED, SyncOperationStatus.PENDING), device.statuses())
      server.acceptAll()
      var statuses: List<SyncOperationStatus>? = null
      server.beforeListReturns = { statuses = device.statuses() }

      device.syncedMemos()

      device.assertSettledWith(server, "edited", dailyText("ab"))

      assertEquals(listOf(SyncOperationStatus.PENDING), statuses)
    }

  @Test
  fun `when entries cannot be read then the good one is sent and they are refused changes until they are discarded or cleared`() =
    runTest {
      val broken = """{"place":1,"type":"UPD"""
      val ofANewerVersion =
        """{"place":1,"type":"MOVE","memoName":"memos/1","content":"text","baseContent":"note","createdAt":1,"status":"P"}"""
      listOf<suspend SyncDevice.() -> Unit>(
        { engine.answerRefused(queue.observeSyncStatus().first().refused, RefusalChoice.DISCARD).settledMemos() },
        { offlineFirst.clearOnlineData(afterwards = {}) },
      ).forEach { remove ->
        val server = noteAndDay()
        val closed = SyncDevice(server)
        closed.storage.entries["vibits_sync_operation_a"] = broken
        closed.storage.entries["vibits_sync_operation_b"] = ofANewerVersion
        closed.storage.entries["vibits_live_tab"] = "id"
        closed.syncedMemos()
        closed.memos.updateMemo("memos/1", "edited")
        val page = closed.reloaded()

        assertEquals(setOf("edited", dailyText("a")), page.syncedMemos().texts())

        assertEquals(listOf("UPDATE memos/1 edited"), server.triedWrites)
        val status = page.queue.observeSyncStatus().first()
        assertEquals(0 to listOf<String?>(broken, ofANewerVersion), status.pendingCount to status.refused.map { it.content })
        assertTrue(page.offlineFirst.hasUnsentChanges())
        page.remove()
        assertEquals(mapOf("vibits_live_tab" to "id"), page.storage.entries.toMap())
        assertEquals(listOf("UPDATE memos/1 edited"), server.triedWrites)
      }
    }

  // ========== Steps ==========

  /** With the texts that the server of [noteAndDay] has after each. */
  private fun changesOfEveryKind(): List<Pair<Set<String>, suspend SyncDevice.() -> Unit>> =
    listOf(
      setOf("note", dailyText("a"), "new") to { memos.createMemo("new") },
      setOf("edited", dailyText("a")) to { memos.updateMemo("memos/1", "edited") },
      setOf(dailyText("a")) to { memos.deleteMemo("memos/1") },
      setOf("note", dailyText("ab")) to { mark("b") },
      setOf("note", dailyText("a"), dailyText("b", NEXT_DAY)) to { mark("b", NEXT_DAY) },
    )

  private fun FakeMemosServer.goOffline() {
    listFailure = { RuntimeException("offline") }
  }
}
