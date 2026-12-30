package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.time.Instant

class SaveDailyHabitMemoUseCaseTest {
  private val date = LocalDate(2026, 12, 30)

  private fun repositoryWith(vararg contents: Pair<String, String>): StatefulFakeMemosRepository =
    StatefulFakeMemosRepository().apply {
      contents.forEach { (name, content) -> memos.add(Memo(name = name, content = content)) }
    }

  @Test
  fun `when day has no memo then creates one`() =
    runTest {
      val repository = repositoryWith("memos/other" to "#habits/daily 2026-12-29\n\n#habits/gym\n")

      val result = SaveDailyHabitMemoUseCase(repository)(date, mapOf("#habits/gym" to true, "#habits/read" to false), null)

      assertIs<SaveDailyMemoResult.Created>(result)
      assertEquals("#habits/daily 2026-12-30\n\n#habits/gym\n", result.memo.content)
      assertEquals(
        listOf("#habits/daily 2026-12-29\n\n#habits/gym\n", "#habits/daily 2026-12-30\n\n#habits/gym\n"),
        repository.memos.map { it.content },
      )
    }

  @Test
  fun `when day has a memo then a new mark updates it and keeps the rest`() =
    runTest {
      val repository = repositoryWith("memos/day" to "#daily 2026-12-30\n\n#habits/dropped\nknee hurts\n")

      val result = SaveDailyHabitMemoUseCase(repository)(date, mapOf("#habits/gym" to true), "memos/day")

      assertIs<SaveDailyMemoResult.Updated>(result)
      assertEquals("#daily 2026-12-30\n\n#habits/dropped\nknee hurts\n#habits/gym\n", repository.memos.single().content)
      assertEquals(0, repository.createCount)
    }

  @Test
  fun `when one of two marks is removed then updates memo`() =
    runTest {
      val repository = repositoryWith("memos/day" to "#habits/daily 2026-12-30\n\n#habits/gym\n#habits/read\n")

      val result = SaveDailyHabitMemoUseCase(repository)(date, mapOf("#habits/gym" to false), "memos/day")

      assertIs<SaveDailyMemoResult.Updated>(result)
      assertEquals("#habits/daily 2026-12-30\n\n#habits/read\n", repository.memos.single().content)
    }

  @Test
  fun `when only the header is left then deletes memo`() =
    runTest {
      val repository = repositoryWith("memos/day" to "#habits/daily 2026-12-30\n\n#habits/gym\n")

      val result = SaveDailyHabitMemoUseCase(repository)(date, mapOf("#habits/gym" to false), "memos/day")

      assertEquals(SaveDailyMemoResult.Deleted("memos/day"), result)
      assertEquals(emptyList(), repository.memos.toList())
    }

  @Test
  fun `when text is left after the last mark then keeps memo`() =
    runTest {
      val repository = repositoryWith("memos/day" to "#habits/daily 2026-12-30\n\n#habits/gym\nknee hurts\n")

      val result = SaveDailyHabitMemoUseCase(repository)(date, mapOf("#habits/gym" to false), "memos/day")

      assertIs<SaveDailyMemoResult.Updated>(result)
      assertEquals("#habits/daily 2026-12-30\n\nknee hurts\n", repository.memos.single().content)
    }

  @Test
  fun `when habit is already marked then writes nothing`() =
    runTest {
      val repository = repositoryWith("memos/day" to "#habits/daily 2026-12-30\n\n#habits/gym\n")

      val result = SaveDailyHabitMemoUseCase(repository)(date, mapOf("#habits/gym" to true), "memos/day")

      assertEquals(SaveDailyMemoResult.Unchanged, result)
      assertEquals(0, repository.createCount + repository.updateCount)
      assertEquals("#habits/daily 2026-12-30\n\n#habits/gym\n", repository.memos.single().content)
    }

  @Test
  fun `when day has no memo and habit is unmarked then writes nothing`() =
    runTest {
      val repository = StatefulFakeMemosRepository()

      val result = SaveDailyHabitMemoUseCase(repository)(date, mapOf("#habits/gym" to false), null)

      assertEquals(SaveDailyMemoResult.Unchanged, result)
      assertEquals(emptyList(), repository.memos.toList())
    }

  // ========== Which memo is edited ==========

  @Test
  fun `when two memos share the date then edits the opened one`() =
    runTest {
      val repository =
        repositoryWith(
          "memos/a" to "#habits/daily 2026-12-30\n\n#habits/gym\n",
          "memos/b" to "#habits/daily 2026-12-30\n\n#habits/read\n",
        )
      val useCase = SaveDailyHabitMemoUseCase(repository)

      useCase(date, mapOf("#habits/water" to true), "memos/a")
      useCase(date, mapOf("#habits/art" to true), "memos/b")

      assertEquals(
        listOf(
          "#habits/daily 2026-12-30\n\n#habits/gym\n#habits/water\n",
          "#habits/daily 2026-12-30\n\n#habits/read\n#habits/art\n",
        ),
        repository.memos.map { it.content },
      )
    }

