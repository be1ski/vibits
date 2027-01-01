package space.be1ski.vibits.feature.feed.presentation.state

import kotlinx.serialization.Serializable
import space.be1ski.vibits.contract.Thought

/**
 * An unsaved [text].
 * @property thought what the edit started from, whatever a read has changed since
 * @property heldCommand the id of the held command whose text is edited, null for an edit of a thought in the feed
 */
@Serializable
data class EditDraft(
  val thought: Thought,
  val text: String,
  val heldCommand: String?,
) {
  /** An edit of a held command and one of its thought in the feed are two drafts. */
  val key: String get() = heldCommand ?: thought.id
}

/** The edits of the data of [owner]. [closed] by [EditDraft.key]. */
@Serializable
data class OwnedEdits(
  val owner: String,
  val open: EditDraft?,
  val closed: Map<String, EditDraft>,
)
