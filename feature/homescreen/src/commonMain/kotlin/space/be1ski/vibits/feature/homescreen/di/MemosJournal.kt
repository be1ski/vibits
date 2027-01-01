package space.be1ski.vibits.feature.homescreen.di

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.ElapsedCommand
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.repository.OnlineAccountStore
import space.be1ski.vibits.feature.habits.domain.buildHabitsConfigContentFromList
import space.be1ski.vibits.feature.habits.domain.journalId
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.habits.domain.listedHabits
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.habits.domain.toHabitConfigs
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.journal.domain.DEMO_OWNER
import space.be1ski.vibits.feature.journal.domain.JournalLogTags
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.unreadView
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.domain.model.PostTags
import space.be1ski.vibits.feature.memos.domain.model.isConfigPost
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.mode.domain.usecase.LoadAppModeUseCase
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

private const val TAG = JournalLogTags.JOURNAL
private const val UNKNOWN_ACCOUNT = "online"
private val ACCOUNT_LOOK_INTERVAL = 1.seconds
private const val UNAUTHORIZED = 401
private const val FORBIDDEN = 403

/** The memos of the mode the app is in, as the journal the screens read and write. */
@SingleIn(AppScope::class)
@Inject
class MemosJournal(
  private val memos: StoredMemos,
  private val syncEngine: SyncEngine,
  private val loadAppMode: LoadAppModeUseCase,
  private val onlineAccountStore: OnlineAccountStore,
  private val clock: Clock,
  private val appScope: CoroutineScope,
) : JournalRepository {
  private val shown = MutableStateFlow(unreadView)
  private var stay: Stay? = null

  override val view: StateFlow<JournalView> = shown.asStateFlow()

  /** Whose data [mode] shows now; null while no mode is chosen. */
  fun ownerIn(mode: AppMode): String? =
    when (mode) {
      AppMode.OFFLINE -> OFFLINE_OWNER
      AppMode.DEMO -> DEMO_OWNER
      AppMode.ONLINE -> onlineAccountStore.load()?.let(::wordOf) ?: UNKNOWN_ACCOUNT
      AppMode.NOT_SELECTED -> null
    }

  /** Until the first call this journal reads nothing. */
  fun enter(mode: AppMode) {
    val owner = ownerIn(mode)
    shown.update { if (it.owner == owner) it.copy(state = SyncState.Running) else unreadView.copy(owner = owner) }
    stay = if (mode == AppMode.NOT_SELECTED) null else Stay(mode)
    stay?.begin()
  }

  override suspend fun send(
    command: Command,
    owner: String?,
  ): Boolean {
    val isWritten =
      runSuspendCatching {
        val isOwn = owner != null && owner == ownerIn(loadAppMode())
        if (!isOwn) Log.w(TAG, "Refused a change that was made on other data")
        isOwn && memos.write(command)
      }.onFailure { Log.e(TAG, "Failed to write a change", it) }
        .getOrDefault(false)
    // Also after a failure: of two records the first can be written
    stay?.showStored()
    if (isWritten) stay?.startPass()
    return isWritten
  }

  override suspend fun synchronize() {
    stay?.startPass()?.join()
  }

  override suspend fun sendAgain(commandId: String) = Unit

  override suspend fun replace(
    commandId: String,
    command: Command,
  ): Boolean = false

  override suspend fun discard(commandId: String) = Unit

  override suspend fun dropCopy(): Boolean = true

  /** From one [enter] to the next. What it reads after that is dropped. */
  private inner class Stay(
    private val mode: AppMode,
  ) {
    private val passTurn = Mutex()
    private val readTurn = Mutex()

    /** Asked for and not begun: it will take what was written until then. */
    private var nextPass: Job? = null

    /** The stored mode can be another one already: the memos are then those of it. */
    private val isCurrent: Boolean get() = stay === this && loadAppMode() == mode

    fun begin() {
      appScope.launch {
        if (mode == AppMode.ONLINE) showStored()
        startPass()
      }
      if (mode == AppMode.ONLINE && onlineAccountStore.load() == null) appScope.launch { enterWithLateAccount() }
    }

    fun startPass(): Job =
      nextPass ?: appScope
        .launch(start = CoroutineStart.LAZY) {
          passTurn.withLock {
            nextPass = null
            if (isCurrent) pass()
          }
        }.also {
          nextPass = it
          it.start()
        }

    private suspend fun pass() {
      shown.update { it.copy(state = SyncState.Running) }
      val result = if (mode == AppMode.ONLINE) syncEngine.performSync() else null
      showStored(
        when (result) {
          null, is SyncResult.Success -> Synced(SyncState.Idle, isStored = true)
          is SyncResult.Error -> Synced(stateAfter(result.exception), isStored = result.memos != null)
          is SyncResult.NoCredentials -> Synced(SyncState.Key, isStored = false)
        },
      )
    }

    /**
     * In turn, so that an older read never comes after a newer one.
     * @param synced ends a pass
     */
    suspend fun showStored(synced: Synced? = null) =
      readTurn.withLock {
        if (!isCurrent) return@withLock
        val stored =
          runSuspendCatching { memos.all() }
            .onFailure { Log.e(TAG, "Failed to read the stored memos", it) }
            .getOrNull()
        if (!isCurrent) return@withLock
        shown.update { it.with(stored, synced) }
        if (synced != null) Log.i(TAG, "A pass ended: ${shown.value.state}")
      }

    private fun JournalView.with(
      stored: List<Memo>?,
      synced: Synced?,
    ): JournalView {
      // An empty store says nothing about an account whose server was not asked yet
      val isRead = stored != null && (loaded || stored.isNotEmpty() || synced?.isStored == true)
      val read = if (stored != null && isRead) copy(journal = journalOf(stored), loaded = true) else this
      if (synced == null) return read
      val state = if (stored == null && synced.state == SyncState.Idle) SyncState.Unreadable else synced.state
      return read.copy(state = state, passEndedAt = clock.now())
    }

    /**
     * The start asks the server for an unknown account, a check in the settings does too, and neither tells this journal.
     * It can also be that of another pair, which was just saved: nothing of what shows is taken over.
     */
    private suspend fun enterWithLateAccount() {
      while (isCurrent && onlineAccountStore.load() == null) delay(ACCOUNT_LOOK_INTERVAL)
      if (isCurrent) enter(mode)
    }
  }
}

