package space.be1ski.vibits.feature.homescreen.di

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.journal.domain.unreadView
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncEngine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val ALICE = "https://a.example users/alice"
private const val BOB = "https://a.example users/bob"

@OptIn(ExperimentalCoroutinesApi::class)
class MemosJournalViewTest {
  private val stored = Memo("memos/1", "Rain", createTime = Instant.parse("2027-01-04T12:00:00Z"))
  private val ofServer = Memo("memos/2", "Sun", createTime = Instant.parse("2027-01-05T12:00:00Z"))
  private val rain = thought("Rain", "2027-01-04T12:00:00Z", id = "1")
  private val sun = thought("Sun", "2027-01-05T12:00:00Z", id = "2")
  private val newThought = PutThought("c", "new", "Snow", writtenAt = moment("2027-01-06T12:00:00Z"), base = null)

  // What a start reads

  @Test
  fun `when online is entered then what is stored shows first and what the server has after it`() =
    test(stored) {
      engineGate = CompletableDeferred()
      onSync = { memos = listOf(stored, ofServer) }

      journals.enter(AppMode.ONLINE)
      assertEquals(unreadView.copy(journal = thoughts(rain), owner = ALICE, loaded = true), view)

      clock.move(1.minutes)
      engineGate.complete(Unit)
      assertEquals(read(thoughts(rain, sun), ALICE), view)
    }

  @Test
  fun `when nothing is stored then the journal is not read before the server has answered`() =
    test {
      engineGate = CompletableDeferred()

      journals.enter(AppMode.ONLINE)
      assertEquals(unreadView.copy(owner = ALICE), view)

      engineGate.complete(Unit)
      assertEquals(read(emptyJournal, ALICE), view)
    }

  @Test
  fun `when what is stored cannot be read then the server is asked all the same`() =
    test {
      onSync = {
        readFailure = null
        memos = listOf(ofServer)
      }
      readFailure = IllegalStateException("Disk")

      journals.enter(AppMode.ONLINE)

      assertEquals(read(thoughts(sun), ALICE), view)
    }

  @Test
  fun `when a mode without a server is entered then nothing is read here`() {
    listOf(AppMode.OFFLINE, AppMode.DEMO).forEach { mode ->
      test(stored, mode = mode) {
        journals.enter(mode)
        journal.synchronize()

        assertEquals(unreadView, view)
        assertNotSame<JournalRepository>(journal, journals.current.value)
        assertEquals(0, reads + syncs)
      }
    }
  }

  @Test
  fun `when Online is entered then the journal has forgotten another account before it is the current one`() =
    test(stored) {
      journals.enter(AppMode.ONLINE)
      modes.saveMode(AppMode.OFFLINE)
      journals.enter(AppMode.OFFLINE)
      accounts.save(account("users/bob"))
      modes.saveMode(AppMode.ONLINE)
      memos = emptyList()
      engineGate = CompletableDeferred()
      val seen = mutableListOf<JournalView>()
      inBackground { journals.current.flatMapLatest { it.view }.collect { if (journals.current.value === journal) seen += it } }

      journals.enter(AppMode.ONLINE)

      assertEquals(listOf(unreadView.copy(owner = BOB)), seen)
    }

  // Failures

  @Test
  fun `when the server fails then the view names the failure and keeps what was read`() {
    val failures =
      listOf(
        SyncResult.Error(MemosHttpException(401), memos = null, conflicts = null) to SyncState.Key,
        SyncResult.Error(MemosHttpException(403), memos = null, conflicts = null) to SyncState.Key,
        SyncResult.NoCredentials to SyncState.Key,
        SyncResult.Error(MemosHttpException(503), memos = null, conflicts = null) to SyncState.NoConnection,
        SyncResult.Error(IllegalStateException("No route"), memos = null, conflicts = null) to SyncState.NoConnection,
        SyncResult.Error(null, memos = null, conflicts = null) to SyncState.NoConnection,
      )
    failures.forEach { (result, state) ->
      test(stored) {
        engine.performSyncResult = result
        journals.enter(AppMode.ONLINE)
        assertEquals(read(thoughts(rain), ALICE).copy(state = state), view)
      }
      test {
        engine.performSyncResult = result
        journals.enter(AppMode.ONLINE)
        assertEquals(unreadView.copy(owner = ALICE, state = state, passEndedAt = clock.now()), view)
      }
    }
  }

  @Test
  fun `when the server sent its records and then a change failed then they count as read`() =
    test {
      engine.performSyncResult = SyncResult.Error(MemosHttpException(500), memos = emptyList(), conflicts = emptyList())

      journals.enter(AppMode.ONLINE)

      assertEquals(read(emptyJournal, ALICE).copy(state = SyncState.NoConnection), view)
    }

