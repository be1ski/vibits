package space.be1ski.vibits.feature.feed.presentation.effect

import space.be1ski.vibits.contract.Thought

sealed interface FeedEffect {
  /** Never ends, whatever journal the app changes to. */
  data object ObserveJournal : FeedEffect

  data object Synchronize : FeedEffect

  data object SynchronizeAfterResume : FeedEffect

  /** Run one after another, in the order they were made. `owner` is that of the view a change was made on. */
  sealed interface Write : FeedEffect

  data class CreateThought(
    val text: String,
    val owner: String?,
    val attemptId: Int,
  ) : Write

  /** [thought] as the editor was opened on it. */
  data class UpdateThought(
    val thought: Thought,
    val text: String,
    val owner: String?,
    val attemptId: Int,
  ) : Write

  data class DeleteThought(
    val thought: Thought,
    val owner: String?,
  ) : Write

  // The answers to a held command name no owner: no other journal has a command with its id

  data class KeepMine(
    val commandId: String,
  ) : Write

  data class UpdateHeldThought(
    val commandId: String,
    val text: String,
    val attemptId: Int,
  ) : Write

  data class SendAgain(
    val commandId: String,
  ) : Write

  data class Discard(
    val commandIds: List<String>,
  ) : Write
}
