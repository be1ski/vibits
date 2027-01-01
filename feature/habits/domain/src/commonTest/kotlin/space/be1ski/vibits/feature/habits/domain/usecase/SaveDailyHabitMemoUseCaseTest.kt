package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.habits.domain.repository.DailyMarksQueue
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeStatefulMemosRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

private val NO_QUEUE = DailyMarksQueue { _, _, _ -> null }

class SaveDailyHabitMemoUseCaseTest {
  private val date = LocalDate(2026, 12, 30)

  private fun repositoryWith(
    name: String,
    content: String,
  ) = FakeStatefulMemosRepository(Memo(name = name, content = content))

  @Test
  fun `when the mode has a queue then the marks go there as they are and no memo is written`() =
    runTest {
      val repository = repositoryWith("memos/day", "#habits/daily 2026-12-30\n\n#habits/gym\n")
      val marks = mapOf("#habits/read" to true, "#habits/gym" to false)
      val answers =
        listOf(
          false to listOf(SaveDailyMemoResult.DeleteNotConfirmed),
          true to
            listOf(
              SaveDailyMemoResult.Updated(Memo("memos/day", "the text the queue shows")),
              SaveDailyMemoResult.Deleted("memos/1"),
            ),
          true to emptyList(),
        )
      answers.forEach { (isDeleteConfirmed, queued) ->
        val calls = mutableListOf<Triple<LocalDate, Map<String, Boolean>, Boolean>>()
        val useCase =
          SaveDailyHabitMemoUseCase(repository) { date, marks, isConfirmed ->
            calls += Triple(date, marks, isConfirmed)
            queued
          }

        assertEquals(queued, useCase(date, marks, isDeleteConfirmed))
        assertEquals(listOf(Triple(date, marks, isDeleteConfirmed)), calls)
      }
      assertEquals(listOf("#habits/daily 2026-12-30\n\n#habits/gym\n"), repository.memos.map { it.content })
    }

  @Test
  fun `when the queue cannot be written then returns an error and no memo is written`() =
    runTest {
      val repository = FakeStatefulMemosRepository()

      val useCase = SaveDailyHabitMemoUseCase(repository) { _, _, _ -> error("disk full") }

      val result = useCase(date, mapOf("#habits/gym" to true), isDeleteConfirmed = false).single()

      assertEquals("disk full", assertIs<SaveDailyMemoResult.Error>(result).exception.message)
      assertEquals(emptyList(), repository.memos)
    }

  @Test
  fun `when day has no memo then creates one`() =
    runTest {
      val repository = repositoryWith("memos/other", "#habits/daily 2026-12-29\n\n#habits/gym\n")

      val marks = mapOf("#habits/gym" to true, "#habits/read" to false)
      val result = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)(date, marks, isDeleteConfirmed = false).single()

