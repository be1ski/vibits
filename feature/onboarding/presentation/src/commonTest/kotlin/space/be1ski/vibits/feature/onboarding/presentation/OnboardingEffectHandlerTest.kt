package space.be1ski.vibits.feature.onboarding.presentation

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.unreadView
import space.be1ski.vibits.feature.onboarding.data.HabitPresetsDataSourceImpl
import space.be1ski.vibits.feature.onboarding.data.OnboardingRepositoryImpl
import space.be1ski.vibits.feature.onboarding.domain.test.FakeOnboardingStore
import space.be1ski.vibits.feature.onboarding.domain.usecase.CreateFirstCheckInUseCase
import space.be1ski.vibits.feature.onboarding.domain.usecase.CreateFirstHabitUseCase
import space.be1ski.vibits.feature.onboarding.domain.usecase.GetHabitPresetsUseCase
import space.be1ski.vibits.feature.onboarding.domain.usecase.MarkOnboardingCompletedUseCase
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingCompletionEffectHandler
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingEffect
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingEffectHandler
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingPresetsEffectHandler
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingSetupEffectHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OnboardingEffectHandlerTest {
  private val water = habitList("2026-01-28T12:00:00Z", "water" to "Water")
  private val offline =
    FakeJournalRepository(
      unreadView.copy(journal = journal(lists = listOf(water)), owner = "offline", state = SyncState.Idle, loaded = true),
    )

  @Test
  fun `when LoadPresets then emits PresetsLoaded with presets`() =
    runTest {
      val handler = createHandler()

      val actions = handler(OnboardingEffect.Command.LoadPresets).toList()

      assertEquals(1, actions.size)
      assertTrue(actions[0] is OnboardingAction.Preset.PresetsLoaded)
      val presetsLoaded = actions[0] as OnboardingAction.Preset.PresetsLoaded
      assertEquals(9, presetsLoaded.presets.size)
    }

  @Test
  fun `when CreateFirstHabit succeeds then emits HabitCreated`() =
    runTest {
      val handler = createHandler()

      val actions =
        handler(
          OnboardingEffect.Command.CreateFirstHabit(
            name = "Morning Exercise",
            presetId = "custom",
            color = DefaultHabitColor,
          ),
        ).toList()

      assertEquals(listOf(OnboardingAction.Habit.HabitCreated), actions)
    }

  @Test
  fun `when CreateFirstHabit succeeds or fails then the log has no name of the habit`() =
    runTest {
      Log.clear()
      val command = OnboardingEffect.Command.CreateFirstHabit(name = "Morning Exercise", presetId = "custom", color = DefaultHabitColor)

      createHandler()(command).toList()
      createHandler(offline.apply { isWritten = false })(command).toList()

      assertEquals(
        listOf(
          "Creating first habit",
          "Habit created successfully",
          "Creating first habit",
          "Failed to create habit: IllegalStateException",
        ),
        Log.logs.map { it.message }.reversed(),
      )
    }

  @Test
  fun `when CreateFirstHabit fails then emits HabitCreationFailed`() =
    runTest {
      val handler = createHandler(offline.apply { isWritten = false })

      val actions =
        handler(
          OnboardingEffect.Command.CreateFirstHabit(
            name = "Exercise",
            presetId = "custom",
            color = DefaultHabitColor,
          ),
        ).toList()

      assertEquals(listOf<OnboardingAction>(OnboardingAction.Habit.HabitCreationFailed), actions)
    }

  @Test
  fun `when MarkOnboardingCompleted then emits no actions`() =
    runTest {
      val handler = createHandler()

      val actions = handler(OnboardingEffect.Command.MarkOnboardingCompleted).toList()

      assertTrue(actions.isEmpty())
    }

  @Test
  fun `when MarkFirstCheckIn succeeds then emits FirstCheckInCreated`() =
    runTest {
      val handler = createHandler()

      val actions = handler(OnboardingEffect.Command.MarkFirstCheckIn).toList()

      assertEquals(listOf(OnboardingAction.Completion.FirstCheckInCreated), actions)
    }

  @Test
  fun `when the check-in write fails then emits FirstCheckInFailed and the retry emits FirstCheckInCreated`() =
    runTest {
      val handler = createHandler(offline.apply { isWritten = false })

      val failed = handler(OnboardingEffect.Command.MarkFirstCheckIn).toList()

      assertEquals(listOf<OnboardingAction>(OnboardingAction.Completion.FirstCheckInFailed), failed)
      assertEquals(1, offline.sent.size)

      offline.isWritten = true
      val retried = handler(OnboardingEffect.Command.MarkFirstCheckIn).toList()

      assertEquals(listOf<OnboardingAction>(OnboardingAction.Completion.FirstCheckInCreated), retried)
      assertEquals(2, offline.sent.size)
    }

  private fun createHandler(journal: FakeJournalRepository = offline): OnboardingEffectHandler {
    val onboardingStore = FakeOnboardingStore()
    val presetsDataSource = HabitPresetsDataSourceImpl()
    val journals = FakeJournals(of = { journal })
    val repository = OnboardingRepositoryImpl(onboardingStore, presetsDataSource, journals)

    return OnboardingEffectHandler(
      presetsHandler =
        OnboardingPresetsEffectHandler(
          getHabitPresets = GetHabitPresetsUseCase(repository),
        ),
      setupHandler =
        OnboardingSetupEffectHandler(
          createFirstHabit = CreateFirstHabitUseCase(journals, newId = { "id" }, FakeClock()),
          createFirstCheckIn = CreateFirstCheckInUseCase(journals, newId = { "id" }),
        ),
      completionHandler =
        OnboardingCompletionEffectHandler(
          markOnboardingCompleted = MarkOnboardingCompletedUseCase(repository),
        ),
    )
  }
}
