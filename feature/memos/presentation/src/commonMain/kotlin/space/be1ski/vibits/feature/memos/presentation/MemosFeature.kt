package space.be1ski.vibits.feature.memos.presentation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.elm.FeatureImpl
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.reducer.memosReducer
import space.be1ski.vibits.feature.memos.presentation.state.MemosState

/**
 * A command with the generation of the state that sent it, or an action such a command emitted.
 * @property generation null for what is valid in every mode and account
 */
private data class Bound<T>(
  val value: T,
  val generation: Int?,
) {
  fun isOutdatedIn(state: MemosState): Boolean = generation != null && generation != state.loadGeneration
}

/**
 * Drops what a load, a write or a sync of an earlier [MemosState.loadGeneration] reports: it belongs to another mode
 * or account.
 */
internal class MemosFeature(
  initialState: MemosState,
  private val effectHandler: EffectHandler<MemosEffect, MemosAction>,
  initialCommands: List<MemosEffect>,
) : Feature<MemosAction, MemosState, MemosEffect, Nothing> {
  private val feature =
    FeatureImpl<Bound<MemosAction>, MemosState, Bound<MemosEffect>, Nothing>(
      name = "memos",
      initialState = initialState,
      reducer =
        reducer { action, state ->
          // The mode can still change while an action waits here.
          if (action.isOutdatedIn(state)) return@reducer
          val result = memosReducer(action.value, state)
          state { result.state }
          commands(result.commands.map { it.boundTo(result.state) })
        },
      effectHandler = ::run,
      initialCommands = initialCommands.map { it.boundTo(initialState) },
    )

  override val state: StateFlow<MemosState> get() = feature.state
  override val notifications: Flow<Nothing> get() = feature.notifications

  override fun send(action: MemosAction) = feature.send(Bound(action, generation = null))

  override fun launchIn(scope: CoroutineScope) = feature.launchIn(scope)

  private fun run(command: Bound<MemosEffect>): Flow<Bound<MemosAction>> {
    // The mode can change while the command waits for its start: a note of Offline would be written into the online queue.
    if (command.isOutdatedIn(state.value)) return emptyFlow()
    // takeWhile ends the command itself, not only its reports.
    return effectHandler(command.value)
      .map { Bound(it, command.generation) }
      .takeWhile { !it.isOutdatedIn(state.value) }
  }
}

private fun MemosEffect.boundTo(state: MemosState): Bound<MemosEffect> =
  when (this) {
    is MemosEffect.Credentials, MemosEffect.LoadSyncStatus, MemosEffect.ObserveSyncStatus -> Bound(this, generation = null)
    is MemosEffect.Load, is MemosEffect.Write, is MemosEffect.Sync -> Bound(this, state.loadGeneration)
  }
