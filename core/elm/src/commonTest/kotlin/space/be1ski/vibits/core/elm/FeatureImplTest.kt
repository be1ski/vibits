package space.be1ski.vibits.core.elm

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import space.be1ski.vibits.core.utils.logging.Log
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class FeatureImplTest {
  private data class State(
    val count: Int = 0,
    val loading: Boolean = false,
  )

  private sealed interface Action {
    data object Increment : Action

    data object Decrement : Action

    data object StartLoading : Action

    data object LoadingComplete : Action

    data class SetCount(
      val value: Int,
    ) : Action
  }

  private sealed interface Effect {
    data object Load : Effect

    data object NoOp : Effect

    data class Save(
      val text: String,
    ) : Effect
  }

  private val testReducer: Reducer<Action, State, Effect, Nothing> =
    reducer { action, state ->
      when (action) {
        Action.Increment -> state { state.copy(count = state.count + 1) }
        Action.Decrement -> state { state.copy(count = state.count - 1) }
        Action.StartLoading -> {
          state { state.copy(loading = true) }
          command(Effect.Load)
        }
        Action.LoadingComplete -> state { state.copy(loading = false) }
        is Action.SetCount -> state { state.copy(count = action.value) }
      }
    }

  private fun createEffectHandler(loadResult: Int = 42): EffectHandler<Effect, Action> =
    { effect ->
      when (effect) {
        Effect.Load -> flowOf(Action.SetCount(loadResult), Action.LoadingComplete)
        Effect.NoOp -> emptyFlow()
        is Effect.Save -> emptyFlow()
      }
    }

  private fun featureWithSave(
    saves: List<Effect.Save> = listOf(Effect.Save("private note")),
    onSave: () -> Flow<Action>,
  ): Feature<Action, State, Effect, Nothing> =
    FeatureImpl(
      name = "counter",
      initialState = State(),
      reducer = testReducer,
      effectHandler = { effect -> if (effect is Effect.Save) onSave() else flowOf(Action.SetCount(42)) },
      initialCommands = saves,
    )

  @Test
  fun `when feature created then initial state is set`() =
    runTest {
      val feature =
        FeatureImpl(
          name = "counter",
          initialState = State(count = 10),
          reducer = testReducer,
          effectHandler = createEffectHandler(),
        )

      assertEquals(State(count = 10), feature.state.value)
    }

  @Test
  fun `when action sent then state is updated`() =
    runTest(UnconfinedTestDispatcher()) {
      val feature =
        FeatureImpl(
          name = "counter",
          initialState = State(),
          reducer = testReducer,
          effectHandler = createEffectHandler(),
        )
      val featureScope = featureTestScope()
      feature.launchIn(featureScope)

      feature.send(Action.Increment)

      assertEquals(1, feature.state.value.count)
      featureScope.cancel()
    }

  @Test
  fun `when multiple actions sent then state reflects all changes`() =
    runTest(UnconfinedTestDispatcher()) {
      val feature =
        FeatureImpl(
          name = "counter",
          initialState = State(),
          reducer = testReducer,
          effectHandler = createEffectHandler(),
        )
      val featureScope = featureTestScope()
      feature.launchIn(featureScope)

      feature.send(Action.Increment)
      feature.send(Action.Increment)
      feature.send(Action.Increment)
      feature.send(Action.Decrement)

      assertEquals(2, feature.state.value.count)
      featureScope.cancel()
    }

  @Test
  fun `when action triggers effect then effect handler processes it`() =
    runTest(UnconfinedTestDispatcher()) {
      val feature =
        FeatureImpl(
          name = "counter",
          initialState = State(),
          reducer = testReducer,
          effectHandler = createEffectHandler(loadResult = 100),
        )
      val featureScope = featureTestScope()
      feature.launchIn(featureScope)

      feature.send(Action.StartLoading)

      assertEquals(100, feature.state.value.count)
      assertEquals(false, feature.state.value.loading)
      featureScope.cancel()
    }

  @Test
  fun `when initial effects provided then they are processed on launch`() =
    runTest(UnconfinedTestDispatcher()) {
      val feature =
        FeatureImpl(
          name = "counter",
          initialState = State(),
          reducer = testReducer,
          effectHandler = createEffectHandler(loadResult = 50),
          initialCommands = listOf(Effect.Load),
        )
      val featureScope = featureTestScope()
      feature.launchIn(featureScope)

      assertEquals(50, feature.state.value.count)
      featureScope.cancel()
    }

  @Test
  fun `when effect handler returns multiple actions then all are processed`() =
    runTest(UnconfinedTestDispatcher()) {
      var actionCount = 0
      val countingReducer: Reducer<Action, State, Effect, Nothing> =
        reducer { action, state ->
          actionCount++
          when (action) {
            Action.Increment -> state { state.copy(count = state.count + 1) }
            Action.StartLoading -> {
              state { state.copy(loading = true) }
              command(Effect.Load)
            }
            else -> {}
          }
        }

      val feature =
        FeatureImpl<Action, State, Effect, Nothing>(
          name = "counter",
          initialState = State(),
          reducer = countingReducer,
          effectHandler = { effect ->
            when (effect) {
              Effect.Load -> flowOf(Action.Increment, Action.Increment, Action.Increment)
              else -> emptyFlow()
            }
          },
        )
      val featureScope = featureTestScope()
      feature.launchIn(featureScope)

      feature.send(Action.StartLoading)

      // 1 StartLoading + 3 Increment = 4 actions
      assertEquals(4, actionCount)
      assertEquals(3, feature.state.value.count)
      featureScope.cancel()
    }

  @Test
  fun `when a command throws during collection then a later command still runs`() =
    runTest {
      val feature = featureWithSave { flow { error("disk I/O error") } }
      feature.launchIn(backgroundScope)
      runCurrent()

      feature.send(Action.StartLoading)
      runCurrent()

      assertEquals(42, feature.state.value.count)
    }

  @Test
  fun `when an effect handler throws before it returns a flow then a later command still runs`() =
    runTest {
      val feature = featureWithSave { error("disk I/O error") }
      feature.launchIn(backgroundScope)
      runCurrent()

      feature.send(Action.StartLoading)
      runCurrent()

      assertEquals(42, feature.state.value.count)
    }

  @Test
  fun `when a command throws after emitting actions then those actions arrive`() =
    runTest {
      val feature =
        featureWithSave {
          flow {
            emit(Action.Increment)
            emit(Action.Increment)
            error("disk I/O error")
          }
        }
      feature.launchIn(backgroundScope)
      runCurrent()

      assertEquals(2, feature.state.value.count)
    }

  @Test
  fun `when a command throws then the log names the feature and the exception without its message`() =
    runTest {
      Log.clear()
      val feature = featureWithSave { flow { error("Value too long: secret-token") } }
      feature.launchIn(backgroundScope)
      runCurrent()

      assertEquals(listOf("counter: a command failed: IllegalStateException"), Log.logs.map { it.message })
    }

  @Test
  fun `when a command times out then it is logged and a later command still runs`() =
    runTest {
      Log.clear()
      val feature = featureWithSave { flow { withTimeout(1.seconds) { awaitCancellation() } } }
      feature.launchIn(backgroundScope)
      advanceTimeBy(1.seconds)
      runCurrent()

      feature.send(Action.StartLoading)
      runCurrent()

      assertEquals(42, feature.state.value.count)
      assertEquals(listOf("counter: a command failed: TimeoutCancellationException"), Log.logs.map { it.message })
    }

  @Test
  fun `when many commands are suspended then a new command still starts`() =
    runTest {
      val feature = featureWithSave(saves = List(100) { Effect.Save("note $it") }) { flow { awaitCancellation() } }
      feature.launchIn(backgroundScope)
      runCurrent()

      feature.send(Action.StartLoading)
      runCurrent()

      assertEquals(42, feature.state.value.count)
    }

  @Test
  fun `when the scope is cancelled then a running command ends`() =
    runTest {
      var running = false
      val feature =
        featureWithSave {
          flow {
            running = true
            try {
              awaitCancellation()
            } finally {
              running = false
            }
          }
        }
      val featureScope = featureTestScope()
      feature.launchIn(featureScope)
      runCurrent()
      assertTrue(running)

      featureScope.cancel()
      runCurrent()

      assertFalse(running)
    }

  @Test
  fun `when a notification is sent to a waiting collector then it arrives once`() =
    runTest {
      val feature = notifyingFeature()
      feature.launchIn(backgroundScope + UnconfinedTestDispatcher(testScheduler))
      val received = mutableListOf<Int>()
      backgroundScope.launch { feature.notifications.collect { received += it } }
      runCurrent()

      feature.send(Action.SetCount(7))
      runCurrent()

      assertEquals(listOf(7), received)
    }

  @Test
  fun `when a collector is cancelled before it handles a notification then the next collector gets it once`() =
    runTest {
      val feature = notifyingFeature()
      feature.launchIn(backgroundScope + UnconfinedTestDispatcher(testScheduler))
      val first = mutableListOf<Int>()
      val second = mutableListOf<Int>()
      val firstCollector = launch { feature.notifications.collect { first += it } }
      runCurrent()

      // The channel gives the notification to the first collector, whose dispatcher has not run it yet.
      feature.send(Action.SetCount(7))
      firstCollector.cancel()
      backgroundScope.launch { feature.notifications.collect { second += it } }
      runCurrent()

      assertEquals(emptyList(), first)
      assertEquals(listOf(7), second)
    }

  private fun notifyingFeature(): Feature<Action, State, Effect, Int> =
    FeatureImpl(
      name = "counter",
      initialState = State(),
      reducer = reducer { action, _ -> if (action is Action.SetCount) notify(action.value) },
      effectHandler = createEffectHandler(),
    )

  @Test
  fun `when the reducer throws then the exception reaches the scope`() =
    runTest {
      val uncaught = mutableListOf<String?>()
      val feature =
        FeatureImpl<Action, State, Effect, Nothing>(
          name = "counter",
          initialState = State(),
          reducer = { _, _ -> error("reducer bug") },
          effectHandler = createEffectHandler(),
        )
      feature.launchIn(featureTestScope() + CoroutineExceptionHandler { _, e -> uncaught += e.message })

      feature.send(Action.Increment)
      runCurrent()

      assertEquals(listOf<String?>("reducer bug"), uncaught)
    }
}
