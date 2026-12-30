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
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@OptIn(ExperimentalCoroutinesApi::class)
class HabitsPrewarmFeatureTest {
  private val inputs = PrewarmInputs(memosRevision = 5, appMode = AppMode.ONLINE, today = LocalDate(2026, 11, 30))
  private val memo = Memo(name = "memos/1", content = "test")

  @Test
  fun `when the prewarm fails then the feature keeps handling effects`() =
    runTest {
      var refreshes = 0
      val feature = habitsFeature(prewarm = { _, _, _ -> throw IllegalStateException("boom") }, onRefresh = { refreshes++ })
      feature.launchIn(backgroundScope)

      feature.send(HabitsAction.Cache.RequestPrewarmAllRanges(listOf(memo), inputs))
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
      val received = mutableListOf<List<Memo>>()
      val pending = mutableListOf<CompletableDeferred<List<PrewarmResult>>>()
      val feature =
        habitsFeature(
          prewarm = { memos, _, _ ->
            received += memos
            CompletableDeferred<List<PrewarmResult>>().also { pending += it }.await()
          },
        )
      feature.launchIn(backgroundScope)
      val memosRev4 = listOf(Memo(name = "memos/4", content = "revision 4"))
      val memosRev5 = listOf(Memo(name = "memos/5", content = "revision 5"))

      feature.send(HabitsAction.Cache.RequestPrewarmAllRanges(memosRev4, inputs.copy(memosRevision = 4)))
      runCurrent()
      feature.send(HabitsAction.Cache.RequestPrewarmAllRanges(memosRev5, inputs.copy(memosRevision = 5)))
      runCurrent()

      assertEquals(listOf(memosRev4), received)

      pending.single().complete(emptyList())
      runCurrent()

      assertEquals(listOf(memosRev4), received)
      assertFalse(feature.state.value.isInitialLoading)
      assertEquals(4, feature.state.value.lastSucceededPrewarmRevision)

      feature.send(HabitsAction.Cache.RequestPrewarmAllRanges(memosRev5, inputs.copy(memosRevision = 5)))
      runCurrent()

      assertEquals(listOf(memosRev4, memosRev5), received)
    }

  private fun habitsFeature(
    prewarm: suspend (List<Memo>, AppMode, LocalDate) -> List<PrewarmResult>,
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
