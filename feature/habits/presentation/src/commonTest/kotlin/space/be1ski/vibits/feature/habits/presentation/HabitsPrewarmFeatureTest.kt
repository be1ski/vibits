package space.be1ski.vibits.feature.habits.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.FeatureImpl
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.model.PrewarmResult
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveHabitsConfigMemoUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsActivityEffectHandler
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffectHandler
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsMemoEffectHandler
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsRefreshEffectHandler
import space.be1ski.vibits.feature.habits.presentation.reducer.habitsReducer
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmOutcome
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@OptIn(ExperimentalCoroutinesApi::class)
class HabitsPrewarmFeatureTest {
  private val inputs = PrewarmInputs(memosRevision = 5, appMode = AppMode.ONLINE, today = LocalDate(2026, 11, 30))
  private val journal = journal(thoughts = listOf(thought("test", "2026-11-30T08:00:00Z")))

  @Test
  fun `when the prewarm fails then the feature keeps handling effects`() =
    runTest {
      var refreshes = 0
      val feature = habitsFeature(prewarm = { _, _, _ -> throw IllegalStateException("boom") }, onRefresh = { refreshes++ })
      feature.launchIn(backgroundScope)

      feature.send(HabitsAction.Cache.RequestPrewarmAllRanges(journal, inputs))
      runCurrent()

      assertEquals(PrewarmOutcome(inputs, failed = true), feature.state.value.lastFinishedPrewarm)
      assertFalse(feature.state.value.isInitialLoading)

      feature.send(HabitsAction.Response.MemoSaved(saveId = 1))
      runCurrent()

      assertEquals(1, refreshes)
    }

  @Test
  fun `when a request arrives during a slow prewarm then no second prewarm runs`() =
    runTest {
      val received = mutableListOf<Journal>()
      val pending = mutableListOf<CompletableDeferred<List<PrewarmResult>>>()
      val feature =
        habitsFeature(
          prewarm = { journal, _, _ ->
            received += journal
            CompletableDeferred<List<PrewarmResult>>().also { pending += it }.await()
          },
        )
      feature.launchIn(backgroundScope)
      val journalRev4 = journal(thoughts = listOf(thought("revision 4", "2026-11-29T08:00:00Z")))
      val journalRev5 = journal(thoughts = listOf(thought("revision 5", "2026-11-30T08:00:00Z")))

      feature.send(HabitsAction.Cache.RequestPrewarmAllRanges(journalRev4, inputs.copy(memosRevision = 4)))
      runCurrent()
      feature.send(HabitsAction.Cache.RequestPrewarmAllRanges(journalRev5, inputs.copy(memosRevision = 5)))
      runCurrent()

      assertEquals(listOf(journalRev4), received)

      pending.single().complete(emptyList())
      runCurrent()

      assertEquals(listOf(journalRev4), received)
      assertFalse(feature.state.value.isInitialLoading)
      assertEquals(4, feature.state.value.lastSucceededPrewarmRevision)

      feature.send(HabitsAction.Cache.RequestPrewarmAllRanges(journalRev5, inputs.copy(memosRevision = 5)))
      runCurrent()

      assertEquals(listOf(journalRev4, journalRev5), received)
    }

  private fun habitsFeature(
    prewarm: suspend (Journal, AppMode, LocalDate) -> List<PrewarmResult>,
    onRefresh: () -> Unit = {},
  ): FeatureImpl<HabitsAction, HabitsState, *, Nothing> {
    val repository = FakeMemosRepository()
    return FeatureImpl(
      name = "habits",
      initialState = HabitsState(),
      reducer = habitsReducer,
      effectHandler =
        HabitsEffectHandler(
          memoHandler =
            HabitsMemoEffectHandler(
              memosRepository = repository,
              saveDailyHabitMemo = SaveDailyHabitMemoUseCase(repository) { _, _, _ -> null },
              saveHabitsConfigMemo = SaveHabitsConfigMemoUseCase(repository),
            ),
          refreshHandler = HabitsRefreshEffectHandler(onRefresh = onRefresh),
          activityHandler = HabitsActivityEffectHandler(prewarm = prewarm),
        ),
    )
  }
}
