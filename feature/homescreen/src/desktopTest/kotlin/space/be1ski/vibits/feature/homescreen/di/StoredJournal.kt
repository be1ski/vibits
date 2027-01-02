package space.be1ski.vibits.feature.homescreen.di

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.feature.habits.di.HabitsDependencies
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsSendEffectHandler
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.presentation.testHabitsReducer
import space.be1ski.vibits.feature.journal.data.DocumentName
import space.be1ski.vibits.feature.journal.data.Documents
import space.be1ski.vibits.feature.journal.data.LocalJournal
import space.be1ski.vibits.feature.journal.data.MemoryDocuments
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals

/** Keeps the document in memory. What [beforeWrite] throws is a failure of the disk. */
internal class TestDocuments(
  private val kept: Documents = MemoryDocuments(),
) : Documents by kept {
  var beforeWrite: suspend () -> Unit = {}

  override suspend fun write(
    name: DocumentName,
    text: String,
  ) {
    beforeWrite()
    kept.write(name, text)
  }
}

/** The journal that the app has in Offline, and what came to it, each change with its owner. */
internal class StoredJournal(
  val documents: TestDocuments,
  private val journal: LocalJournal,
) : JournalRepository by journal {
  val sent = mutableListOf<Pair<Command, String?>>()
  val stored: Journal get() = view.value.journal

  override suspend fun send(
    command: Command,
    owner: String?,
  ): Boolean {
    sent += command to owner
    return journal.send(command, owner)
  }
}

/** With [journal] on the disk, and read. */
internal fun storedJournal(
  journal: Journal,
  owner: String,
): StoredJournal =
  runBlocking {
    val documents = TestDocuments()
    documents.write(DocumentName.OFFLINE, Json.encodeToString(journal))
    StoredJournal(documents, LocalJournal(documents, owner, asksConflicts = true)).also { it.synchronize() }
  }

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