  @Test
  fun `when sync has replaced the opened name then edits the memo of the date`() =
    runTest {
      val repository = repositoryWith("memos/server" to "#habits/daily 2026-12-30\n\n#habits/gym\n")

      val result = SaveDailyHabitMemoUseCase(repository)(date, mapOf("#habits/read" to true), "memos/old")

      assertIs<SaveDailyMemoResult.Updated>(result)
      assertEquals("memos/server", result.memo.name)
      assertEquals("#habits/daily 2026-12-30\n\n#habits/gym\n#habits/read\n", repository.memos.single().content)
    }

  @Test
  fun `when the opened memo has moved to another date then edits the memo of the date`() =
    runTest {
      val repository =
        repositoryWith(
          "memos/moved" to "#habits/daily 2026-12-29\n\n#habits/gym\n",
          "memos/day" to "#habits/daily 2026-12-30\n\n#habits/gym\n",
        )

      SaveDailyHabitMemoUseCase(repository)(date, mapOf("#habits/read" to true), "memos/moved")

      assertEquals(
        listOf("#habits/daily 2026-12-29\n\n#habits/gym\n", "#habits/daily 2026-12-30\n\n#habits/gym\n#habits/read\n"),
        repository.memos.map { it.content },
      )
    }

  // ========== Concurrent and repeated writes ==========

  @Test
  fun `when concurrent marks for same date then all land in one memo`() =
    runTest {
      val repository = StatefulFakeMemosRepository()
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val results =
        listOf(
          async { useCase(date, mapOf("#habits/gym" to true), null) },
          async { useCase(date, mapOf("#habits/read" to true), null) },
          async { useCase(date, mapOf("#habits/water" to true), null) },
        ).awaitAll()

      assertEquals(1, results.count { it is SaveDailyMemoResult.Created })
      assertEquals(2, results.count { it is SaveDailyMemoResult.Updated })
      assertEquals("#habits/daily 2026-12-30\n\n#habits/gym\n#habits/read\n#habits/water\n", repository.memos.single().content)
    }

  @Test
  fun `when the same mark is set twice then it stays set`() =
    runTest {
      val repository = StatefulFakeMemosRepository()
      val useCase = SaveDailyHabitMemoUseCase(repository)

      useCase(date, mapOf("#habits/gym" to true), null)
      val second = useCase(date, mapOf("#habits/gym" to true), null)

      assertEquals(SaveDailyMemoResult.Unchanged, second)
      assertEquals("#habits/daily 2026-12-30\n\n#habits/gym\n", repository.memos.single().content)
    }

  // ========== Config memo with a habit tag starting with "daily" ==========

  private val configCreateTime = Instant.parse("2026-11-29T12:00:00Z")
  private val configDate = configCreateTime.toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date
  private val dailyWalkConfigContent =
    "#habits/config\n\nDaily walk | #habits/daily_walk | #4CAF50\nExercise | #habits/exercise | #2196F3\n"

  private fun repositoryWithMemoOnConfigDay(
    name: String,
    content: String,
  ): StatefulFakeMemosRepository =
    StatefulFakeMemosRepository().apply {
      memos.add(Memo(name = name, content = content, createTime = configCreateTime))
    }

  @Test
  fun `when marking on config day with daily walk config then creates separate daily memo`() =
    runTest {
      val repository = repositoryWithMemoOnConfigDay("memos/config", dailyWalkConfigContent)

      val result = SaveDailyHabitMemoUseCase(repository)(configDate, mapOf("#habits/daily_walk" to true), null)

      assertIs<SaveDailyMemoResult.Created>(result)
      assertNotEquals("memos/config", result.memo.name)
      assertEquals(0, repository.updateCount)
      assertEquals(dailyWalkConfigContent, repository.memos.single { it.name == "memos/config" }.content)
      assertEquals("#habits/daily $configDate\n\n#habits/daily_walk\n", result.memo.content)
    }

  @Test
  fun `when second mark on config day then updates daily memo not config`() =
    runTest {
      val repository = repositoryWithMemoOnConfigDay("memos/config", dailyWalkConfigContent)
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val first = useCase(configDate, mapOf("#habits/daily_walk" to true), null)
      val second = useCase(configDate, mapOf("#habits/exercise" to true), null)

      assertIs<SaveDailyMemoResult.Created>(first)
      assertIs<SaveDailyMemoResult.Updated>(second)
      assertEquals(first.memo.name, second.memo.name)
      assertEquals(dailyWalkConfigContent, repository.memos.single { it.name == "memos/config" }.content)
      assertEquals("#habits/daily $configDate\n\n#habits/daily_walk\n#habits/exercise\n", second.memo.content)
    }

