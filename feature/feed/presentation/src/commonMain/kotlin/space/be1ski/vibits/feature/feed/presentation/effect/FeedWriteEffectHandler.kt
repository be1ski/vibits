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
import space.be1ski.vibits.feature.feed.presentation.state.mineOverNow
import space.be1ski.vibits.feature.feed.presentation.state.mineWithText
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.NewId
import space.be1ski.vibits.feature.journal.domain.Unsent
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

  override fun invoke(effect: FeedEffect.Write): Flow<FeedAction> = actions { turn.withLock { write(effect) }?.let { emit(it) } }

  private suspend fun write(effect: FeedEffect.Write): FeedAction? =
    when (effect) {
      is FeedEffect.CreateThought -> {
        val now = Moment(Instant.fromEpochSeconds(clock.now().epochSeconds))
        val command = PutThought(newId(), thought = newId(), text = effect.text, writtenAt = now, base = null)
        saved(send(command, effect.owner), effect.attemptId, effect.owner)
      }
      is FeedEffect.UpdateThought -> {
        val thought = effect.thought
        val command = PutThought(newId(), thought.id, effect.text, thought.writtenAt, base = thought.text)
        saved(send(command, effect.owner), effect.attemptId, effect.owner)
      }
      is FeedEffect.DeleteThought -> {
        val thought = effect.thought
        if (send(DeleteThought(newId(), thought.id, base = thought.text), effect.owner)) {
          FeedAction.Crud.ThoughtDeleted(thought.id, effect.owner)
        } else {
          FeedAction.Crud.OperationFailed(WriteFailure.DELETE, attemptId = null, effect.owner)
        }
      }
      is FeedEffect.KeepMine -> keepMine(effect)
      is FeedEffect.UpdateHeldThought -> saved(updateHeld(effect.commandId, effect.text), effect.attemptId, effect.owner)
      is FeedEffect.SendAgain -> {
        journals.current.value.sendAgain(effect.commandId)
        null
      }
      is FeedEffect.Discard -> {
        val journal = journals.current.value
        effect.commandIds.forEach { journal.discard(it) }
        null
      }
    }

  /** Without an entry there is nothing left to keep: another answer to it came first. */
  private suspend fun keepMine(effect: FeedEffect.KeepMine): FeedAction? {
    val journal = journals.current.value
    val mine = journal.entry(effect.commandId)?.mineOverNow(newId())
    val isKept = mine == null || journal.replace(effect.commandId, mine)
    return if (isKept) null else FeedAction.Crud.OperationFailed(WriteFailure.SAVE, attemptId = null, effect.owner)
  }

  private suspend fun updateHeld(
    commandId: String,
    text: String,
  ): Boolean {
    val journal = journals.current.value
    val mine = journal.entry(commandId)?.mineWithText(newId(), text)
    return mine != null && journal.replace(commandId, mine)
  }

  private fun JournalRepository.entry(commandId: String): Unsent? =
    view.value.unsent
      .find { it.command.id == commandId }

  // A change that comes too late for its mode is refused by the journal of the new one: it has another owner.
  private suspend fun send(
    command: Command,
    owner: String?,
  ): Boolean = journals.current.value.send(command, owner)

  private fun saved(
    isWritten: Boolean,
    attemptId: Int,
    owner: String?,
  ): FeedAction =
    if (isWritten) {
      FeedAction.Crud.ThoughtSaved(attemptId)
    } else {
      FeedAction.Crud.OperationFailed(WriteFailure.SAVE, attemptId, owner)
    }
}
