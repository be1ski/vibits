package space.be1ski.vibits.feature.homescreen.di

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
import space.be1ski.vibits.feature.habits.domain.listedHabits
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.habits.domain.toHabitConfigs
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.journal.domain.DEMO_OWNER
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import space.be1ski.vibits.feature.journal.domain.unreadView
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.PostTags
import space.be1ski.vibits.feature.memos.domain.model.isConfigPost
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.mode.domain.usecase.LoadAppModeUseCase

private const val TAG = "MemosJournal"
private const val UNKNOWN_ACCOUNT = "online"

/** Carries the changes of the screens to the memos of the mode the app is in. Nobody reads its [view] yet. */
@SingleIn(AppScope::class)
@Inject
class MemosJournal(
  memosRepository: MemosRepository,
  saveDailyHabitMemo: SaveDailyHabitMemoUseCase,
  private val loadAppMode: LoadAppModeUseCase,
  private val onlineAccountStore: OnlineAccountStore,
) : JournalRepository {
  private val writer = MemoWriter(memosRepository, saveDailyHabitMemo)

  override val view: StateFlow<JournalView> = MutableStateFlow(unreadView)

  /** Whose data [mode] shows now; null while no mode is chosen. */
  fun ownerIn(mode: AppMode): String? =
    when (mode) {
      AppMode.OFFLINE -> OFFLINE_OWNER
      AppMode.DEMO -> DEMO_OWNER
      AppMode.ONLINE -> onlineAccountStore.load()?.let(::wordOf) ?: UNKNOWN_ACCOUNT
      AppMode.NOT_SELECTED -> null
    }

  override suspend fun send(
    command: Command,
    owner: String?,
  ): Boolean =
    runSuspendCatching {
      val isOwn = owner != null && owner == ownerIn(loadAppMode())
      if (!isOwn) Log.w(TAG, "Refused a change that was made on other data")
      isOwn && writer.write(command)
    }.onFailure { Log.e(TAG, "Failed to write a change", it) }
      .getOrDefault(false)

  override suspend fun synchronize() = Unit

  override suspend fun sendAgain(commandId: String) = Unit

  override suspend fun replace(
    commandId: String,
    command: Command,
  ): Boolean = false

  override suspend fun discard(commandId: String) = Unit

  override suspend fun dropCopy(): Boolean = true
}

/** The bridge in every mode: the memos behind it change with the mode themselves. */
internal class BridgeJournals(
  bridge: MemosJournal,
) : Journals {
  override val current: StateFlow<JournalRepository> = MutableStateFlow(bridge)

  override fun enter(mode: AppMode) = Unit
}

/** Finds what a change is about among the memos and writes it there. */
private class MemoWriter(
  private val memosRepository: MemosRepository,
  private val saveDailyHabitMemo: SaveDailyHabitMemoUseCase,
) {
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

  private suspend fun memoOf(id: String): Memo? = memosRepository.cachedMemos().find { it.journalId == id }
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