/** What a sync left. [isStored]: the memos of the server are in the store, or there is no server. */
private class Synced(
  val state: SyncState,
  val isStored: Boolean,
)

private fun stateAfter(failure: Throwable?): SyncState =
  when ((failure as? MemosHttpException)?.statusCode) {
    UNAUTHORIZED, FORBIDDEN -> SyncState.Key
    else -> SyncState.NoConnection
  }

/** The bridge in every mode: the memos behind it change with the mode themselves. */
internal class BridgeJournals(
  private val bridge: MemosJournal,
) : Journals {
  override val current: StateFlow<JournalRepository> = MutableStateFlow(bridge)

  override fun enter(mode: AppMode) = bridge.enter(mode)
}

/** Reads the memos, finds what a change is about among them and writes it there. */
@Inject
class StoredMemos(
  private val memosRepository: MemosRepository,
  private val saveDailyHabitMemo: SaveDailyHabitMemoUseCase,
) {
  suspend fun all(): List<Memo> = memosRepository.cachedMemos()

  /** False: nothing stands there any more that the change was made on, or a write failed. */
  suspend fun write(command: Command): Boolean =
    when (command) {
      is SetMarks -> setMarks(command)
      is PutHabitList -> if (command.since != null) create(contentOf(command.habits)) else editList(command)
      is DeleteHabitList -> memoOfList(command.list, command.base)?.let { memosRepository.deleteMemo(it) } != null
      is PutThought -> if (command.base == null) create(command.text) else editThought(command)
      is DeleteThought -> memoOfThought(command.thought, command.base)?.let { memosRepository.deleteMemo(it) } != null
      is ElapsedCommand -> false
    }

  private suspend fun setMarks(command: SetMarks): Boolean {
    val marks = command.marks.associate { tagOf(it.habit) to it.done }
    return saveDailyHabitMemo(command.date, marks, isDeleteConfirmed = true).none { it is SaveDailyMemoResult.Error }
  }

  private suspend fun create(content: String): Boolean {
    memosRepository.createMemo(content)
    return true
  }

  private suspend fun editList(command: PutHabitList): Boolean =
    memoOfList(command.list, command.base)?.let { memosRepository.updateMemo(it, contentOf(command.habits)) } != null

  private suspend fun editThought(command: PutThought): Boolean =
    memoOfThought(command.thought, command.base)?.let { memosRepository.updateMemo(it, command.text) } != null

  private suspend fun memoOfList(
    id: String,
    base: List<Habit>?,
  ): Memo? = memoOf(id)?.takeIf { it.isConfigPost && listedHabits(it) == base }

  /** With [base] for its text, by which the sync tells whether the server has changed it since. */
  private suspend fun memoOfThought(
    id: String,
    base: String?,
  ): Memo? = base?.let { memoOf(id)?.copy(content = it) }

  private suspend fun memoOf(id: String): Memo? = all().find { it.journalId == id }
}

/** A user who was made anew under the same name is another one. */
private fun wordOf(account: OnlineAccount): String =
  listOfNotNull(account.baseUrl, account.user.name, account.user.createTime).joinToString(" ")

/** Fails for an old id with a bar: it would be read back as another one, and the habit would lose its marks. */
private fun contentOf(habits: List<Habit>): String {
  val content = buildHabitsConfigContentFromList(habits.toHabitConfigs().map { it.copy(tag = tagOf(it.tag)) })
  check(listedHabits(Memo(content = content)).map { it.id } == habits.map { it.id }) { "The ids of the habits would change" }
  return content
}

/** A mark or a habit under its bare id would not be read back. */
private fun tagOf(habit: String): String = PostTags.HABITS_PREFIX + habit