  @Test
  fun `when what is stored does not open then it is unreadable until it does`() =
    test(stored) {
      readFailure = IllegalStateException("Broken")
      journals.enter(AppMode.ONLINE)
      assertEquals(unreadView.copy(owner = ALICE, state = SyncState.Unreadable, passEndedAt = clock.now()), view)

      readFailure = null
      journal.synchronize()
      assertEquals(read(thoughts(rain), ALICE), view)

      readFailure = IllegalStateException("Broken")
      journal.synchronize()
      assertEquals(read(thoughts(rain), ALICE).copy(state = SyncState.Unreadable), view)
    }

  @Test
  fun `when a good answer of the server cannot be read back then the journal is unreadable`() =
    test {
      onSync = { readFailure = IllegalStateException("Disk") }

      journals.enter(AppMode.ONLINE)

      assertEquals(unreadView.copy(owner = ALICE, state = SyncState.Unreadable, passEndedAt = clock.now()), view)
    }

  // Another mode, account or key

  @Test
  fun `when another mode is entered then nothing of the one before shows and its late answer changes nothing`() =
    test(stored) {
      engineGate = CompletableDeferred()
      journals.enter(AppMode.ONLINE)

      modes.saveMode(AppMode.OFFLINE)
      journals.enter(AppMode.OFFLINE)
      assertEquals(unreadView, view)

      engineGate.complete(Unit)
      assertEquals(unreadView, view)
    }

  @Test
  fun `when another account is entered then the journal of the one before goes at once`() =
    test(stored) {
      journals.enter(AppMode.ONLINE)
      engineGate = CompletableDeferred()
      memos = emptyList()
      accounts.save(account("users/bob"))

      journals.enter(AppMode.ONLINE)
      assertEquals(unreadView.copy(owner = BOB), view)

      onSync = { memos = listOf(ofServer) }
      engineGate.complete(Unit)
      assertEquals(read(thoughts(sun), BOB), view)
    }

  @Test
  fun `when the answer to the account before comes after another one was entered then it changes nothing`() =
    test {
      val late = CompletableDeferred<Unit>()
      engineGate = late
      journals.enter(AppMode.ONLINE)
      accounts.save(account("users/bob"))
      engineGate = CompletableDeferred()

      journals.enter(AppMode.ONLINE)
      late.complete(Unit)

      assertEquals(unreadView.copy(owner = BOB), view)
    }

  @Test
  fun `when a new key of the same account is entered then owner and journal stay while a pass runs`() =
    test(stored) {
      journals.enter(AppMode.ONLINE)
      val before = view
      engineGate = CompletableDeferred()

      journals.enter(AppMode.ONLINE)

      assertEquals(before.copy(state = SyncState.Running), view)
      assertEquals(2, syncs)
    }

  @Test
  fun `when another mode is stored and not yet entered then the journal shows nothing of it`() =
    test(stored) {
      journals.enter(AppMode.ONLINE)
      val before = view
      modes.saveMode(AppMode.OFFLINE)
      memos = listOf(ofServer)

      journal.synchronize()

      assertEquals(before, view)
      assertEquals(1, syncs)
    }

  @Test
  fun `when no mode is chosen then nothing is read and nothing is taken`() =
    test(stored, mode = AppMode.NOT_SELECTED) {
      journals.enter(AppMode.NOT_SELECTED)
      journal.synchronize()

      assertFalse(journal.send(newThought, null))
      assertEquals(unreadView, view)
      assertEquals(0, reads + syncs)
    }

  @Test
  fun `when the mode is given up then the journal of it goes`() =
    test(stored) {
      journals.enter(AppMode.ONLINE)
      modes.saveMode(AppMode.NOT_SELECTED)

      journals.enter(AppMode.NOT_SELECTED)

      assertEquals(unreadView, view)
    }

  @Test
  fun `when the account becomes known late then the view names it and a change made on that view is taken`() =
    test(stored, account = null) {
      journals.enter(AppMode.ONLINE)
      assertEquals("online", view.owner)
      val before = view

      accounts.save(account("users/alice"))
      assertFalse(journal.send(newThought, "online"))
      advanceTimeBy(2.seconds)

      assertEquals(before.copy(owner = ALICE), view)
      assertTrue(journal.send(newThought, view.owner))
    }

  @Test
  fun `when another account is connected while the one before is unknown then nothing of that one shows under its name`() =
    test(stored, account = null) {
      journals.enter(AppMode.ONLINE)
      engineGate = CompletableDeferred()
      memos = emptyList()
      accounts.save(account("users/bob"))

      advanceTimeBy(2.seconds)
      assertEquals(unreadView.copy(owner = BOB), view)

      journals.enter(AppMode.ONLINE)
      assertEquals(unreadView.copy(owner = BOB), view)
    }

  @Test
  fun `when the records are read for a while then the pass ends after the read`() =
    test(stored) {
      journals.enter(AppMode.ONLINE)
      readGate = CompletableDeferred()
      inBackground { journal.synchronize() }
      clock.move(1.minutes)

      readGate.complete(Unit)

      assertEquals(read(thoughts(rain), ALICE), view)
    }

  // After a change

