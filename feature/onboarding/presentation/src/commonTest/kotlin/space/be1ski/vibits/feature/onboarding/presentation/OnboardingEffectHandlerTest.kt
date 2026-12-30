package space.be1ski.vibits.feature.onboarding.presentation
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.memos.domain.usecase.CreateMemoUseCase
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
      val memosRepo =
        FakeMemosRepository().apply {
          createMemoResult = Result.success(Memo("memos/1", "content"))
        }
      val handler = createHandler(memosRepository = memosRepo)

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
      val failure = IllegalStateException("quoted Morning Exercise")

      createHandler()(command).toList()
      createHandler(FakeMemosRepository().apply { createMemoResult = Result.failure(failure) })(command).toList()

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
      val memosRepo =
        FakeMemosRepository().apply {
          createMemoResult = Result.failure(Exception("Network error"))
        }
      val handler = createHandler(memosRepository = memosRepo)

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
      val memosRepo =
        FakeMemosRepository().apply {
          cachedMemosResult =
            listOf(
              Memo(
                name = "memos/1",
                content = "#habits/config\nWater | #habits/water",
                createTime = LocalDate(2026, 1, 28).atStartOfDayIn(TimeZone.UTC),
              ),
            )
          createMemoResult = Result.success(Memo("memos/2", "daily"))
        }
      val handler = createHandler(memosRepository = memosRepo)

      val actions = handler(OnboardingEffect.Command.MarkFirstCheckIn).toList()

      assertEquals(listOf(OnboardingAction.Completion.FirstCheckInCreated), actions)
    }

  @Test
  fun `when the check-in write fails then emits FirstCheckInFailed and the retry emits FirstCheckInCreated`() =
    runTest {
      val memosRepo =
        FakeMemosRepository().apply {
          cachedMemosResult =
            listOf(
              Memo(
                name = "memos/1",
                content = "#habits/config\nWater | #habits/water",
                createTime = LocalDate(2026, 1, 28).atStartOfDayIn(TimeZone.UTC),
              ),
            )
          createMemoResult = Result.failure(Exception("Disk is full"))
        }
      val handler = createHandler(memosRepository = memosRepo)

      val failed = handler(OnboardingEffect.Command.MarkFirstCheckIn).toList()

      assertEquals(listOf<OnboardingAction>(OnboardingAction.Completion.FirstCheckInFailed), failed)
      assertEquals(1, memosRepo.createMemoCalls)

      memosRepo.createMemoResult = Result.success(Memo("memos/2", "daily"))
      val retried = handler(OnboardingEffect.Command.MarkFirstCheckIn).toList()

      assertEquals(listOf<OnboardingAction>(OnboardingAction.Completion.FirstCheckInCreated), retried)
      assertEquals(2, memosRepo.createMemoCalls)
    }

  private fun createHandler(memosRepository: FakeMemosRepository = FakeMemosRepository()): OnboardingEffectHandler {
    val onboardingStore = FakeOnboardingStore()
    val presetsDataSource = HabitPresetsDataSourceImpl()
    val repository = OnboardingRepositoryImpl(onboardingStore, presetsDataSource, memosRepository)

    return OnboardingEffectHandler(
      presetsHandler =
        OnboardingPresetsEffectHandler(
          getHabitPresets = GetHabitPresetsUseCase(repository),
        ),
      setupHandler =
        OnboardingSetupEffectHandler(
          createFirstHabit = CreateFirstHabitUseCase(CreateMemoUseCase(memosRepository)),
          createFirstCheckIn = CreateFirstCheckInUseCase(memosRepository, SaveDailyHabitMemoUseCase(memosRepository) { _, _, _ -> null }),
        ),
      completionHandler =
        OnboardingCompletionEffectHandler(
          markOnboardingCompleted = MarkOnboardingCompletedUseCase(repository),
        ),
    )
  }
}
