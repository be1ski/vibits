@file:Suppress("RedundantVisibilityModifier")

package space.be1ski.vibits.core.elm

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapMerge
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName

private const val TAG = "FeatureImpl"

/**
 * Default implementation of [Feature] that processes actions, commands, and notifications using channels and flows.
 *
 * This implementation uses unbounded channels for actions, commands, and notifications, ensuring that no events
 * are lost even under high load. Actions are processed sequentially. Every command starts at once and runs
 * concurrently with the others, however many are still running.
 *
 * A command that throws is logged and ends alone: the actions it emitted before are kept, no action reports the
 * failure, and other commands go on. An effect handler that needs the reducer to know must catch and emit an action.
 * An exception from the reducer is not caught and reaches the scope passed to [launchIn].
 *
 * Commands are processed internally by the EffectHandler. Notifications are exposed to external
 * observers (coordinators, UI) and never reach the EffectHandler.
 *
 * Example usage:
 * ```
 * val feature = FeatureImpl(
 *   name = "my feature",
 *   initialState = MyState(),
 *   reducer = myReducer,
 *   effectHandler = myEffectHandler,
 *   initialCommands = listOf(MyCommand.LoadInitialData),
 * )
 *
 * feature.launchIn(viewModelScope)
 * feature.send(MyAction.ButtonClicked)
 * feature.notifications.collect { notification -> handleNotification(notification) }
 * ```
 *
 * @param name Names the feature in the log
 * @param initialState The initial state of the feature
 * @param reducer The reducer that processes actions and produces state changes, commands, and notifications
 * @param effectHandler The handler that processes commands and produces actions
 * @param initialCommands Commands to process immediately when [launchIn] is called
 */
public open class FeatureImpl<Action, State, Command, Notification>(
  private val name: String,
  initialState: State,
  private val reducer: Reducer<Action, State, Command, Notification>,
  private val effectHandler: EffectHandler<Command, Action>,
  private val initialCommands: List<Command> = emptyList(),
) : Feature<Action, State, Command, Notification> {
  private val _state: MutableStateFlow<State> = MutableStateFlow(initialState)
  override val state: StateFlow<State> = _state.asStateFlow()

  private val actionChannel: Channel<Action> = Channel(Channel.UNLIMITED)
  private val commandQueue: Channel<Command> = Channel(Channel.UNLIMITED)

  // A collector cancelled between getting a notification and running loses it, so the next collector gets it instead
  private val notificationBroadcast: Channel<Notification> =
    Channel(Channel.UNLIMITED, onUndeliveredElement = ::emitNotification)
  override val notifications: Flow<Notification> = notificationBroadcast.receiveAsFlow()

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun launchIn(scope: CoroutineScope) {
    actionChannel
      .receiveAsFlow()
      .onEach(::dispatch)
      .launchIn(scope)

    commandQueue
      .receiveAsFlow()
      .flatMapMerge(concurrency = Int.MAX_VALUE, transform = ::runCommand)
      .onEach(::send)
      .launchIn(scope)

    initialCommands.forEach(::enqueueCommand)
  }

  override fun send(action: Action) {
    actionChannel.trySend(action)
  }

  private fun dispatch(action: Action) {
    val (newState, effects) = reducer(action, state.value)
    _state.value = newState
    effects.commands.forEach(::enqueueCommand)
    effects.notifications.forEach(::emitNotification)
  }

  private fun runCommand(command: Command): Flow<Action> =
    flow { emitAll(effectHandler(command)) }
      .catch { e ->
        // The exception message is left out: it can quote a token or a memo.
        Log.e(TAG, "$name: a command failed: ${e.logName()}")
        if (e is CancellationException) throw e
      }

  private fun enqueueCommand(command: Command) {
    commandQueue.trySend(command)
  }

  private fun emitNotification(notification: Notification) {
    notificationBroadcast.trySend(notification)
  }
}
