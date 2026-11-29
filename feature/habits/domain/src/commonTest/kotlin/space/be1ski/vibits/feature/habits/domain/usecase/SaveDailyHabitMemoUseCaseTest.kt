package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class SaveDailyHabitMemoUseCaseTest {
  @Test
  fun `when no existing memo for date then creates new memo`() =
    runTest {
      val expectedMemo = Memo(name = "memos/1", content = "#habits/daily 2026-01-30\n\nexercise")
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = emptyList()
          createMemoResult = Result.success(expectedMemo)
        }
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val result = useCase("#habits/daily 2026-01-30\n\nexercise")

      assertTrue(result is SaveDailyMemoResult.Created)
      assertEquals(expectedMemo, result.memo)
      assertEquals(1, repository.createMemoCalls)
      assertEquals(0, repository.updateMemoCalls)
    }

  @Test
  fun `when existing memo for date exists then updates instead of creating`() =
    runTest {
      val existingMemo = Memo(name = "memos/existing", content = "#habits/daily 2026-01-30\n\nold-habit")
      val updatedMemo = Memo(name = "memos/existing", content = "#habits/daily 2026-01-30\n\nexercise")
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = listOf(existingMemo)
          updateMemoResult = Result.success(updatedMemo)
        }
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val result = useCase("#habits/daily 2026-01-30\n\nexercise")

      assertTrue(result is SaveDailyMemoResult.Updated)
      assertEquals(updatedMemo, result.memo)
      assertEquals(0, repository.createMemoCalls, "Should not create when memo exists")
      assertEquals(1, repository.updateMemoCalls, "Should update existing memo")
    }

  @Test
  fun `when content has invalid format then returns error`() =
    runTest {
      val repository = FakeMemosRepository()
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val result = useCase("invalid content without date")

      assertTrue(result is SaveDailyMemoResult.Error)
      assertTrue(result.message.contains("no date found"))
      assertEquals(0, repository.createMemoCalls)
      assertEquals(0, repository.updateMemoCalls)
    }

  @Test
  fun `when create fails then returns error`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = emptyList()
          createMemoResult = Result.failure(Exception("Network error"))
        }
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val result = useCase("#habits/daily 2026-01-30\n\nexercise")

      assertTrue(result is SaveDailyMemoResult.Error)
      assertEquals("Network error", result.message)
    }

  @Test
  fun `when update fails then returns error`() =
    runTest {
      val existingMemo = Memo(name = "memos/existing", content = "#habits/daily 2026-01-30\n\nold")
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = listOf(existingMemo)
          updateMemoResult = Result.failure(Exception("Update failed"))
        }
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val result = useCase("#habits/daily 2026-01-30\n\nexercise")

      assertTrue(result is SaveDailyMemoResult.Error)
      assertEquals("Update failed", result.message)
    }

  @Test
  fun `when memos for different dates exist then creates new memo`() =
    runTest {
      val otherDateMemo = Memo(name = "memos/other", content = "#habits/daily 2026-01-29\n\nyesterday-habit")
      val expectedMemo = Memo(name = "memos/new", content = "#habits/daily 2026-01-30\n\nexercise")
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = listOf(otherDateMemo)
          createMemoResult = Result.success(expectedMemo)
        }
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val result = useCase("#habits/daily 2026-01-30\n\nexercise")

      assertTrue(result is SaveDailyMemoResult.Created)
      assertEquals(1, repository.createMemoCalls)
    }

  @Test
  fun `when concurrent calls for same date then does not create duplicates`() =
    runTest {
      val repository = StatefulFakeMemosRepository()
      val useCase = SaveDailyHabitMemoUseCase(repository)

      // Launch 3 concurrent calls for the same date
      val results =
        listOf(
          async { useCase("#habits/daily 2026-01-30\n\nexercise") },
          async { useCase("#habits/daily 2026-01-30\n\nmeditation") },
          async { useCase("#habits/daily 2026-01-30\n\nreading") },
        ).awaitAll()

      // Due to mutex synchronization, only ONE should create, others should update
      val createdCount = results.count { it is SaveDailyMemoResult.Created }
      val updatedCount = results.count { it is SaveDailyMemoResult.Updated }

      assertEquals(1, createdCount, "Only one call should create a memo")
      assertEquals(2, updatedCount, "Other calls should update the existing memo")
      assertEquals(1, repository.createCount, "Repository.createMemo should only be called once")
    }

  @Test
  fun `when rapid habit toggles for same date then results in single memo`() =
    runTest {
      // This simulates the exact race condition scenario:
      // User rapidly marks 3 different habits as done for the same date
      val repository = StatefulFakeMemosRepository()
      val useCase = SaveDailyHabitMemoUseCase(repository)

      // Simulate 3 rapid habit toggles for the same date
      useCase("#habits/daily 2026-01-30\n\nexercise")
      useCase("#habits/daily 2026-01-30\n\nexercise\nmeditation")
      useCase("#habits/daily 2026-01-30\n\nexercise\nmeditation\nreading")

      assertEquals(1, repository.createCount, "Should only create one memo")
      assertEquals(2, repository.updateCount, "Should update twice for subsequent toggles")
      assertEquals(1, repository.memos.size, "Should have exactly one memo in cache")
      assertTrue(
        repository.memos[0].content.contains("reading"),
        "Final memo should have all habits",
      )
    }

  @Test
  fun `when toggleHabit with no existing memo then creates memo`() =
    runTest {
      val repository = StatefulFakeMemosRepository()
      val useCase = SaveDailyHabitMemoUseCase(repository)
      val config =
        listOf(
          HabitConfig(tag = "#habits/exercise", label = "Exercise", color = HabitColor(0xFF000000)),
          HabitConfig(tag = "#habits/meditation", label = "Meditation", color = HabitColor(0xFF000000)),
        )

      val result = useCase.toggleHabit(LocalDate(2026, 1, 30), "#habits/exercise", config)

      assertTrue(result is SaveDailyMemoResult.Created)
      assertEquals(1, repository.createCount)
      assertTrue(repository.memos[0].content.contains("#habits/exercise"))
    }

  @Test
  fun `when toggleHabit with existing memo then adds new habit`() =
    runTest {
      val repository = StatefulFakeMemosRepository()
      // Pre-populate with existing daily memo
      repository.memos.add(Memo(name = "memos/1", content = "#habits/daily 2026-01-30\n\n#habits/exercise\n"))
      val useCase = SaveDailyHabitMemoUseCase(repository)
      val config =
        listOf(
          HabitConfig(tag = "#habits/exercise", label = "Exercise", color = HabitColor(0xFF000000)),
          HabitConfig(tag = "#habits/meditation", label = "Meditation", color = HabitColor(0xFF000000)),
        )

      val result = useCase.toggleHabit(LocalDate(2026, 1, 30), "#habits/meditation", config)

      assertTrue(result is SaveDailyMemoResult.Updated)
      assertEquals(1, repository.updateCount)
      assertTrue(repository.memos[0].content.contains("#habits/exercise"))
      assertTrue(repository.memos[0].content.contains("#habits/meditation"))
    }

  @Test
  fun `when toggleHabit with habit already done then removes it`() =
    runTest {
      val repository = StatefulFakeMemosRepository()
      // Pre-populate with existing daily memo that has both habits
      repository.memos.add(
        Memo(name = "memos/1", content = "#habits/daily 2026-01-30\n\n#habits/exercise\n#habits/meditation\n"),
      )
      val useCase = SaveDailyHabitMemoUseCase(repository)
      val config =
        listOf(
          HabitConfig(tag = "#habits/exercise", label = "Exercise", color = HabitColor(0xFF000000)),
          HabitConfig(tag = "#habits/meditation", label = "Meditation", color = HabitColor(0xFF000000)),
        )

      val result = useCase.toggleHabit(LocalDate(2026, 1, 30), "#habits/exercise", config)

      assertTrue(result is SaveDailyMemoResult.Updated)
      assertEquals(1, repository.updateCount)
      assertTrue(!repository.memos[0].content.contains("#habits/exercise"))
      assertTrue(repository.memos[0].content.contains("#habits/meditation"))
    }

  @Test
  fun `when toggleHabit unchecks last habit then deletes memo`() =
    runTest {
      val repository = StatefulFakeMemosRepository()
      // Pre-populate with existing daily memo that has only one habit
      repository.memos.add(Memo(name = "memos/1", content = "#habits/daily 2026-01-30\n\n#habits/exercise\n"))
      val useCase = SaveDailyHabitMemoUseCase(repository)
      val config =
        listOf(
          HabitConfig(tag = "#habits/exercise", label = "Exercise", color = HabitColor(0xFF000000)),
          HabitConfig(tag = "#habits/meditation", label = "Meditation", color = HabitColor(0xFF000000)),
        )

      val result = useCase.toggleHabit(LocalDate(2026, 1, 30), "#habits/exercise", config)

      assertTrue(result is SaveDailyMemoResult.Deleted)
      assertEquals(0, repository.memos.size)
    }

  // ========== Config memo with a habit tag starting with "daily" ==========

  private val configCreateTime = Instant.parse("2026-11-29T12:00:00Z")
  private val configDate = configCreateTime.toLocalDateTime(TimeZone.currentSystemDefault()).date
  private val dailyWalkConfigContent =
    "#habits/config\n\nDaily walk | #habits/daily_walk | #4CAF50\nExercise | #habits/exercise | #2196F3\n"
  private val dailyWalkConfig =
    listOf(
      HabitConfig(tag = "#habits/daily_walk", label = "Daily walk", color = HabitColor(0xFF4CAF50)),
      HabitConfig(tag = "#habits/exercise", label = "Exercise", color = HabitColor(0xFF2196F3)),
    )

  private fun repositoryWithDailyWalkConfig(): StatefulFakeMemosRepository =
    StatefulFakeMemosRepository().apply {
      memos.add(Memo(name = "memos/config", content = dailyWalkConfigContent, createTime = configCreateTime))
    }

  @Test
  fun `when toggleHabit on config day with daily walk config then creates separate daily memo`() =
    runTest {
      val repository = repositoryWithDailyWalkConfig()
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val result = useCase.toggleHabit(configDate, "#habits/daily_walk", dailyWalkConfig)

      assertTrue(result is SaveDailyMemoResult.Created)
      assertNotEquals("memos/config", result.memo.name)
      assertEquals(0, repository.updateCount)
      assertEquals(dailyWalkConfigContent, repository.memos.single { it.name == "memos/config" }.content)
      assertTrue(result.memo.content.contains("#habits/daily_walk"))
    }

  @Test
  fun `when second toggleHabit on config day then updates daily memo not config`() =
    runTest {
      val repository = repositoryWithDailyWalkConfig()
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val first = useCase.toggleHabit(configDate, "#habits/daily_walk", dailyWalkConfig)
      val second = useCase.toggleHabit(configDate, "#habits/exercise", dailyWalkConfig)

      assertTrue(first is SaveDailyMemoResult.Created)
      assertTrue(second is SaveDailyMemoResult.Updated)
      assertEquals(first.memo.name, second.memo.name)
      assertEquals(dailyWalkConfigContent, repository.memos.single { it.name == "memos/config" }.content)
      assertTrue(second.memo.content.contains("#habits/daily_walk"))
      assertTrue(second.memo.content.contains("#habits/exercise"))
    }

  @Test
  fun `when daily walk toggled twice on config day then deletes daily memo and keeps config`() =
    runTest {
      val repository = repositoryWithDailyWalkConfig()
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val first = useCase.toggleHabit(configDate, "#habits/daily_walk", dailyWalkConfig)
      val second = useCase.toggleHabit(configDate, "#habits/daily_walk", dailyWalkConfig)

      assertTrue(first is SaveDailyMemoResult.Created)
      assertTrue(second is SaveDailyMemoResult.Deleted)
      assertEquals(first.memo.name, second.memoName)
      assertEquals(listOf("memos/config"), repository.memos.map { it.name })
      assertEquals(dailyWalkConfigContent, repository.memos.single().content)
    }

  @Test
  fun `when saving content on config day with daily walk config then creates separate daily memo`() =
    runTest {
      val repository = repositoryWithDailyWalkConfig()
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val result = useCase("#habits/daily $configDate\n\n#habits/daily_walk\n")

      assertTrue(result is SaveDailyMemoResult.Created)
      assertNotEquals("memos/config", result.memo.name)
      assertEquals(dailyWalkConfigContent, repository.memos.single { it.name == "memos/config" }.content)
    }

  // ========== Body tags never change the memo type ==========

  private val habitNamedConfig =
    listOf(
      HabitConfig(tag = "#habits/config", label = "config", color = HabitColor(0xFF4CAF50)),
      HabitConfig(tag = "#habits/exercise", label = "Exercise", color = HabitColor(0xFF2196F3)),
    )

  @Test
  fun `when saving daily content with habit named config then creates daily memo`() =
    runTest {
      val repository = StatefulFakeMemosRepository()
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val result = useCase("#habits/daily 2026-11-29\n\n#habits/config\n")

      assertTrue(result is SaveDailyMemoResult.Created)
      assertEquals("#habits/daily 2026-11-29\n\n#habits/config\n", result.memo.content)
    }

  @Test
  fun `when habit named config is toggled then next toggle updates the same daily memo`() =
    runTest {
      val repository = StatefulFakeMemosRepository()
      val useCase = SaveDailyHabitMemoUseCase(repository)
      val date = LocalDate(2026, 11, 29)

      val first = useCase.toggleHabit(date, "#habits/config", habitNamedConfig)
      val second = useCase.toggleHabit(date, "#habits/exercise", habitNamedConfig)

      assertTrue(first is SaveDailyMemoResult.Created)
      assertTrue(second is SaveDailyMemoResult.Updated)
      assertEquals(first.memo.name, second.memo.name)
      assertEquals(listOf("#habits/daily 2026-11-29\n\n#habits/config\n#habits/exercise\n"), repository.memos.map { it.content })
    }

  @Test
  fun `when regular memo links to daily anchor on toggled date then creates daily memo and keeps the note`() =
    runTest {
      val noteContent = "Reading log: https://example.org/log#daily"
      val repository =
        StatefulFakeMemosRepository().apply {
          memos.add(Memo(name = "memos/note", content = noteContent, createTime = configCreateTime))
        }
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val result = useCase.toggleHabit(configDate, "#habits/exercise", dailyWalkConfig)

      assertTrue(result is SaveDailyMemoResult.Created)
      assertEquals(0, repository.updateCount)
      assertEquals(noteContent, repository.memos.single { it.name == "memos/note" }.content)
    }

  @Test
  fun `when config header in other case lists habit tagged habits daily then unchecking keeps the config`() =
    runTest {
      val previousConfigContent = "#habits/config\n\nExercise | #habits/exercise | #2196F3\n"
      val mixedCaseConfigContent = "#Habits_Config\nExercise | #habits/exercise\nDaily | #habits/daily"
      val repository =
        StatefulFakeMemosRepository().apply {
          memos.add(
            Memo(
              name = "memos/previous",
              content = previousConfigContent,
              createTime = Instant.parse("2026-11-01T12:00:00Z"),
            ),
          )
          memos.add(Memo(name = "memos/mixed", content = mixedCaseConfigContent, createTime = configCreateTime))
        }
      val useCase = SaveDailyHabitMemoUseCase(repository)
      val exerciseOnly = listOf(HabitConfig(tag = "#habits/exercise", label = "Exercise", color = HabitColor(0xFF2196F3)))

      val result = useCase.toggleHabit(configDate, "#habits/exercise", exerciseOnly)

      assertTrue(result is SaveDailyMemoResult.Created)
      assertEquals(
        listOf(previousConfigContent, mixedCaseConfigContent),
        repository.memos.filter { it.name != result.memo.name }.map { it.content },
      )
    }

  // ========== Cancellation Tests ==========

  @Test
  fun `when invoke cancelled then CancellationException propagates`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = emptyList()
          createMemoResult = Result.failure(CancellationException("cancelled"))
        }
      val useCase = SaveDailyHabitMemoUseCase(repository)

      assertFailsWith<CancellationException> {
        useCase("#habits/daily 2026-01-30\n\nexercise")
      }
    }

  @Test
  fun `when toggleHabit cancelled then CancellationException propagates`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = emptyList()
          createMemoResult = Result.failure(CancellationException("cancelled"))
        }
      val useCase = SaveDailyHabitMemoUseCase(repository)
      val config =
        listOf(
          HabitConfig(tag = "#habits/exercise", label = "Exercise", color = HabitColor(0xFF000000)),
        )

      assertFailsWith<CancellationException> {
        useCase.toggleHabit(LocalDate(2026, 1, 30), "#habits/exercise", config)
      }
    }

  @Test
  fun `when sequential toggleHabit calls then all habits accumulate correctly`() =
    runTest {
      // This is the key test for the race condition fix:
      // Rapid sequential toggles should ALL be applied correctly
      val repository = StatefulFakeMemosRepository()
      val useCase = SaveDailyHabitMemoUseCase(repository)
      val config =
        listOf(
          HabitConfig(tag = "#habits/exercise", label = "Exercise", color = HabitColor(0xFF000000)),
          HabitConfig(tag = "#habits/meditation", label = "Meditation", color = HabitColor(0xFF000000)),
          HabitConfig(tag = "#habits/reading", label = "Reading", color = HabitColor(0xFF000000)),
        )
      val date = LocalDate(2026, 1, 30)

      // Toggle 3 habits rapidly (simulates user clicking quickly)
      useCase.toggleHabit(date, "#habits/exercise", config)
      useCase.toggleHabit(date, "#habits/meditation", config)
      useCase.toggleHabit(date, "#habits/reading", config)

      assertEquals(1, repository.createCount, "Only first toggle should create")
      assertEquals(2, repository.updateCount, "Subsequent toggles should update")
      assertEquals(1, repository.memos.size, "Should have exactly one memo")

      val finalContent = repository.memos[0].content
      assertTrue(finalContent.contains("#habits/exercise"), "Should have exercise")
      assertTrue(finalContent.contains("#habits/meditation"), "Should have meditation")
      assertTrue(finalContent.contains("#habits/reading"), "Should have reading")
    }
}

/**
 * A stateful fake repository that simulates real behavior:
 * - Created memos appear in cachedMemos()
 * - Updated memos update the cached version
 */
private class StatefulFakeMemosRepository : MemosRepository {
  val memos = mutableListOf<Memo>()
  var createCount = 0
    private set
  var updateCount = 0
    private set
  private var nextId = 1

  override suspend fun cachedMemos(): List<Memo> = memos.toList()

  override suspend fun listMemos(): List<Memo> = memos.toList()

  override suspend fun createMemo(content: String): Memo {
    createCount++
    val memo = Memo(name = "memos/${nextId++}", content = content)
    memos.add(memo)
    return memo
  }

  override suspend fun updateMemo(
    name: String,
    content: String,
  ): Memo {
    updateCount++
    val index = memos.indexOfFirst { it.name == name }
    val updated = memos[index].copy(content = content)
    memos[index] = updated
    return updated
  }

  override suspend fun deleteMemo(name: String) {
    memos.removeAll { it.name == name }
  }
}
