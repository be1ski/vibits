package space.be1ski.vibits.feature.feed.presentation.state

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName

private const val TAG = "FeedDrafts"

// Android passes the saved state of the whole app to the system in one call of about 500 KB
private const val MAX_JSON_LENGTH = 100_000

@Serializable
private data class SavedDrafts(
  val isNewThoughtOpen: Boolean,
  val newThought: String,
  val edits: OwnedEdits?,
)

private val noDrafts = SavedDrafts(isNewThoughtOpen = false, newThought = "", edits = null)

/** The unsaved texts as JSON, or null when there are none or they are too long for the saved state. */
fun FeedState.saveDrafts(): String? {
  val drafts = SavedDrafts(showCreateDialog, createDialogContent, ownedEdits())
  if (drafts == noDrafts) return null
  val json = Json.encodeToString(drafts)
  return if (json.length <= MAX_JSON_LENGTH) {
    json
  } else {
    Log.w(TAG, "Drafts are too long to be saved: ${json.length} characters")
    null
  }
}

/**
 * This first state with the drafts of [json], the result of [saveDrafts]; without them when it cannot be read.
 * The edits wait for a view that names their owner.
 */
internal fun FeedState.restoreDrafts(json: String): FeedState =
  try {
    val drafts = Json.decodeFromString<SavedDrafts>(json)
    copy(showCreateDialog = drafts.isNewThoughtOpen, createDialogContent = drafts.newThought, waitingEdits = drafts.edits)
  } catch (e: IllegalArgumentException) {
    // The message of the exception quotes the JSON, and with it the text of the user
    Log.w(TAG, "Saved drafts cannot be read: ${e.logName()}")
    this
  }
