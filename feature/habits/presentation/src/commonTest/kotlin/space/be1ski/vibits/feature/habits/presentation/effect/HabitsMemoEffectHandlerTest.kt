package space.be1ski.vibits.feature.habits.presentation.effect

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atStartOfDayIn
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.DailyMemo
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveHabitsConfigMemoUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.action.openDayAction
import space.be1ski.vibits.feature.habits.presentation.reducer.habitsReducer
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class HabitsMemoEffectHandlerTest {
  private val date = LocalDate(2026, 1, 30)

  private fun createHandler(repository: MemosRepository = FakeMemosRepository()): HabitsMemoEffectHandler {
    val saveDailyUseCase = SaveDailyHabitMemoUseCase(repository)
    val saveConfigUseCase = SaveHabitsConfigMemoUseCase(repository)
    return HabitsMemoEffectHandler(repository, saveDailyUseCase, saveConfigUseCase)
  }

  // ========== SaveDailyMarks Tests ==========

  @Test
  fun `when SaveDailyMarks creates new memo then emits MemoCreated`() =
    runTest {
      val repository = StatefulRepository()

      val actions = createHandler(repository)(HabitsEffect.SaveDailyMarks(date, mapOf("#habits/exercise" to true), null)).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoCreated(repository.memos.single())), actions)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/exercise\n", repository.memos.single().content)
    }

  @Test
  fun `when SaveDailyMarks edits the opened memo then emits MemoUpdated`() =
    runTest {
      val repository =
        StatefulRepository().apply {
          memos.add(Memo(name = "memos/a", content = "#habits/daily 2026-01-30\n\n#habits/exercise\n"))
          memos.add(Memo(name = "memos/b", content = "#habits/daily 2026-01-30\n\n#habits/exercise\n"))
        }

      val actions = createHandler(repository)(HabitsEffect.SaveDailyMarks(date, mapOf("#habits/meditation" to true), "memos/a")).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoUpdated(repository.memos[0])), actions)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/exercise\n#habits/meditation\n", repository.memos[0].content)
    }

  @Test
  fun `when SaveDailyMarks removes the last mark then emits MemoDeleted`() =
    runTest {
      val repository =
        StatefulRepository().apply {
          memos.add(Memo(name = "memos/1", content = "#habits/daily 2026-01-30\n\n#habits/exercise\n"))
        }

      val actions = createHandler(repository)(HabitsEffect.SaveDailyMarks(date, mapOf("#habits/exercise" to false), "memos/1")).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoDeleted("memos/1")), actions)
    }

  @Test
  fun `when SaveDailyMarks fails then emits MemoOperationFailed`() =
    runTest {
      val repository = FakeMemosRepository().apply { createMemoResult = Result.failure(Exception("Network error")) }

      val actions = createHandler(repository)(HabitsEffect.SaveDailyMarks(date, mapOf("#habits/exercise" to true), null)).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoOperationFailed("Network error")), actions)
    }

  @Test
  fun `when single toggle is confirmed twice then the mark stays set`() =
    runTest {
      val repository = StatefulRepository()
      val handler = createHandler(repository)
      val day =
        ContributionDay(
          date = date,
          count = 0,
          totalHabits = 1,
          completionRatio = 0f,
          habitStatuses = listOf(HabitStatus("#habits/exercise", "Exercise", done = false)),
          dailyMemo = null,
          inRange = true,
        )
      val state = HabitsState(singleToggleDay = day, singleToggleHabitTag = "#habits/exercise")

      val actions =
        List(2) { habitsReducer.invoke(HabitsAction.SingleToggle.ConfirmSingleHabitToggle, state).effects.commands }
          .flatten()
          .filterIsInstance<HabitsEffect.Memo>()
          .flatMap { handler(it).toList() }

      assertEquals("#habits/daily 2026-01-30\n\n#habits/exercise\n", repository.memos.single().content)
      assertEquals(
        listOf(HabitsAction.Response.MemoCreated(repository.memos.single()), HabitsAction.Response.MemoUnchanged),
        actions,
      )
    }

  @Test
  fun `when Save leaves nothing and another mark arrived meanwhile then confirmed delete keeps the memo`() =
    runTest {
      val repository = repositoryWithGym()
      val confirmDelete = uncheckGymAndConfirmDelete(repository.memos.single(), HabitsAction.Editor.ConfirmEditor)
      repository.updateMemo("memos/1", "#habits/daily 2026-01-30\n\n#habits/gym\n#habits/read\n")

      val actions = createHandler(repository)(confirmDelete).toList()

      assertEquals("#habits/daily 2026-01-30\n\n#habits/read\n", repository.memos.single().content)
      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoUpdated(repository.memos.single())), actions)
    }

  @Test
  fun `when Save leaves nothing and nothing arrived then confirmed delete removes the memo`() =
    runTest {
      val repository = repositoryWithGym()
      val confirmDelete = uncheckGymAndConfirmDelete(repository.memos.single(), HabitsAction.Editor.ConfirmEditor)

      val actions = createHandler(repository)(confirmDelete).toList()

      assertEquals(emptyList(), repository.memos.toList())
      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoDeleted("memos/1")), actions)
    }

  @Test
  fun `when Delete is requested and another mark arrived meanwhile then confirmed delete removes the memo`() =
    runTest {
      val repository = repositoryWithGym()
      val confirmDelete = uncheckGymAndConfirmDelete(repository.memos.single(), HabitsAction.Editor.RequestDelete)
      repository.updateMemo("memos/1", "#habits/daily 2026-01-30\n\n#habits/gym\n#habits/read\n")

      val actions = createHandler(repository)(confirmDelete).toList()

      assertEquals(emptyList(), repository.memos.toList())
      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoDeleted("memos/1")), actions)
    }

  private fun repositoryWithGym() =
    StatefulRepository().apply {
      memos.add(Memo(name = "memos/1", content = "#habits/daily 2026-01-30\n\n#habits/gym\n"))
    }

  private fun uncheckGymAndConfirmDelete(
    memo: Memo,
    origin: HabitsAction.Editor,
  ): HabitsEffect.Memo {
    val steps =
      listOf(
        assertNotNull(openDayAction(emptyList(), date, DailyMemo(memo.name, memo.content))),
        HabitsAction.Editor.ToggleHabit("#habits/gym", false),
        origin,
      )
    val confirming = steps.fold(HabitsState()) { state, action -> habitsReducer.invoke(action, state).state }
    val commands = habitsReducer.invoke(HabitsAction.Editor.ConfirmDelete, confirming).effects.commands
    return assertIs<HabitsEffect.Memo>(commands.single())
  }

  // ========== CreateMemo Tests ==========

  @Test
  fun `when CreateMemo with config content then creates directly`() =
    runTest {
      val expectedMemo = Memo(name = "memos/config", content = "#habits/config\ntest")
      val repository =
        FakeMemosRepository().apply {
          createMemoResult = Result.success(expectedMemo)
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.CreateMemo("#habits/config\ntest")

      val actions = handler(effect).toList()

      assertEquals(1, actions.size)
      assertIs<HabitsAction.Response.MemoCreated>(actions[0])
      assertEquals(1, repository.createMemoCalls)
    }

  @Test
  fun `when CreateMemo with config-alt content then creates directly`() =
    runTest {
      val expectedMemo = Memo(name = "memos/config", content = "#habits_config\ntest")
      val repository =
        FakeMemosRepository().apply {
          createMemoResult = Result.success(expectedMemo)
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.CreateMemo("#habits_config\ntest")

      val actions = handler(effect).toList()

      assertEquals(1, actions.size)
      assertIs<HabitsAction.Response.MemoCreated>(actions[0])
    }

  @Test
  fun `when CreateMemo with config header in other case then creates config directly`() =
    runTest {
      val content = "#Habits_Config\nExercise | #habits/exercise"
      val repository =
        FakeMemosRepository().apply {
          createMemoResult = Result.success(Memo(name = "memos/config", content = content))
        }
      val handler = createHandler(repository)

      val actions = handler(HabitsEffect.CreateMemo(content)).toList()

      assertIs<HabitsAction.Response.MemoCreated>(actions.single())
      assertEquals(1, repository.createMemoCalls)
    }

  @Test
  fun `when CreateMemo config fails then emits MemoOperationFailed`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          createMemoResult = Result.failure(Exception("Failed"))
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.CreateMemo("#habits/config\ntest")

      val actions = handler(effect).toList()

      assertEquals(1, actions.size)
      assertIs<HabitsAction.Response.MemoOperationFailed>(actions[0])
    }

  // ========== UpdateMemo Tests ==========

  @Test
  fun `when UpdateMemo succeeds then emits MemoUpdated`() =
    runTest {
      val updatedMemo = Memo(name = "memos/1", content = "updated")
      val repository =
        FakeMemosRepository().apply {
          updateMemoResult = Result.success(updatedMemo)
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.UpdateMemo("memos/1", "updated")

      val actions = handler(effect).toList()

      assertEquals(1, actions.size)
      assertIs<HabitsAction.Response.MemoUpdated>(actions[0])
      assertEquals(1, repository.updateMemoCalls)
    }

  @Test
  fun `when UpdateMemo fails then emits MemoOperationFailed`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          updateMemoResult = Result.failure(Exception("Update failed"))
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.UpdateMemo("memos/1", "updated")

      val actions = handler(effect).toList()

      assertEquals(1, actions.size)
      val action = actions[0]
      assertIs<HabitsAction.Response.MemoOperationFailed>(action)
      assertEquals("Update failed", action.error)
    }

  // ========== DeleteMemo Tests ==========

  @Test
  fun `when DeleteMemo succeeds then emits MemoDeleted`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          deleteMemoResult = Result.success(Unit)
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.DeleteMemo("memos/1")

      val actions = handler(effect).toList()

      assertEquals(1, actions.size)
      val action = actions[0]
      assertIs<HabitsAction.Response.MemoDeleted>(action)
      assertEquals("memos/1", action.name)
    }

  @Test
  fun `when DeleteMemo fails then emits MemoOperationFailed`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          deleteMemoResult = Result.failure(Exception("Delete failed"))
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.DeleteMemo("memos/1")

      val actions = handler(effect).toList()

      assertEquals(1, actions.size)
      val action = actions[0]
      assertIs<HabitsAction.Response.MemoOperationFailed>(action)
      assertEquals("Delete failed", action.error)
    }

  // ========== SaveConfig Tests ==========

  @Test
  fun `when SaveConfig with no existing config then emits MemoCreated`() =
    runTest {
      val expectedMemo = Memo(name = "memos/config", content = "#habits/config\nExercise | #habits/exercise")
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = emptyList()
          createMemoResult = Result.success(expectedMemo)
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.SaveConfig("#habits/config\nExercise | #habits/exercise")

      val actions = handler(effect).toList()

      assertEquals(1, actions.size)
      assertIs<HabitsAction.Response.MemoCreated>(actions[0])
    }

  @Test
  fun `when SaveConfig with today config existing then emits MemoUpdated`() =
    runTest {
      val timeZone =
        kotlinx.datetime.TimeZoneContext.System
          .currentTimeZone()
      val todayInstant =
        space.be1ski.vibits.core.platform.date
          .currentLocalDate()
          .atStartOfDayIn(timeZone) + kotlin.time.Duration.parse("12h")
      val existingConfig =
        Memo(
          name = "memos/existing-config",
          content = "#habits/config\nExercise | #habits/exercise",
          createTime = todayInstant,
        )
      val updatedMemo =
        Memo(name = "memos/existing-config", content = "#habits/config\nExercise | #habits/exercise\nReading | #habits/reading")
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = listOf(existingConfig)
          updateMemoResult = Result.success(updatedMemo)
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.SaveConfig("#habits/config\nExercise | #habits/exercise\nReading | #habits/reading")

      val actions = handler(effect).toList()

      assertEquals(1, actions.size)
      assertIs<HabitsAction.Response.MemoUpdated>(actions[0])
    }

  @Test
  fun `when SaveConfig fails then emits MemoOperationFailed`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = emptyList()
          createMemoResult = Result.failure(Exception("Save failed"))
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.SaveConfig("#habits/config\nExercise | #habits/exercise")

      val actions = handler(effect).toList()

      assertEquals(1, actions.size)
      val action = actions[0]
      assertIs<HabitsAction.Response.MemoOperationFailed>(action)
      assertEquals("Save failed", action.error)
    }

  // ========== Cancellation Tests ==========

  @Test
  fun `when CreateMemo config cancelled then CancellationException propagates`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          createMemoResult = Result.failure(CancellationException("cancelled"))
        }
      val handler = createHandler(repository)

      assertFailsWith<CancellationException> {
        handler(HabitsEffect.CreateMemo("#habits/config\ntest")).toList()
      }
    }

  @Test
  fun `when UpdateMemo cancelled then CancellationException propagates`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          updateMemoResult = Result.failure(CancellationException("cancelled"))
        }
      val handler = createHandler(repository)

      assertFailsWith<CancellationException> {
        handler(HabitsEffect.UpdateMemo("memos/1", "updated")).toList()
      }
    }

  @Test
  fun `when DeleteMemo cancelled then CancellationException propagates`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          deleteMemoResult = Result.failure(CancellationException("cancelled"))
        }
      val handler = createHandler(repository)

      assertFailsWith<CancellationException> {
        handler(HabitsEffect.DeleteMemo("memos/1")).toList()
      }
    }

  // ========== Helper Classes ==========

  private class StatefulRepository : MemosRepository {
    val memos = mutableListOf<Memo>()
    private var nextId = 1

    override suspend fun cachedMemos(): List<Memo> = memos.toList()

    override suspend fun listMemos(): List<Memo> = memos.toList()

    override suspend fun createMemo(content: String): Memo {
      val memo = Memo(name = "memos/${nextId++}", content = content)
      memos.add(memo)
      return memo
    }

    override suspend fun updateMemo(
      name: String,
      content: String,
    ): Memo {
      val index = memos.indexOfFirst { it.name == name }
      val updated = memos[index].copy(content = content)
      memos[index] = updated
      return updated
    }

    override suspend fun deleteMemo(name: String) {
      memos.removeAll { it.name == name }
    }
  }
}
