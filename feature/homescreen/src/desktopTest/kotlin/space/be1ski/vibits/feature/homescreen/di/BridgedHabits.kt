package space.be1ski.vibits.feature.homescreen.di

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.feature.auth.domain.repository.OnlineAccountStore
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.habits.di.HabitsDependencies
import space.be1ski.vibits.feature.habits.domain.repository.DailyMarksQueue
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsSendEffectHandler
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.presentation.testHabitsReducer
import space.be1ski.vibits.feature.journal.data.JournalsImpl
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.mode.domain.repository.AppModeRepository
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.LoadAppModeUseCase
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncEngine
import kotlin.time.Clock

/** The bridge, and what came to it beside what it made of that. */
internal class RecordingBridge(
  private val bridge: MemosJournal,
) : JournalRepository by bridge {
  /** Each change with its owner. */
  val sent = mutableListOf<Pair<Command, String?>>()

  fun ownerIn(mode: AppMode): String? = bridge.ownerIn(mode)

  /** The app of a test can be in any mode, and the bridge takes only what belongs to Online. */
  override suspend fun send(
    command: Command,
    owner: String?,
  ): Boolean {
    sent += command to owner
    return bridge.send(command, ownerIn(AppMode.ONLINE))
  }
}

internal fun bridgeTo(
  repository: MemosRepository,
  queue: DailyMarksQueue = DailyMarksQueue { _, _, _ -> null },
  modes: AppModeRepository = FakeAppModeRepository(AppMode.ONLINE),
  accounts: OnlineAccountStore = FakeOnlineAccountStore(),
  engine: SyncEngine = FakeSyncEngine(),
  clock: Clock = FakeClock(),
  scope: CoroutineScope = CoroutineScope(Dispatchers.Unconfined),
) = MemosJournal(
  StoredMemos(repository, SaveDailyHabitMemoUseCase(repository, queue)),
  engine,
  LoadAppModeUseCase(modes),
  accounts,
  clock,
  scope,
)

/** Online is [bridge]. The other modes have nothing to show. */
internal fun journalsWith(
  bridge: MemosJournal,
  scope: CoroutineScope,
): Journals =
  BridgeJournals(bridge, JournalsImpl(bridge, FakeJournalRepository(), { FakeJournalRepository() }, scope, AppMode.NOT_SELECTED))

internal fun habitsOver(journal: JournalRepository): HabitsDependencies {
  var ids = 0
  return HabitsDependencies(
    buildActivityDataUseCase = BuildActivityDataUseCase(BuildDayDataUseCase()),
    journals = FakeJournals(of = { journal }),
    newId = { "id ${++ids}" },
    clock = FakeClock(),
  )
}

/** This state after [actions]: what they send goes to [journal], and its answers come back as in the real feature. */
internal fun HabitsState.after(
  actions: List<HabitsAction>,
  journal: JournalRepository,
): HabitsState =
  runBlocking {
    val handler = HabitsSendEffectHandler(FakeJournals(of = { journal }))
    val waiting = ArrayDeque(actions)
    var state = this@after
    while (waiting.isNotEmpty()) {
      val (next, effects) = testHabitsReducer(waiting.removeFirst(), state)
      state = next
      effects.commands.filterIsInstance<HabitsEffect.Send>().forEach { waiting += handler(it).toList() }
    }
    state
  }
