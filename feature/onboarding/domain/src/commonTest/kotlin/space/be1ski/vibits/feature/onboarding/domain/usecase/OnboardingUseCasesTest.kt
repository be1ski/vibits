package space.be1ski.vibits.feature.onboarding.domain.usecase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.unreadView
import space.be1ski.vibits.feature.onboarding.data.HabitPresetsDataSourceImpl
import space.be1ski.vibits.feature.onboarding.data.OnboardingRepositoryImpl
import space.be1ski.vibits.feature.onboarding.domain.test.FakeOnboardingStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingUseCasesTest {
  private val store = FakeOnboardingStore(completed = false)
  private val unread = unreadView.copy(owner = "offline")
  private val offline = FakeJournalRepository(read(emptyJournal))
  private val journals = FakeJournals(of = { offline })
  private val repository = OnboardingRepositoryImpl(store, HabitPresetsDataSourceImpl(), journals)
  private val water = habitList("2026-12-30T08:00:00Z", "water" to "Water", "read" to "Read")

  @Test
  fun `when mark onboarding completed then persists completion`() =
    runTest {
      MarkOnboardingCompletedUseCase(repository)()

      assertTrue(store.isOnboardingCompleted())
    }

  @Test
  fun `when get habit presets then returns all presets`() =
    runTest {
      val presets = GetHabitPresetsUseCase(repository)().map { it.id }

      val ids = listOf("exercise", "water", "reading", "meditation", "walking", "learning", "no_sugar", "early_sleep", "custom")
      assertEquals(ids, presets)
    }

  // The first habit

  @Test
  fun `when the first habit is made then a new list without a base holds it from now on`() =
    runTest {
      assertTrue(createFirstHabit("Morning Exercise", HabitColor(0xFF2196F3L)).isSuccess)

      val exercise = Habit("morning_exercise", "Morning Exercise", "#2196F3")
      val command = PutHabitList("id 1", list = "id 2", since = moment("2026-12-31T10:00:00Z"), habits = listOf(exercise), base = null)
      assertEquals(listOf<Pair<Command, String?>>(command to "offline"), offline.sent)
    }

  @Test
  fun `when the clock stands between two seconds then the list begins with the whole one`() =
    runTest {
      val clock = FakeClock().apply { move(999.milliseconds) }

      assertTrue(createFirstHabit("Gym", DefaultHabitColor, clock = clock).isSuccess)

      assertEquals(moment("2026-12-31T10:00:00Z"), sentList().since)
    }

  @Test
  fun `when a habit is named then its label is one line and its id a lower case word`() {
    mapOf(
      "Gym\n" to ("gym" to "Gym"),
      "Gym " to ("gym" to "Gym"),
      "Gym\nLegs" to ("gym_legs" to "Gym Legs"),
      "Gym \r\n\r\n Legs\r\n" to ("gym_legs" to "Gym Legs"),
      "Read every day" to ("read_every_day" to "Read every day"),
      "Gym | evening" to ("gym_evening" to "Gym | evening"),
      "GYM" to ("gym" to "GYM"),
      "#habits/" to ("_habits/" to "#habits/"),
    ).forEach { (name, expected) ->
      runTest {
        offline.sent.clear()

        assertTrue(createFirstHabit(name, DefaultHabitColor).isSuccess, name)

        assertEquals(listOf(Habit(expected.first, expected.second, "#4CAF50")), sentList().habits, name)
      }
    }
  }

  @Test
  fun `when the days still have marks of a former habit of this name then the new one gets an id of its own`() =
    runTest {
      offline.view.value = read(journal(days = listOf(day("2026-12-30", "gym"))))

      assertTrue(createFirstHabit("Gym", DefaultHabitColor).isSuccess)

      assertEquals(listOf("gym_2"), sentList().habits.map { it.id })
    }

  @Test
  fun `when the name is blank then nothing is sent and the step fails`() =
    runTest {
      listOf("", " ", "\n").forEach { assertTrue(createFirstHabit(it, DefaultHabitColor).isFailure) }

      assertEquals(emptyList(), offline.sent)
    }

  @Test
  fun `when the first habit is not written then the step fails and can be made again`() =
    runTest {
      offline.isWritten = false
      assertTrue(createFirstHabit("Gym", DefaultHabitColor).isFailure)

      offline.isWritten = true
      assertTrue(createFirstHabit("Gym", DefaultHabitColor).isSuccess)
    }

  // The first check-in

  @Test
  fun `when the first check-in is made then the first habit of the list of that day is marked`() =
    runTest {
      offline.view.value = read(journal(lists = listOf(water)))

      assertTrue(createFirstCheckIn(LocalDate(2026, 12, 31)).isSuccess)

      val command = SetMarks("id 1", LocalDate(2026, 12, 31), listOf(Mark("water", done = true)))
      assertEquals(listOf<Pair<Command, String?>>(command to "offline"), offline.sent)
    }

  @Test
  fun `when that day has no habit then nothing is sent and the step fails`() =
    runTest {
      listOf(emptyJournal, journal(lists = listOf(water)), journal(lists = listOf(habitList("2026-12-01T08:00:00Z")))).forEach {
        offline.view.value = read(it)

        assertTrue(createFirstCheckIn(LocalDate(2026, 12, 15)).isFailure)
      }
      assertEquals(emptyList(), offline.sent)
    }

  @Test
  fun `when the first check-in is not written then the step fails and can be made again`() =
    runTest {
      offline.view.value = read(journal(lists = listOf(water)))
      offline.isWritten = false
      assertTrue(createFirstCheckIn(LocalDate(2026, 12, 31)).isFailure)

      offline.isWritten = true
      assertTrue(createFirstCheckIn(LocalDate(2026, 12, 31)).isSuccess)
    }

  @Test
  fun `when a step is cancelled then that is no failure`() =
    runTest {
      val closed = FakeJournals(of = { closedJournal })

      assertFailsWith<CancellationException> { createFirstHabit("Gym", DefaultHabitColor, closed) }
      assertFailsWith<CancellationException> { createFirstCheckIn(LocalDate(2026, 12, 31), closed) }
    }

  // Whether it is shown

  @Test
  fun `when the onboarding has ended once then it is not shown and nobody waits for the journal`() =
    runTest {
      store.markOnboardingCompleted()
      offline.view.value = unread

      assertFalse(shouldShow())
    }

  @Test
  fun `when the offline journal has no list then the onboarding is shown`() =
    runTest {
      assertTrue(shouldShow())

      offline.view.value = read(journal(days = listOf(day("2026-12-30", "gym"))))
      assertTrue(shouldShow())
    }

  @Test
  fun `when the offline journal has a list then the onboarding is not shown`() =
    runTest {
      offline.view.value = read(journal(lists = listOf(water)))

      assertFalse(shouldShow())
    }

  @Test
  fun `when the offline journal is not read yet then the answer waits for it`() {
    mapOf(read(emptyJournal) to true, read(journal(lists = listOf(water))) to false).forEach { (view, isShown) ->
      runTest {
        offline.view.value = unread
        val answer = async { shouldShow() }
        assertWaits(answer::isCompleted)

        offline.view.value = view

        assertEquals(isShown, answer.await())
      }
    }
  }

  @Test
  fun `when the offline journal cannot be read then the onboarding is not shown`() =
    runTest {
      offline.view.value = unread.copy(state = SyncState.Unreadable)

      assertFalse(shouldShow())
    }

  @Test
  fun `when the journal of another mode is still the current one then its lists say nothing`() =
    runTest {
      val online = FakeJournalRepository(read(journal(lists = listOf(water))).copy(owner = "online"))
      val journals = FakeJournals(of = { if (it == AppMode.ONLINE) online else offline }, mode = AppMode.ONLINE)
      val repository = OnboardingRepositoryImpl(store, HabitPresetsDataSourceImpl(), journals)
      val answer = async { ShouldShowOnboardingUseCase(repository)() }
      assertWaits(answer::isCompleted)
      online.view.value = online.view.value.copy(state = SyncState.Unreadable, loaded = false)
      assertWaits(answer::isCompleted)

      journals.enter(AppMode.OFFLINE)

      assertTrue(answer.await())
    }

  private fun TestScope.assertWaits(isCompleted: () -> Boolean) {
    runCurrent()
    assertFalse(isCompleted())
  }

  private suspend fun shouldShow(): Boolean = ShouldShowOnboardingUseCase(repository)()

  private suspend fun createFirstHabit(
    name: String,
    color: HabitColor,
    journals: Journals = this.journals,
    clock: FakeClock = FakeClock(),
  ): Result<Unit> {
    var ids = 0
    return CreateFirstHabitUseCase(journals, newId = { "id ${++ids}" }, clock)(name, color)
  }

  private suspend fun createFirstCheckIn(
    date: LocalDate,
    journals: Journals = this.journals,
  ): Result<Unit> = CreateFirstCheckInUseCase(journals, newId = { "id 1" })(date)

  private fun sentList(): PutHabitList = offline.sent.single().first as PutHabitList

  private fun read(journal: Journal): JournalView = unread.copy(journal = journal, state = SyncState.Idle, loaded = true)

  private val closedJournal =
    object : JournalRepository by FakeJournalRepository(read(journal(lists = listOf(water)))) {
      override suspend fun send(
        command: Command,
        owner: String?,
      ): Boolean = throw CancellationException("Closed")
    }
}