  @Test
  fun `when a change is written then the view has it before the answer and a pass starts at once`() =
    test(stored) {
      journals.enter(AppMode.ONLINE)
      engineGate = CompletableDeferred()

      assertTrue(journal.send(DeleteThought("c", "1", base = "Rain"), ALICE))

      assertEquals(emptyJournal, view.journal)
      assertEquals(SyncState.Running, view.state)
      assertEquals(2, syncs)
    }

  @Test
  fun `when several changes are written while a pass runs then one more pass takes them all`() =
    test(stored) {
      engineGate = CompletableDeferred()
      journals.enter(AppMode.ONLINE)
      repeat(3) { assertTrue(journal.send(newThought, ALICE)) }
      assertEquals(1, syncs)

      engineGate.complete(Unit)

      assertEquals(2, syncs)
      assertEquals(SyncState.Idle, view.state)
    }

  @Test
  fun `when a change is refused then no pass starts`() =
    test(stored) {
      journals.enter(AppMode.ONLINE)

      assertFalse(journal.send(DeleteThought("c", "gone", base = "Rain"), ALICE))
      assertFalse(journal.send(newThought, BOB))

      assertEquals(1, syncs)
    }

  @Test
  fun `when a read began before a change then it does not take the change from the view`() =
    test(stored) {
      journals.enter(AppMode.ONLINE)
      val seen = mutableListOf<Journal>()
      inBackground {
        journal.view
          .map { it.journal }
          .distinctUntilChanged()
          .collect { seen += it }
      }
      val slow = CompletableDeferred<Unit>()
      readGate = slow
      inBackground { journal.synchronize() }
      readGate = CompletableDeferred(Unit)
      inBackground { journal.send(DeleteThought("c", "1", base = "Rain"), ALICE) }

      slow.complete(Unit)

      assertEquals(listOf(thoughts(rain), emptyJournal), seen)
    }

  @Test
  fun `when a pass is asked for then the caller waits for its end`() =
    test {
      journals.enter(AppMode.ONLINE)
      engineGate = CompletableDeferred()
      val caller = inBackground { journal.synchronize() }
      assertTrue(caller.isActive)
      assertEquals(SyncState.Running, view.state)

      engineGate.complete(Unit)

      assertTrue(caller.isCompleted)
      assertEquals(SyncState.Idle, view.state)
    }

  private fun thoughts(vararg thoughts: Thought): Journal = journal(thoughts = thoughts.toList())

  private fun Setup.read(
    journal: Journal,
    owner: String,
  ): JournalView = JournalView(journal, owner, unsent = emptyList(), SyncState.Idle, loaded = true, meta = null, passEndedAt = clock.now())

  private fun test(
    vararg stored: Memo,
    mode: AppMode = AppMode.ONLINE,
    account: OnlineAccount? = account("users/alice"),
    block: suspend Setup.() -> Unit,
  ) = runTest { Setup(this, stored.toList(), mode, account).block() }

  private fun account(user: String) = OnlineAccount("https://a.example", ServerUser(user, createTime = null))

  /** The stores of the device and a server that waits for [engineGate]. */
  private class Setup(
    val scope: TestScope,
    var memos: List<Memo>,
    mode: AppMode,
    account: OnlineAccount?,
  ) {
    val modes = FakeAppModeRepository(mode)
    val accounts = FakeOnlineAccountStore(account)
    val clock = FakeClock()
    val engine = FakeSyncEngine()
    var engineGate = CompletableDeferred(Unit)
    var readGate = CompletableDeferred(Unit)
    var readFailure: Throwable? = null

    /** What a sync changes in the stores. */
    var onSync: () -> Unit = {}
    var reads = 0
      private set
    val syncs: Int get() = engine.performSyncCallCount
    val view: JournalView get() = journal.view.value

    private val appScope = scope.backgroundScope + UnconfinedTestDispatcher(scope.testScheduler)
    private val repository =
      object : MemosRepository {
        override suspend fun listMemos(): List<Memo> = error("The bridge reads what is stored")

        override suspend fun cachedMemos(): List<Memo> {
          reads++
          val read = memos
          readGate.await()
          readFailure?.let { throw it }
          return read
        }

        override suspend fun updateMemo(
          memo: Memo,
          content: String,
        ): Memo = error("Not used here")

        override suspend fun createMemo(content: String): Memo =
          Memo("memos/new${memos.size}", content, createTime = clock.now()).also { memos += it }

        override suspend fun deleteMemo(memo: Memo): String {
          memos = memos.filterNot { it.name == memo.name }
          return memo.name
        }
      }

    private val gatedEngine =
      object : SyncEngine by engine {
        override suspend fun performSync(): SyncResult {
          val result = engine.performSync()
          engineGate.await()
          onSync()
          return result
        }
      }

    val journal =
      bridgeTo(
        repository,
        modes = modes,
        accounts = accounts,
        engine = gatedEngine,
        clock = clock,
        scope = appScope,
      )
    val journals = journalsWith(journal, appScope)

    fun inBackground(block: suspend () -> Unit): Job = appScope.launch { block() }

    fun advanceTimeBy(duration: Duration) = scope.advanceTimeBy(duration)
  }
}
