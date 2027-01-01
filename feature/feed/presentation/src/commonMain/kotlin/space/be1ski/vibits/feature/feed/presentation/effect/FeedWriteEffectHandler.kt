package space.be1ski.vibits.feature.feed.presentation.effect

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.state.WriteFailure
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.NewId
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Hands the changes over one after another, in the order they were made: a cancelled dialog does not stop its write, and side by
 * side the one made later could come first into the queue.
 */
internal class FeedWriteEffectHandler(
  private val journals: Journals,
  private val newId: NewId,
  private val clock: Clock,
) : EffectHandler<FeedEffect.Write, FeedAction> {
  private val turn = Mutex()

  override fun invoke(effect: FeedEffect.Write): Flow<FeedAction> = actions { emit(turn.withLock { write(effect) }) }

  private suspend fun write(effect: FeedEffect.Write): FeedAction =
    when (effect) {
      is FeedEffect.CreateThought -> {
        val now = Moment(Instant.fromEpochSeconds(clock.now().epochSeconds))
        val command = PutThought(newId(), thought = newId(), text = effect.text, writtenAt = now, base = null)
        saved(send(command, effect.owner), effect.attemptId)
      }
      is FeedEffect.UpdateThought -> {
        val thought = effect.thought
        val command = PutThought(newId(), thought.id, effect.text, thought.writtenAt, base = thought.text)
        saved(send(command, effect.owner), effect.attemptId)
      }
      is FeedEffect.DeleteThought -> {
        val thought = effect.thought
        if (send(DeleteThought(newId(), thought.id, base = thought.text), effect.owner)) {
          FeedAction.Crud.ThoughtDeleted(thought.id)
        } else {
          FeedAction.Crud.OperationFailed(WriteFailure.DELETE, attemptId = null)
        }
      }
    }

  // A change that comes too late for its mode is refused by the journal of the new one: it has another owner.
  private suspend fun send(
    command: Command,
    owner: String?,
  ): Boolean = journals.current.value.send(command, owner)

  private fun saved(
    isWritten: Boolean,
    attemptId: Int,
  ): FeedAction = if (isWritten) FeedAction.Crud.ThoughtSaved(attemptId) else FeedAction.Crud.OperationFailed(WriteFailure.SAVE, attemptId)
}
