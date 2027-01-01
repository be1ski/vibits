package space.be1ski.vibits.feature.habits.presentation

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.ActivitySummary
import space.be1ski.vibits.feature.habits.domain.model.PrewarmResult
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsActivityEffectHandler
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffectHandler
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsRefreshEffectHandler
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsSendEffectHandler
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HabitsEffectHandlerTest {
  @Test
  fun `when RefreshMemos effect then calls onRefresh callback`() =
    runTest {
      var refreshCalled = false
      val handler = createHandler(onRefresh = { refreshCalled = true })

      handler(HabitsEffect.RefreshMemos).toList()

      assertTrue(refreshCalled)
    }

  @Test
  fun `when Send effect then the journal gets the change with its owner`() =
    runTest {
      val journal = FakeJournalRepository()
      val marks = SetMarks("id", LocalDate(2026, 1, 20), listOf(Mark("gym", done = true)))

      val actions = createHandler(journal)(HabitsEffect.Send(marks, "offline", saveId = 7)).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.Saved(saveId = 7)), actions)
      assertEquals(listOf<Pair<Command, String?>>(marks to "offline"), journal.sent)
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
    journal: FakeJournalRepository = FakeJournalRepository(),
    onRefresh: () -> Unit = {},
    prewarm: suspend (Journal, AppMode, LocalDate) -> List<PrewarmResult> = { _, _, _ -> emptyList() },
  ): HabitsEffectHandler =
    HabitsEffectHandler(
      sendHandler = HabitsSendEffectHandler(FakeJournals(of = { journal })),
      refreshHandler =
        HabitsRefreshEffectHandler(
          onRefresh = onRefresh,
        ),
      activityHandler = HabitsActivityEffectHandler(prewarm = prewarm),
    )
}
