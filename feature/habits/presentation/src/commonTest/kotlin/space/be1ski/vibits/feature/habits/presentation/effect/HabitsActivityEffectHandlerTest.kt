package space.be1ski.vibits.feature.habits.presentation.effect

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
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
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class HabitsActivityEffectHandlerTest {
  private val offlineInputs = PrewarmInputs(journalRevision = 1, appMode = AppMode.OFFLINE, today = LocalDate(2026, 2, 1))
  private val onlineInputs = offlineInputs.copy(appMode = AppMode.ONLINE)

  private fun createHandler(): HabitsActivityEffectHandler {
    val buildActivityDataUseCase = BuildActivityDataUseCase(BuildDayDataUseCase())
    val prewarmActivityDataUseCase = PrewarmActivityDataUseCase(CalculateActivityDataUseCase(buildActivityDataUseCase))
    return HabitsActivityEffectHandler(prewarm = prewarmActivityDataUseCase::invoke)
  }

  private suspend fun HabitsActivityEffectHandler.prewarmResults(effect: HabitsEffect.RunPrewarmAllRanges): List<PrewarmResult> =
    assertIs<HabitsAction.Cache.PrewarmSucceeded>(invoke(effect).toList().single()).results

  @Test
  fun `when the prewarm succeeds then PrewarmSucceeded carries the inputs and results`() =
    runTest {
      val journal = journal(thoughts = listOf(thought("test", "2026-11-30T08:00:00Z")))
      val inputs = PrewarmInputs(journalRevision = 5, appMode = AppMode.ONLINE, today = LocalDate(2026, 11, 30))
      val result =
        PrewarmResult(
          range = ActivityRange.Week(LocalDate(2026, 11, 30)),
          mode = ActivityMode.HABITS,
          appMode = AppMode.ONLINE,
          weekData = ActivitySummary(weeks = emptyList(), maxDaily = 3, maxWeekly = 7),
          lists = emptyList(),
          successRate = null,
        )
      var received: Triple<Journal, AppMode, LocalDate>? = null
      val handler =
        HabitsActivityEffectHandler(
          prewarm = { prewarmJournal, appMode, today ->
            received = Triple(prewarmJournal, appMode, today)
            listOf(result)
          },
        )

      val actions = handler(HabitsEffect.RunPrewarmAllRanges(journal, inputs)).toList()

      assertEquals(listOf(HabitsAction.Cache.PrewarmSucceeded(inputs, listOf(result))), actions)
      assertEquals(Triple(journal, AppMode.ONLINE, LocalDate(2026, 11, 30)), received)
    }

  @Test
  fun `when the prewarm throws then PrewarmFailed is emitted`() =
    runTest {
      Log.clear()
      val handler = HabitsActivityEffectHandler(prewarm = { _, _, _ -> throw IllegalStateException("handler-test prewarm failure") })

      val actions = handler(HabitsEffect.RunPrewarmAllRanges(emptyJournal, onlineInputs)).toList()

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
        handler(HabitsEffect.RunPrewarmAllRanges(emptyJournal, onlineInputs)).toList()
      }
    }

  @Test
  fun `when RunPrewarmAllRanges with an empty journal then succeeds with no results`() =
    runTest {
      val handler = createHandler()
      val effect = HabitsEffect.RunPrewarmAllRanges(journal = emptyJournal, inputs = offlineInputs)

      val actions = handler(effect).toList()

      assertEquals(listOf(HabitsAction.Cache.PrewarmSucceeded(offlineInputs, emptyList())), actions)
    }

  @Test
  fun `when RunPrewarmAllRanges with a list and a day then results carry its app mode`() =
    runTest {
      val handler = createHandler()
      val list = habitList("2026-01-01T00:00:00Z", "exercise" to "Exercise")
      val effect =
        HabitsEffect.RunPrewarmAllRanges(
          journal = journal(lists = listOf(list), days = listOf(day("2026-01-30", "exercise"))),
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
      val journal = journal(thoughts = listOf(thought("Some content", "2026-01-15T00:00:00Z")))
      val effect = HabitsEffect.RunPrewarmAllRanges(journal = journal, inputs = onlineInputs)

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
      val journal = journal(thoughts = listOf(thought("Content", "2026-01-20T00:00:00Z")))
      val effect = HabitsEffect.RunPrewarmAllRanges(journal = journal, inputs = onlineInputs)

      val results = handler.prewarmResults(effect)
      assertTrue(results.all { it.appMode == AppMode.ONLINE })
    }

  @Test
  fun `when RunPrewarmAllRanges with demo mode then passes demo mode to all results`() =
    runTest {
      val handler = createHandler()
      val journal = journal(thoughts = listOf(thought("Demo content", "2026-01-10T00:00:00Z")))
      val effect = HabitsEffect.RunPrewarmAllRanges(journal = journal, inputs = onlineInputs.copy(appMode = AppMode.DEMO))

      val results = handler.prewarmResults(effect)
      assertTrue(results.all { it.appMode == AppMode.DEMO })
    }

  @Test
  fun `when RunPrewarmAllRanges with habits config then includes config timeline in habits mode`() =
    runTest {
      val handler = createHandler()
      val list = habitList("2026-01-01T00:00:00Z", "exercise" to "Exercise")
      val effect =
        HabitsEffect.RunPrewarmAllRanges(
          journal = journal(lists = listOf(list)),
          inputs = offlineInputs,
        )

      val habitsResults = handler.prewarmResults(effect).filter { it.mode == ActivityMode.HABITS }
      assertTrue(
        habitsResults.any { it.lists.isNotEmpty() },
        "At least one habits result should have config timeline",
      )
    }

  @Test
  fun `when RunPrewarmAllRanges with days then calculates success rate for habits mode`() =
    runTest {
      val handler = createHandler()
      val list = habitList("2026-01-01T00:00:00Z", "exercise" to "Exercise")
      val days = (1..5).map { day("2026-01-0$it", "exercise") }
      val effect =
        HabitsEffect.RunPrewarmAllRanges(
          journal = journal(lists = listOf(list), days = days),
          inputs = offlineInputs,
        )

      val habitsResults = handler.prewarmResults(effect).filter { it.mode == ActivityMode.HABITS }
      assertTrue(
        habitsResults.any { it.successRate != null },
        "At least one habits result should have success rate",
      )
    }
}
