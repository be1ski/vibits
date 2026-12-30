package space.be1ski.vibits.feature.onboarding.domain.usecase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.habits.domain.parseConfigFromContent
import space.be1ski.vibits.feature.habits.domain.repository.DailyMarksQueue
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.memos.domain.usecase.CreateMemoUseCase
import space.be1ski.vibits.feature.onboarding.data.HabitPresetsDataSourceImpl
import space.be1ski.vibits.feature.onboarding.data.OnboardingRepositoryImpl
import space.be1ski.vibits.feature.onboarding.domain.test.FakeOnboardingStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OnboardingUseCasesTest {
  @Test
  fun `when mark onboarding completed then persists completion`() =
    runTest {
      val store = FakeOnboardingStore(completed = false)
      val dataSource = HabitPresetsDataSourceImpl()
      val memosRepository = FakeMemosRepository()
      val repository = OnboardingRepositoryImpl(store, dataSource, memosRepository)
      val markCompleted = MarkOnboardingCompletedUseCase(repository)

      markCompleted()

      assertTrue(store.isOnboardingCompleted())
    }

  @Test
  fun `when get habit presets then returns all presets`() =
    runTest {
      val store = FakeOnboardingStore()
      val dataSource = HabitPresetsDataSourceImpl()
      val memosRepository = FakeMemosRepository()
      val repository = OnboardingRepositoryImpl(store, dataSource, memosRepository)
      val useCase = GetHabitPresetsUseCase(repository)

      val result = useCase()

      assertEquals(9, result.size)
      assertTrue(result.any { it.id == "exercise" })
      assertTrue(result.any { it.id == "water" })
      assertTrue(result.any { it.id == "reading" })
      assertTrue(result.any { it.id == "meditation" })
      assertTrue(result.any { it.id == "walking" })
      assertTrue(result.any { it.id == "learning" })
      assertTrue(result.any { it.id == "no_sugar" })
      assertTrue(result.any { it.id == "early_sleep" })
      assertTrue(result.any { it.id == "custom" })
    }

  @Test
  fun `when create first habit then creates habits config memo`() =
    runTest {
      val memosRepository =
        FakeMemosRepository().apply {
          createMemoResult = Result.success(Memo("memos/1", "content"))
        }
      val createMemo = CreateMemoUseCase(memosRepository)
      val useCase = CreateFirstHabitUseCase(createMemo)

      val result = useCase("Morning Exercise", DefaultHabitColor)

      assertTrue(result.isSuccess)
      assertEquals(1, memosRepository.createMemoCalls)
      val createdContent = memosRepository.lastCreatedContent
      assertTrue(createdContent.contains("#habits/config"))
      assertTrue(createdContent.contains("Morning Exercise"))
      assertTrue(createdContent.contains("#habits/morning_exercise"))
      assertTrue(createdContent.contains("#4CAF50"))
    }

  @Test
  fun `when create first habit with custom color then includes color in content`() =
    runTest {
      val memosRepository =
        FakeMemosRepository().apply {
          createMemoResult = Result.success(Memo("memos/1", "content"))
        }
      val createMemo = CreateMemoUseCase(memosRepository)
      val useCase = CreateFirstHabitUseCase(createMemo)

      val result = useCase("Exercise", HabitColor(0xFF2196F3L))

      assertTrue(result.isSuccess)
      val createdContent = memosRepository.lastCreatedContent
      assertTrue(createdContent.contains("#2196F3"), "Expected #2196F3 in content: $createdContent")
    }

  @Test
  fun `when create first check-in with existing habit then creates daily post with first habit checked`() =
    runTest {
      val habitConfigContent = "#habits/config\nWater | #habits/water"
      val configCreateTime = LocalDate(2026, 1, 28).atStartOfDayIn(TimeZone.UTC)
      val memosRepository =
        FakeMemosRepository().apply {
          cachedMemosResult =
            listOf(
              Memo(
                name = "memos/1",
                content = habitConfigContent,
                createTime = configCreateTime,
              ),
            )
          createMemoResult = Result.success(Memo("memos/2", "daily content"))
        }
      val useCase = firstCheckIn(memosRepository)

      val result = useCase(LocalDate(2026, 1, 29))

      assertTrue(result.isSuccess, "Expected success but got $result")
      assertEquals(1, memosRepository.createMemoCalls)
      val createdContent = memosRepository.lastCreatedContent
      assertTrue(createdContent.contains("#habits/daily"))
      assertTrue(createdContent.contains("2026-01-29"))
      assertTrue(createdContent.contains("#habits/water"))
    }

  @Test
  fun `when the first check-in is made in a mode with a queue then its mark is queued and no memo is written`() =
    runTest {
      val memosRepository = repositoryWithWaterHabit()
      val queued = mutableListOf<Pair<LocalDate, Map<String, Boolean>>>()
      val useCase =
        firstCheckIn(memosRepository) { date, marks, _ ->
          queued += date to marks
          listOf(SaveDailyMemoResult.Created(Memo("memos/day", "the text the queue shows")))
        }

      val result = useCase(LocalDate(2026, 1, 29))

      assertTrue(result.isSuccess, "Expected success but got $result")
      assertEquals(listOf(LocalDate(2026, 1, 29) to mapOf("#habits/water" to true)), queued)
      assertEquals(0, memosRepository.createMemoCalls)
    }

  @Test
  fun `when the first check-in cannot be saved then returns the exception of the write`() =
    runTest {
      val failure = Exception("disk full")
      val memosRepository = repositoryWithWaterHabit().apply { createMemoResult = Result.failure(failure) }

      val result = firstCheckIn(memosRepository)(LocalDate(2026, 1, 29))

      assertSame(failure, result.exceptionOrNull())
    }

  @Test
  fun `when the first check-in fails without an exception then returns the message`() =
    runTest {
      val failed = listOf(SaveDailyMemoResult.Error("not saved", exception = null))

      val result = firstCheckIn(repositoryWithWaterHabit()) { _, _, _ -> failed }(LocalDate(2026, 1, 29))

      assertEquals("not saved", result.exceptionOrNull()?.message)
    }

  private fun repositoryWithWaterHabit() =
    FakeMemosRepository().apply {
      cachedMemosResult =
        listOf(
          Memo(
            name = "memos/1",
            content = "#habits/config\nWater | #habits/water",
            createTime = LocalDate(2026, 1, 28).atStartOfDayIn(TimeZone.UTC),
          ),
        )
    }

  private fun firstCheckIn(
    memosRepository: MemosRepository,
    queue: DailyMarksQueue = DailyMarksQueue { _, _, _ -> null },
  ) = CreateFirstCheckInUseCase(memosRepository, SaveDailyHabitMemoUseCase(memosRepository, queue))

  @Test
  fun `when create first check-in without habits then returns error`() =
    runTest {
      val memosRepository = FakeMemosRepository().apply { cachedMemosResult = emptyList() }
      val useCase = firstCheckIn(memosRepository)

      val result = useCase(LocalDate(2026, 1, 29))

      assertTrue(result.isFailure)
      assertEquals(0, memosRepository.createMemoCalls)
    }

  @Test
  fun `when create first habit fails then returns error`() =
    runTest {
      val memosRepository =
        FakeMemosRepository().apply {
          createMemoResult = Result.failure(Exception("Network error"))
        }
      val createMemo = CreateMemoUseCase(memosRepository)
      val useCase = CreateFirstHabitUseCase(createMemo)

      val result = useCase("Exercise", DefaultHabitColor)

      assertTrue(result.isFailure)
      assertEquals(1, memosRepository.createMemoCalls)
    }

  @Test
  fun `when create first habit with spaces then generates tag with underscores`() =
    runTest {
      val memosRepository =
        FakeMemosRepository().apply {
          createMemoResult = Result.success(Memo("memos/1", "content"))
        }
      val createMemo = CreateMemoUseCase(memosRepository)
      val useCase = CreateFirstHabitUseCase(createMemo)

      val result = useCase("Read Every Day", DefaultHabitColor)

      assertTrue(result.isSuccess)
      val createdContent = memosRepository.lastCreatedContent
      assertTrue(createdContent.contains("#habits/read_every_day"))
      assertTrue(createdContent.contains("Read Every Day"))
    }

  @Test
  fun `when habit name ends with a line break then one habit is written`() =
    assertCreatedHabit("Gym\n", HabitConfig("#habits/gym", "Gym", HabitColor(0xFF2196F3L)))

  @Test
  fun `when habit name ends with a space then label and tag are trimmed`() =
    assertCreatedHabit("Gym ", HabitConfig("#habits/gym", "Gym", HabitColor(0xFF2196F3L)))

  @Test
  fun `when habit name has a line break inside then it becomes a space`() =
    assertCreatedHabit("Gym\nLegs", HabitConfig("#habits/gym_legs", "Gym Legs", HabitColor(0xFF2196F3L)))

  @Test
  fun `when habit name has Windows line breaks and blank lines then they become one space`() =
    assertCreatedHabit("Gym \r\n\r\n Legs\r\n", HabitConfig("#habits/gym_legs", "Gym Legs", HabitColor(0xFF2196F3L)))

  @Test
  fun `when habit name has spaces then label is kept and tag has underscores`() =
    assertCreatedHabit("Read every day", HabitConfig("#habits/read_every_day", "Read every day", HabitColor(0xFF2196F3L)))

  @Test
  fun `when habit name has a bar then label is kept and tag has an underscore`() =
    assertCreatedHabit("Gym | evening", HabitConfig("#habits/gym_evening", "Gym | evening", HabitColor(0xFF2196F3L)))

  @Test
  fun `when habit name is upper case then label is kept and tag is lower case`() =
    assertCreatedHabit("GYM", HabitConfig("#habits/gym", "GYM", HabitColor(0xFF2196F3L)))

  @Test
  fun `when habit name is only a tag prefix then nothing is written and the call fails`() =
    runTest {
      listOf("#habits/", "#habit/", "#habit/#habit/").forEach { name ->
        val memosRepository = FakeMemosRepository()
        val useCase = CreateFirstHabitUseCase(CreateMemoUseCase(memosRepository))

        val result = useCase(name, DefaultHabitColor)

        assertTrue(result.isFailure, name)
        assertEquals(0, memosRepository.createMemoCalls, name)
      }
    }

  private fun assertCreatedHabit(
    name: String,
    expected: HabitConfig,
  ) = runTest {
    val memosRepository = FakeMemosRepository()
    val useCase = CreateFirstHabitUseCase(CreateMemoUseCase(memosRepository))

    val result = useCase(name, HabitColor(0xFF2196F3L))

    assertTrue(result.isSuccess)
    assertEquals(1, memosRepository.createMemoCalls)
    val content = memosRepository.lastCreatedContent
    // The parser drops a repeated tag, so a doubled line is visible only here.
    assertEquals(1, content.lines().drop(1).count { it.isNotBlank() }, content)
    assertEquals(listOf(expected), parseConfigFromContent(content))
  }

  @Test
  fun `when should show onboarding and onboarding completed then returns false`() =
    runTest {
      val store = FakeOnboardingStore(completed = true)
      val memosRepository = FakeMemosRepository()
      val dataSource = HabitPresetsDataSourceImpl()
      val repository = OnboardingRepositoryImpl(store, dataSource, memosRepository)
      val useCase = ShouldShowOnboardingUseCase(repository)

      val result = useCase()

      assertFalse(result)
    }

  @Test
  fun `when should show onboarding and habits config exists then returns false`() =
    runTest {
      val store = FakeOnboardingStore(completed = false)
      val memosRepository =
        FakeMemosRepository().apply {
          cachedMemosResult =
            listOf(
              Memo(
                name = "memos/1",
                content = "#habits/config\nWater | #habits/water",
              ),
            )
        }
      val dataSource = HabitPresetsDataSourceImpl()
      val repository = OnboardingRepositoryImpl(store, dataSource, memosRepository)
      val useCase = ShouldShowOnboardingUseCase(repository)

      val result = useCase()

      assertFalse(result)
    }

  @Test
  fun `when should show onboarding and no habits config then returns true`() =
    runTest {
      val store = FakeOnboardingStore(completed = false)
      val memosRepository = FakeMemosRepository()
      val dataSource = HabitPresetsDataSourceImpl()
      val repository = OnboardingRepositoryImpl(store, dataSource, memosRepository)
      val useCase = ShouldShowOnboardingUseCase(repository)

      val result = useCase()

      assertTrue(result)
    }

  @Test
  fun `when should show onboarding and the stored memos cannot be read then returns false`() =
    runTest {
      val store = FakeOnboardingStore(completed = false)
      val memosRepository = FakeMemosRepository().apply { cachedMemosError = IllegalStateException("corrupt file") }
      val dataSource = HabitPresetsDataSourceImpl()
      val repository = OnboardingRepositoryImpl(store, dataSource, memosRepository)
      val useCase = ShouldShowOnboardingUseCase(repository)

      val result = useCase()

      assertFalse(result)
    }

  // ========== Cancellation Tests ==========

  @Test
  fun `when CreateFirstHabitUseCase cancelled then CancellationException propagates`() =
    runTest {
      val memosRepository =
        FakeMemosRepository().apply {
          createMemoResult = Result.failure(CancellationException("cancelled"))
        }
      val createMemo = CreateMemoUseCase(memosRepository)
      val useCase = CreateFirstHabitUseCase(createMemo)

      assertFailsWith<CancellationException> {
        useCase("Exercise", DefaultHabitColor)
      }
    }

  @Test
  fun `when CreateFirstCheckInUseCase cancelled then CancellationException propagates`() =
    runTest {
      val habitConfigContent = "#habits/config\nWater | #habits/water"
      val configCreateTime = LocalDate(2026, 1, 28).atStartOfDayIn(TimeZone.UTC)
      val memosRepository =
        FakeMemosRepository().apply {
          cachedMemosResult =
            listOf(
              Memo(
                name = "memos/1",
                content = habitConfigContent,
                createTime = configCreateTime,
              ),
            )
          createMemoResult = Result.failure(CancellationException("cancelled"))
        }
      val useCase = firstCheckIn(memosRepository)

      assertFailsWith<CancellationException> {
        useCase(LocalDate(2026, 1, 29))
      }
    }

  @Test
  fun `when should show onboarding and alternative habits config exists then returns false`() =
    runTest {
      val store = FakeOnboardingStore(completed = false)
      val memosRepository =
        FakeMemosRepository().apply {
          cachedMemosResult =
            listOf(
              Memo(
                name = "memos/1",
                content = "#habits_config\nWater | #habits/water",
              ),
            )
        }
      val dataSource = HabitPresetsDataSourceImpl()
      val repository = OnboardingRepositoryImpl(store, dataSource, memosRepository)
      val useCase = ShouldShowOnboardingUseCase(repository)

      val result = useCase()

      assertFalse(result)
    }
}
