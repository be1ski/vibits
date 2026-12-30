package space.be1ski.vibits.feature.sync.domain.model

import space.be1ski.vibits.feature.habits.domain.model.DailyMemoChange

/**
 * What becomes of an unsent operation when its turn comes.
 */
sealed interface Judgement {
  /** The server has what the operation asks for, or nobody asks for it any more. */
  data object Done : Judgement

  /** A DELETE that the user has taken back by a later edit: the memo stays. */
  data object Withdrawn : Judgement

  /** One request. Marks can need several, so they are judged again after each. */
  data class Send(
    val change: DailyMemoChange,
  ) : Judgement

  /** The server has another text than the one the change was made on, or lacks the memo. */
  data object Conflict : Judgement
}