  @Test
  fun `when daily walk is marked and unmarked on config day then deletes daily memo and keeps config`() =
    runTest {
      val repository = repositoryWithMemoOnConfigDay("memos/config", dailyWalkConfigContent)
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val first = useCase(configDate, mapOf("#habits/daily_walk" to true), null)
      val second = useCase(configDate, mapOf("#habits/daily_walk" to false), null)

      assertIs<SaveDailyMemoResult.Created>(first)
      assertEquals(SaveDailyMemoResult.Deleted(first.memo.name), second)
      assertEquals(listOf("memos/config"), repository.memos.map { it.name })
      assertEquals(dailyWalkConfigContent, repository.memos.single().content)
    }

  // ========== Only a dated header makes a daily memo ==========

  @Test
  fun `when habit named config is marked then next mark updates the same daily memo`() =
    runTest {
      val repository = StatefulFakeMemosRepository()
      val useCase = SaveDailyHabitMemoUseCase(repository)

      val first = useCase(date, mapOf("#habits/config" to true), null)
      val second = useCase(date, mapOf("#habits/exercise" to true), null)

      assertIs<SaveDailyMemoResult.Created>(first)
      assertIs<SaveDailyMemoResult.Updated>(second)
      assertEquals(first.memo.name, second.memo.name)
      assertEquals(listOf("#habits/daily 2026-12-30\n\n#habits/config\n#habits/exercise\n"), repository.memos.map { it.content })
    }

  @Test
  fun `when notes of the day have no dated header then creates daily memo and keeps the notes`() =
    runTest {
      val notes =
        listOf(
          "#daily Met Ann, long talk",
          "#habits/daily\n#habits/exercise",
          "Reading log: https://example.org/log#daily",
        )
      notes.forEach { note ->
        val repository = repositoryWithMemoOnConfigDay("memos/note", note)

        val result = SaveDailyHabitMemoUseCase(repository)(configDate, mapOf("#habits/exercise" to true), "memos/note")

        assertIs<SaveDailyMemoResult.Created>(result)
        assertEquals("#habits/daily $configDate\n\n#habits/exercise\n", result.memo.content)
        assertEquals(0, repository.updateCount)
        assertEquals(note, repository.memos.single { it.name == "memos/note" }.content)
      }
    }

  @Test
  fun `when config header in other case lists habit tagged habits daily then marking keeps the config`() =
    runTest {
      val mixedCaseConfigContent = "#Habits_Config\nExercise | #habits/exercise\nDaily | #habits/daily"
      val repository = repositoryWithMemoOnConfigDay("memos/mixed", mixedCaseConfigContent)

      val result = SaveDailyHabitMemoUseCase(repository)(configDate, mapOf("#habits/exercise" to true), null)

      assertIs<SaveDailyMemoResult.Created>(result)
      assertEquals(mixedCaseConfigContent, repository.memos.single { it.name == "memos/mixed" }.content)
    }

  // ========== Failures ==========

  @Test
  fun `when create fails then returns error`() =
    runTest {
      val repository = FakeMemosRepository().apply { createMemoResult = Result.failure(Exception("Network error")) }

      val result = SaveDailyHabitMemoUseCase(repository)(date, mapOf("#habits/gym" to true), null)

      assertIs<SaveDailyMemoResult.Error>(result)
      assertEquals("Network error", result.message)
    }

  @Test
  fun `when update fails then returns error`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = listOf(Memo(name = "memos/day", content = "#habits/daily 2026-12-30\n\n#habits/read\n"))
          updateMemoResult = Result.failure(Exception("Update failed"))
        }

      val result = SaveDailyHabitMemoUseCase(repository)(date, mapOf("#habits/gym" to true), "memos/day")

      assertIs<SaveDailyMemoResult.Error>(result)
      assertEquals("Update failed", result.message)
    }

  @Test
  fun `when cancelled then CancellationException propagates`() =
    runTest {
      val repository = FakeMemosRepository().apply { createMemoResult = Result.failure(CancellationException("cancelled")) }

      assertFailsWith<CancellationException> {
        SaveDailyHabitMemoUseCase(repository)(date, mapOf("#habits/gym" to true), null)
      }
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

  /** Suspends after the snapshot, so that writes without a lock overlap. */
  override suspend fun cachedMemos(): List<Memo> {
    val snapshot = memos.toList()
    yield()
    return snapshot
  }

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
