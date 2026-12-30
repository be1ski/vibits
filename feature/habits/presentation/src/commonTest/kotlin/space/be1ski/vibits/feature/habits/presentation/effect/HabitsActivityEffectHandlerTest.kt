package space.be1ski.vibits.feature.habits.presentation.effect

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import space.be1ski.vibits.core.platform.logging.LogLevel
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.ActivitySummary
import space.be1ski.vibits.feature.habits.domain.model.PrewarmResult
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.PrewarmActivityDataUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class HabitsActivityEffectHandlerTest {
  private val timeZone = TimeZone.UTC

  private val offlineInputs = PrewarmInputs(memosRevision = 1, appMode = AppMode.OFFLINE, today = LocalDate(2026, 2, 1))
  private val onlineInputs = offlineInputs.copy(appMode = AppMode.ONLINE)

  private fun createHandler(): HabitsActivityEffectHandler {
    val buildActivityDataUseCase = BuildActivityDataUseCase(BuildDayDataUseCase())
    val prewarmActivityDataUseCase = PrewarmActivityDataUseCase(CalculateActivityDataUseCase(buildActivityDataUseCase))
    return HabitsActivityEffectHandler(prewarm = prewarmActivityDataUseCase::invoke)
  }

  private suspend fun HabitsActivityEffectHandler.prewarmResults(effect: HabitsEffect.RunPrewarmAllRanges): List<PrewarmResult> =
    assertIs<HabitsAction.Cache.PrewarmSucceeded>(invoke(effect).toList().single()).results

  private fun createMemo(
    name: String,
    content: String,
    date: LocalDate,
  ): Memo =
    Memo(
      name = name,
      content = content,
      createTime = date.atStartOfDayIn(timeZone),
    )

  @Test
  fun `when the prewarm succeeds then PrewarmSucceeded carries the inputs and results`() =
    runTest {
      val memos = listOf(Memo(name = "memos/1", content = "test"))
      val inputs = PrewarmInputs(memosRevision = 5, appMode = AppMode.ONLINE, today = LocalDate(2026, 11, 30))
      val result =
        PrewarmResult(
          range = ActivityRange.Week(LocalDate(2026, 11, 30)),
          mode = ActivityMode.HABITS,
          appMode = AppMode.ONLINE,
          weekData = ActivitySummary(weeks = emptyList(), maxDaily = 3, maxWeekly = 7),
          configTimeline = emptyList(),
          successRate = null,
        )
      var received: Triple<List<Memo>, AppMode, LocalDate>? = null
      val handler =
        HabitsActivityEffectHandler(
          prewarm = { prewarmMemos, appMode, today ->
            received = Triple(prewarmMemos, appMode, today)
            listOf(result)
          },
        )

      val actions = handler(HabitsEffect.RunPrewarmAllRanges(memos, inputs)).toList()

      assertEquals(listOf(HabitsAction.Cache.PrewarmSucceeded(inputs, listOf(result))), actions)
      assertEquals(Triple(memos, AppMode.ONLINE, LocalDate(2026, 11, 30)), received)
    }

  @Test
  fun `when the prewarm throws then PrewarmFailed is emitted`() =
    runTest {
      Log.clear()
      val handler = HabitsActivityEffectHandler(prewarm = { _, _, _ -> throw IllegalStateException("handler-test prewarm failure") })

      val actions = handler(HabitsEffect.RunPrewarmAllRanges(emptyList(), onlineInputs)).toList()

      assertEquals(listOf(HabitsAction.Cache.PrewarmFailed(onlineInputs)), actions)
      val error = Log.logs.single { it.level == LogLevel.ERROR && it.tag == "HabitsActivityEffect" }
      assertTrue("IllegalStateException" in error.message, error.message)
      assertFalse("handler-test prewarm failure" in error.message, error.message)
    }

  @Test
  fun `when the prewarm is cancelled then the cancellation propagates`() =
    runTest {
      val handler = HabitsActivityEffectHandler(prewarm = { _, _, _ -> throw CancellationException("stop") })

      assertFailsWith<CancellationException> {
        handler(HabitsEffect.RunPrewarmAllRanges(emptyList(), onlineInputs)).toList()
      }
    }

  @Test
  fun `when RunPrewarmAllRanges with empty memos then succeeds with no results`() =
    runTest {
      val handler = createHandler()
      val effect = HabitsEffect.RunPrewarmAllRanges(memos = emptyList(), inputs = offlineInputs)

      val actions = handler(effect).toList()

      assertEquals(listOf(HabitsAction.Cache.PrewarmSucceeded(offlineInputs, emptyList())), actions)
    }

  @Test
  fun `when RunPrewarmAllRanges with memos then results carry its app mode`() =
    runTest {
      val handler = createHandler()
      val configMemo =
        createMemo(
          name = "memos/1",
          content = "#habits/config\nExercise | #habits/exercise",
          date = LocalDate(2026, 1, 1),
        )
      val dailyMemo =
        createMemo(
          name = "memos/2",
          content = "#habits/daily 2026-01-30\n\n#habits/exercise",
          date = LocalDate(2026, 1, 30),
        )
      val effect =
        HabitsEffect.RunPrewarmAllRanges(
          memos = listOf(configMemo, dailyMemo),
          inputs = offlineInputs,
        )

      val results = handler.prewarmResults(effect)

      assertTrue(results.isNotEmpty(), "Should return results")
      assertTrue(
        results.all { it.appMode == AppMode.OFFLINE },
        "All results should have appMode OFFLINE",
      )
    }

  @Test
  fun `when RunPrewarmAllRanges then emits both HABITS and POSTS modes`() =
    runTest {
      val handler = createHandler()
      val memo =
        createMemo(
          name = "memos/1",
          content = "Some content",
          date = LocalDate(2026, 1, 15),
        )
      val effect = HabitsEffect.RunPrewarmAllRanges(memos = listOf(memo), inputs = onlineInputs)

      val results = handler.prewarmResults(effect)
      val habitsResults = results.filter { it.mode == ActivityMode.HABITS }
      val postsResults = results.filter { it.mode == ActivityMode.POSTS }

      assertTrue(habitsResults.isNotEmpty(), "Should have HABITS mode results")
      assertTrue(postsResults.isNotEmpty(), "Should have POSTS mode results")
    }

  @Test
  fun `when RunPrewarmAllRanges with online mode then passes online mode to all results`() =
    runTest {
      val handler = createHandler()
      val memo =
        createMemo(
          name = "memos/1",
          content = "Content",
          date = LocalDate(2026, 1, 20),
        )
      val effect = HabitsEffect.RunPrewarmAllRanges(memos = listOf(memo), inputs = onlineInputs)

      val results = handler.prewarmResults(effect)
      assertTrue(results.all { it.appMode == AppMode.ONLINE })
    }

  @Test
  fun `when RunPrewarmAllRanges with demo mode then passes demo mode to all results`() =
    runTest {
      val handler = createHandler()
      val memo =
        createMemo(
          name = "memos/1",
          content = "Demo content",
          date = LocalDate(2026, 1, 10),
        )
      val effect = HabitsEffect.RunPrewarmAllRanges(memos = listOf(memo), inputs = onlineInputs.copy(appMode = AppMode.DEMO))

      val results = handler.prewarmResults(effect)
      assertTrue(results.all { it.appMode == AppMode.DEMO })
    }

  @Test
  fun `when RunPrewarmAllRanges with habits config then includes config timeline in habits mode`() =
    runTest {
      val handler = createHandler()
      val configMemo =
        createMemo(
          name = "memos/1",
          content = "#habits/config\nExercise | #habits/exercise | #4CAF50",
          date = LocalDate(2026, 1, 1),
        )
      val effect =
        HabitsEffect.RunPrewarmAllRanges(
          memos = listOf(configMemo),
          inputs = offlineInputs,
        )

      val habitsResults = handler.prewarmResults(effect).filter { it.mode == ActivityMode.HABITS }
      assertTrue(
        habitsResults.any { it.configTimeline.isNotEmpty() },
        "At least one habits result should have config timeline",
      )
    }

  @Test
  fun `when RunPrewarmAllRanges with daily memos then calculates success rate for habits mode`() =
    runTest {
      val handler = createHandler()
      val configMemo =
        createMemo(
          name = "memos/1",
          content = "#habits/config\nExercise | #habits/exercise",
          date = LocalDate(2026, 1, 1),
        )
      val dailyMemos =
        (1..5).map { day ->
          createMemo(
            name = "memos/${day + 1}",
            content = "#habits/daily 2026-01-0$day\n\n#habits/exercise",
            date = LocalDate(2026, 1, day),
          )
        }
      val effect =
        HabitsEffect.RunPrewarmAllRanges(
          memos = listOf(configMemo) + dailyMemos,
          inputs = offlineInputs,
        )

      val habitsResults = handler.prewarmResults(effect).filter { it.mode == ActivityMode.HABITS }
      assertTrue(
        habitsResults.any { it.successRate != null },
        "At least one habits result should have success rate",
      )
    }
}
