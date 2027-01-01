package space.be1ski.vibits.feature.feed.presentation.reducer

import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffect
import space.be1ski.vibits.feature.feed.presentation.state.EditDraft
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.state.HeldAnswer
import space.be1ski.vibits.feature.feed.presentation.state.canDiscard
import space.be1ski.vibits.feature.feed.presentation.state.canDiscardAll
import space.be1ski.vibits.feature.feed.presentation.state.heldAnswers
import space.be1ski.vibits.feature.feed.presentation.state.withEditDialog
import space.be1ski.vibits.feature.journal.domain.Unsent

internal val heldReducer: Reducer<FeedAction.Held, FeedState, FeedEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is FeedAction.Held.Open -> {
        state { state.copy(showHeldDialog = state.held.isNotEmpty()) }
      }

      is FeedAction.Held.Close -> {
        state { state.copy(showHeldDialog = false) }
      }

      is FeedAction.Held.KeepMine -> {
        if (state.heldWith(action.id, HeldAnswer.KEEP_MINE) != null) {
          state { state.copy(writeFailure = null) }
          command(FeedEffect.KeepMine(action.id, state.owner))
        }
      }

      is FeedAction.Held.SendAgain -> {
        if (state.heldWith(action.id, HeldAnswer.SEND_AGAIN) != null) {
          command(FeedEffect.SendAgain(action.id))
        }
      }

      is FeedAction.Held.Edit -> {
        val command = state.heldWith(action.id, HeldAnswer.EDIT)?.command
        if (command is PutThought) {
          val mine = Thought(command.thought, command.text, command.writtenAt, hiddenContent = false)
          state { state.withEditDialog(EditDraft(mine, mine.text, heldCommand = command.id)) }
        }
      }

      is FeedAction.Held.Discard -> {
        val entry = state.heldWith(action.id, HeldAnswer.DISCARD)
        if (entry != null && state.canDiscard(entry)) {
          command(FeedEffect.Discard(listOf(action.id)))
        }
      }

      is FeedAction.Held.DiscardAll -> {
        // Once the dialog has closed, what is held was not seen
        if (state.showHeldDialog && state.canDiscardAll()) {
          command(FeedEffect.Discard(state.held.map { it.command.id }))
        }
      }
    }
  }

private fun FeedState.heldWith(
  commandId: String,
  answer: HeldAnswer,
): Unsent? = held.find { it.command.id == commandId && answer in it.heldAnswers() }