      assertIs<SaveDailyMemoResult.Created>(result)
      assertEquals("#habits/daily 2026-12-30\n\n#habits/gym\n", result.memo.content)
      assertEquals(
        listOf("#habits/daily 2026-12-30\n\n#habits/gym\n", "#habits/daily 2026-12-29\n\n#habits/gym\n"),
        repository.memos.map { it.content },
      )
    }

  @Test
  fun `when day has a memo then a new mark updates it and keeps the rest`() =
    runTest {
      val repository = repositoryWith("memos/day", "#daily 2026-12-30\n\n#habits/dropped\nknee hurts\n")

      val result = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)(date, mapOf("#habits/gym" to true), isDeleteConfirmed = false).single()

      assertIs<SaveDailyMemoResult.Updated>(result)
      assertEquals("#daily 2026-12-30\n\n#habits/dropped\nknee hurts\n#habits/gym\n", repository.memos.single().content)
      assertEquals(0, repository.createMemoCalls)
    }

  @Test
  fun `when one of two marks is removed then updates memo`() =
    runTest {
      val repository = repositoryWith("memos/day", "#habits/daily 2026-12-30\n\n#habits/gym\n#habits/read\n")

      val result = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)(date, mapOf("#habits/gym" to false), isDeleteConfirmed = false).single()

      assertIs<SaveDailyMemoResult.Updated>(result)
      assertEquals("#habits/daily 2026-12-30\n\n#habits/read\n", repository.memos.single().content)
    }

  @Test
  fun `when only the header is left then deletes memo once the user has agreed`() =
    runTest {
      val repository = repositoryWith("memos/day", "#habits/daily 2026-12-30\n\n#habits/gym\n")
      val useCase = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)

      assertEquals(
        listOf<SaveDailyMemoResult>(SaveDailyMemoResult.DeleteNotConfirmed),
        useCase(date, mapOf("#habits/gym" to false), isDeleteConfirmed = false),
      )
      assertEquals("#habits/daily 2026-12-30\n\n#habits/gym\n", repository.memos.single().content)

      assertEquals(
        listOf<SaveDailyMemoResult>(SaveDailyMemoResult.Deleted("memos/day")),
        useCase(date, mapOf("#habits/gym" to false), isDeleteConfirmed = true),
      )
      assertEquals(emptyList(), repository.memos)
    }

  @Test
  fun `when marks update the memos and then delete one then each write has the text the memo had before it`() =
    runTest {
      val gymInExtra = readMemo.copy(content = "#habits/daily 2026-12-30\n\n#habits/gym\nslept well\n")
      val stored = FakeStatefulMemosRepository(gymMemo, gymInExtra)
      val baseContents = mutableListOf<String>()
      val repository =
        object : MemosRepository by stored {
          override suspend fun updateMemo(
            memo: Memo,
            content: String,
          ): Memo {
            baseContents += memo.content
            return stored.updateMemo(memo, content)
          }

          override suspend fun deleteMemo(memo: Memo): String {
            baseContents += memo.content
            return stored.deleteMemo(memo)
          }
        }
      val saveDailyHabitMemo = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)

      saveDailyHabitMemo(date, mapOf("#habits/gym" to false, "#habits/read" to true), isDeleteConfirmed = false)
      stored.deleteMemo(gymInExtra)
      saveDailyHabitMemo(date, mapOf("#habits/read" to false), isDeleteConfirmed = true)

      assertEquals(emptyList(), stored.memos)
      assertEquals(listOf(gymMemo.content, gymInExtra.content, "#habits/daily 2026-12-30\n\n#habits/read\n"), baseContents)
    }

  @Test
  fun `when only the headers of two memos are left then keeps both without a question`() =
    runTest {
      val repository = FakeStatefulMemosRepository(gymMemo, readMemo)
      val marks = mapOf("#habits/gym" to false, "#habits/read" to false)

      val results = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)(date, marks, isDeleteConfirmed = false)

      assertEquals(repository.memos.reversed().map { SaveDailyMemoResult.Updated(it) }, results)
      assertEquals(List(2) { "#habits/daily 2026-12-30\n\n" }, repository.memos.map { it.content })
    }

  @Test
  fun `when text is left after the last mark then keeps memo`() =
    runTest {
      val repository = repositoryWith("memos/day", "#habits/daily 2026-12-30\n\n#habits/gym\nknee hurts\n")

      val result = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)(date, mapOf("#habits/gym" to false), isDeleteConfirmed = false).single()

      assertIs<SaveDailyMemoResult.Updated>(result)
      assertEquals("#habits/daily 2026-12-30\n\nknee hurts\n", repository.memos.single().content)
    }

  @Test
  fun `when habit is already marked then writes nothing`() =
    runTest {
      val repository = repositoryWith("memos/day", "#habits/daily 2026-12-30\n\n#habits/gym\n")

      val results = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)(date, mapOf("#habits/gym" to true), isDeleteConfirmed = false)

      assertEquals(emptyList(), results)
      assertEquals(0, repository.createMemoCalls + repository.updateMemoCalls)
      assertEquals("#habits/daily 2026-12-30\n\n#habits/gym\n", repository.memos.single().content)
    }

  @Test
  fun `when day has no memo and habit is unmarked then writes nothing`() =
    runTest {
      val repository = FakeStatefulMemosRepository()

      val results = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)(date, mapOf("#habits/gym" to false), isDeleteConfirmed = false)

      assertEquals(emptyList(), results)
      assertEquals(emptyList(), repository.memos)
    }

  // ========== Two memos of one date ==========

  private val morning = Instant.parse("2026-12-30T08:00:00Z")
  private val gymMemo = Memo("memos/1", "#habits/daily 2026-12-30\n\n#habits/gym\n", createTime = morning, updateTime = morning)
  private val readMemo =
    Memo("memos/2", "#habits/daily 2026-12-30\n\n#habits/read\n", createTime = morning + 1.hours, updateTime = morning + 1.hours)

  @Test
  fun `when water is clicked on a day with two memos then marks of both stay and only the older memo is written`() =
    runTest {
      assertWaterClicksWriteOnly(main = gymMemo, extra = readMemo)
    }

  @Test
  fun `when the older memo was updated last then water clicks still write only the older memo`() =
    runTest {
      assertWaterClicksWriteOnly(main = gymMemo.copy(updateTime = morning + 2.hours), extra = readMemo)
    }

  @Test
  fun `when two memos have the same create time then water clicks write only the first name`() =
    runTest {
      listOf(morning, morning + 2.hours).forEach { gymUpdated ->
        assertWaterClicksWriteOnly(main = gymMemo.copy(updateTime = gymUpdated), extra = readMemo.copy(createTime = morning))
      }
    }

  @Test
  fun `when a memo has no create time then water clicks write only the one that has it`() =
    runTest {
      listOf(morning, morning + 2.hours).forEach { gymUpdated ->
        assertWaterClicksWriteOnly(
          main = gymMemo.copy(updateTime = gymUpdated),
          extra = readMemo.copy(name = "memos/0", createTime = null),
        )
      }
    }

  private suspend fun assertWaterClicksWriteOnly(
    main: Memo,
    extra: Memo,
  ) {
    val repository = FakeStatefulMemosRepository(main, extra)
    val useCase = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)

    val shown =
      List(3) {
        useCase(date, mapOf("#habits/water" to ("#habits/water" !in repository.shownMarks())), isDeleteConfirmed = false)
        repository.shownMarks()
      }

    assertEquals(
      listOf(
        listOf("#habits/gym", "#habits/read", "#habits/water"),
        listOf("#habits/gym", "#habits/read"),
        listOf("#habits/gym", "#habits/read", "#habits/water"),
      ),
      shown,
    )
    assertEquals(extra, repository.memos.single { it.name == extra.name })
  }

  private suspend fun FakeStatefulMemosRepository.shownMarks(): List<String> {
    val list = habitList("2026-12-01T12:00:00Z", "gym" to "gym", "read" to "read", "water" to "water")
    val journal = journal(lists = listOf(list), days = journalOf(cachedMemos()).days)
    val day = BuildHabitDayUseCase(journal, date, TimeZone.UTC)
    return assertNotNull(day).habitStatuses.filter { it.done }.map { "#habits/${it.tag}" }
  }

  // ========== Concurrent and repeated writes ==========

  @Test
  fun `when concurrent marks for same date then all land in one memo`() =
    runTest {
      val repository = FakeStatefulMemosRepository()
      val useCase = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)

      val results =
        listOf(
          async { useCase(date, mapOf("#habits/gym" to true), isDeleteConfirmed = false).single() },
          async { useCase(date, mapOf("#habits/read" to true), isDeleteConfirmed = false).single() },
          async { useCase(date, mapOf("#habits/water" to true), isDeleteConfirmed = false).single() },
        ).awaitAll()

      assertEquals(1, results.count { it is SaveDailyMemoResult.Created })
      assertEquals(2, results.count { it is SaveDailyMemoResult.Updated })
      assertEquals("#habits/daily 2026-12-30\n\n#habits/gym\n#habits/read\n#habits/water\n", repository.memos.single().content)
    }

  @Test
  fun `when the same mark is set twice then it stays set`() =
    runTest {
      val repository = FakeStatefulMemosRepository()
      val useCase = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)

      useCase(date, mapOf("#habits/gym" to true), isDeleteConfirmed = false)
      val second = useCase(date, mapOf("#habits/gym" to true), isDeleteConfirmed = false)

      assertEquals(emptyList(), second)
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
  ) = FakeStatefulMemosRepository(Memo(name = name, content = content, createTime = configCreateTime))

  @Test
  fun `when marking on config day with daily walk config then creates separate daily memo`() =
    runTest {
      val repository = repositoryWithMemoOnConfigDay("memos/config", dailyWalkConfigContent)

      val useCase = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)
      val result = useCase(configDate, mapOf("#habits/daily_walk" to true), isDeleteConfirmed = false).single()

      assertIs<SaveDailyMemoResult.Created>(result)
      assertNotEquals("memos/config", result.memo.name)
      assertEquals(0, repository.updateMemoCalls)
      assertEquals(dailyWalkConfigContent, repository.memos.single { it.name == "memos/config" }.content)
      assertEquals("#habits/daily $configDate\n\n#habits/daily_walk\n", result.memo.content)
    }

  @Test
  fun `when second mark on config day then updates daily memo not config`() =
    runTest {
      val repository = repositoryWithMemoOnConfigDay("memos/config", dailyWalkConfigContent)
      val useCase = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)

      val first = useCase(configDate, mapOf("#habits/daily_walk" to true), isDeleteConfirmed = false).single()
      val second = useCase(configDate, mapOf("#habits/exercise" to true), isDeleteConfirmed = false).single()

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
      val useCase = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)

      val first = useCase(configDate, mapOf("#habits/daily_walk" to true), isDeleteConfirmed = false).single()
      val second = useCase(configDate, mapOf("#habits/daily_walk" to false), isDeleteConfirmed = true).single()

      assertIs<SaveDailyMemoResult.Created>(first)
      assertEquals(SaveDailyMemoResult.Deleted(first.memo.name), second)
      assertEquals(listOf("memos/config"), repository.memos.map { it.name })
      assertEquals(dailyWalkConfigContent, repository.memos.single().content)
    }

  // ========== Only a dated header makes a daily memo ==========

  @Test
  fun `when habit named config is marked then next mark updates the same daily memo`() =
    runTest {
      val repository = FakeStatefulMemosRepository()
      val useCase = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)

      val first = useCase(date, mapOf("#habits/config" to true), isDeleteConfirmed = false).single()
      val second = useCase(date, mapOf("#habits/exercise" to true), isDeleteConfirmed = false).single()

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

        val useCase = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)
        val result = useCase(configDate, mapOf("#habits/exercise" to true), isDeleteConfirmed = false).single()

        assertIs<SaveDailyMemoResult.Created>(result)
        assertEquals("#habits/daily $configDate\n\n#habits/exercise\n", result.memo.content)
        assertEquals(0, repository.updateMemoCalls)
        assertEquals(note, repository.memos.single { it.name == "memos/note" }.content)
      }
    }

  @Test
  fun `when config header in other case lists habit tagged habits daily then marking keeps the config`() =
    runTest {
      val mixedCaseConfigContent = "#Habits_Config\nExercise | #habits/exercise\nDaily | #habits/daily"
      val repository = repositoryWithMemoOnConfigDay("memos/mixed", mixedCaseConfigContent)

      val useCase = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)

      val result = useCase(configDate, mapOf("#habits/exercise" to true), isDeleteConfirmed = false).single()

      assertIs<SaveDailyMemoResult.Created>(result)
      assertEquals(mixedCaseConfigContent, repository.memos.single { it.name == "memos/mixed" }.content)
    }

  // ========== Failures ==========

  @Test
  fun `when create fails then returns error`() =
    runTest {
      val repository = FakeMemosRepository().apply { createMemoResult = Result.failure(Exception("Network error")) }

      val result = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)(date, mapOf("#habits/gym" to true), isDeleteConfirmed = false).single()

      assertIs<SaveDailyMemoResult.Error>(result)
      assertEquals("Network error", result.exception.message)
    }

  @Test
  fun `when update fails then returns error`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = listOf(Memo(name = "memos/day", content = "#habits/daily 2026-12-30\n\n#habits/read\n"))
          updateMemoResult = Result.failure(Exception("Update failed"))
        }

      val result = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)(date, mapOf("#habits/gym" to true), isDeleteConfirmed = false).single()

      assertIs<SaveDailyMemoResult.Error>(result)
      assertEquals("Update failed", result.exception.message)
    }

  @Test
  fun `when the second of two writes fails then returns the first result and the error`() =
    runTest {
      val gymInExtra = readMemo.copy(content = "#habits/daily 2026-12-30\n\n#habits/gym\n#habits/read\n")
      val repository = FakeStatefulMemosRepository(gymMemo, gymInExtra).apply { failingUpdate = "memos/2" }

      val results = SaveDailyHabitMemoUseCase(repository, NO_QUEUE)(date, mapOf("#habits/gym" to false), isDeleteConfirmed = false)

      assertEquals(2, results.size)
      assertEquals(SaveDailyMemoResult.Updated(repository.memos.first()), results[0])
      assertEquals("Disk full", assertIs<SaveDailyMemoResult.Error>(results[1]).exception.message)
      assertEquals("#habits/daily 2026-12-30\n\n", repository.memos.first().content)
      assertEquals(gymInExtra, repository.memos.last())
    }

  @Test
  fun `when cancelled then CancellationException propagates`() =
    runTest {
      val repository = FakeMemosRepository().apply { createMemoResult = Result.failure(CancellationException("cancelled")) }

      assertFailsWith<CancellationException> {
        SaveDailyHabitMemoUseCase(repository, NO_QUEUE)(date, mapOf("#habits/gym" to true), isDeleteConfirmed = false).single()
      }
    }
}
