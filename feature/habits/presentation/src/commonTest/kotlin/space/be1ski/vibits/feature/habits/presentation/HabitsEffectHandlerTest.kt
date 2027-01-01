package space.be1ski.vibits.feature.habits.presentation
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.ActivitySummary
import space.be1ski.vibits.feature.habits.domain.model.PrewarmResult
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveHabitsConfigMemoUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsActivityEffectHandler
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffectHandler
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsMemoEffectHandler
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsRefreshEffectHandler
import space.be1ski.vibits.feature.habits.presentation.state.HabitsDialogError
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HabitsEffectHandlerTest {
  @Test
  fun `when CreateMemo with config content succeeds then emits MemoSaved`() =
    runTest {
      val configContent = "#habits/config\n\nExercise | exercise | #4CAF50"
      val expectedMemo = Memo(name = "memos/1", content = configContent)
      val repository =
        FakeMemosRepository().apply {
          createMemoResult = Result.success(expectedMemo)
        }
      val handler = createHandler(repository)

      val actions = handler(HabitsEffect.CreateMemo(content = configContent, saveId = 7)).toList()

      assertEquals(listOf(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
      assertEquals(1, repository.createMemoCalls)
    }

  @Test
  fun `when CreateMemo with config content fails then emits MemoOperationFailed`() =
    runTest {
      val configContent = "#habits/config\n\nExercise | exercise | #4CAF50"
      val repository =
        FakeMemosRepository().apply {
          createMemoResult = Result.failure(Exception("Storage error"))
        }
      val handler = createHandler(repository)

      val actions = handler(HabitsEffect.CreateMemo(content = configContent, saveId = 7)).toList()

      assertEquals(listOf(HabitsAction.Response.MemoOperationFailed(saveId = 7, HabitsDialogError.NOT_SAVED)), actions)
    }

  @Test
  fun `when UpdateMemo effect succeeds then emits MemoSaved`() =
    runTest {
      val expectedMemo = Memo(name = "memos/1", content = "updated")
      val repository =
        FakeMemosRepository().apply {
          updateMemoResult = Result.success(expectedMemo)
        }
      val handler = createHandler(repository)

      val actions =
        handler(
          HabitsEffect.UpdateMemo(Memo("memos/1", "opened text"), content = "updated", saveId = 7),
        ).toList()

      assertEquals(listOf(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
      assertEquals(1, repository.updateMemoCalls)
    }

  @Test
  fun `when UpdateMemo effect fails then emits MemoOperationFailed`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          updateMemoResult = Result.failure(Exception("Update failed"))
        }
      val handler = createHandler(repository)

      val actions =
        handler(
          HabitsEffect.UpdateMemo(Memo("memos/1", "opened text"), content = "updated", saveId = 7),
        ).toList()

      assertEquals(listOf(HabitsAction.Response.MemoOperationFailed(saveId = 7, HabitsDialogError.NOT_SAVED)), actions)
    }

  @Test
  fun `when DeleteMemo effect succeeds then emits MemoSaved`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          deleteMemoResult = Result.success("memos/1")
        }
      val handler = createHandler(repository)

      val actions = handler(HabitsEffect.DeleteMemo(Memo("memos/1", "opened text"), saveId = 7)).toList()

      assertEquals(listOf(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
      assertEquals(Memo("memos/1", "opened text"), repository.lastDelete)
    }

  @Test
  fun `when DeleteMemo effect fails then emits MemoOperationFailed`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          deleteMemoResult = Result.failure(Exception("Delete failed"))
        }
      val handler = createHandler(repository)

      val actions = handler(HabitsEffect.DeleteMemo(Memo("memos/1", "opened text"), saveId = 7)).toList()

      assertEquals(listOf(HabitsAction.Response.MemoOperationFailed(saveId = 7, HabitsDialogError.NOT_DELETED)), actions)
    }

  @Test
  fun `when RefreshMemos effect then calls onRefresh callback`() =
    runTest {
      var refreshCalled = false
      val handler = createHandler(onRefresh = { refreshCalled = true })

      handler(HabitsEffect.RefreshMemos).toList()

      assertTrue(refreshCalled)
    }

  @Test
  fun `when SaveDailyMarks on a day without memo then emits MemoSaved`() =
    runTest {
      val expectedMemo = Memo(name = "memos/1", content = "#habits/daily 2026-01-30\n\n#habits/exercise\n")
      val repository = FakeMemosRepository().apply { createMemoResult = Result.success(expectedMemo) }
      val handler = createHandler(repository)

      val effect =
        HabitsEffect.SaveDailyMarks(
          LocalDate(2026, 1, 30),
          mapOf("#habits/exercise" to true),
          saveId = 7,
        )
      val actions = handler(effect).toList()

      assertEquals(listOf(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/exercise\n", repository.lastCreatedContent)
    }

  @Test
  fun `when SaveDailyMarks finds a memo for the date then updates instead of creating`() =
    runTest {
      val existingMemo = Memo(name = "memos/existing", content = "#habits/daily 2026-01-30\n\n- [x] #habits/meditation")
      val updatedMemo = existingMemo.copy(content = "#habits/daily 2026-01-30\n\n- [x] #habits/meditation\n#habits/exercise\n")
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = listOf(existingMemo)
          updateMemoResult = Result.success(updatedMemo)
        }
      val handler = createHandler(repository)

      val effect =
        HabitsEffect.SaveDailyMarks(
          LocalDate(2026, 1, 30),
          mapOf("#habits/exercise" to true),
          saveId = 7,
        )
      val actions = handler(effect).toList()

      assertEquals(listOf(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
      assertEquals(0, repository.createMemoCalls, "Should not create when memo exists")
      assertEquals(1, repository.updateMemoCalls, "Should update existing memo")
    }

  @Test
  fun `when RunPrewarmAllRanges effect then the activity handler answers with PrewarmSucceeded`() =
    runTest {
      val journal = journal(thoughts = listOf(thought("#habits/exercise", "2026-01-20T08:00:00Z")))
      val inputs = PrewarmInputs(memosRevision = 2, appMode = AppMode.ONLINE, today = LocalDate(2026, 1, 20))
      val result =
        PrewarmResult(
          range = ActivityRange.Week(LocalDate(2026, 1, 19)),
          mode = ActivityMode.POSTS,
          appMode = AppMode.ONLINE,
          weekData = ActivitySummary(weeks = emptyList(), maxDaily = 1, maxWeekly = 1),
          lists = emptyList(),
          successRate = null,
        )
      val handler = createHandler(prewarm = { _, _, _ -> listOf(result) })

      val actions = handler(HabitsEffect.RunPrewarmAllRanges(journal, inputs)).toList()

      assertEquals(listOf(HabitsAction.Cache.PrewarmSucceeded(inputs, listOf(result))), actions)
    }

  private fun createHandler(
    repository: FakeMemosRepository = FakeMemosRepository(),
    onRefresh: () -> Unit = {},
    prewarm: suspend (Journal, AppMode, LocalDate) -> List<PrewarmResult> = { _, _, _ -> emptyList() },
  ): HabitsEffectHandler =
    HabitsEffectHandler(
      memoHandler =
        HabitsMemoEffectHandler(
          memosRepository = repository,
          saveDailyHabitMemo = SaveDailyHabitMemoUseCase(repository) { _, _, _ -> null },
          saveHabitsConfigMemo = SaveHabitsConfigMemoUseCase(repository),
        ),
      refreshHandler =
        HabitsRefreshEffectHandler(
          onRefresh = onRefresh,
        ),
      activityHandler = HabitsActivityEffectHandler(prewarm = prewarm),
    )
}
