package space.be1ski.vibits.feature.memos.presentation.state

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.time.Instant

private const val TAG = "MemoDrafts"

// Android passes the saved state of the whole app to the system in one call of about 500 KB
private const val MAX_JSON_LENGTH = 100_000

@Serializable
internal data class MemoDraftsSnapshot(
  val newMemoOpen: Boolean,
  val newMemoText: String,
  val openEdit: SavedEdit?,
  val closedEdits: List<SavedEdit>,
)

@Serializable
internal data class SavedEdit(
  val memo: SavedMemo,
  val text: String,
)

@Serializable
internal data class SavedMemo(
  val name: String,
  val content: String,
  val createTime: Instant?,
  val updateTime: Instant?,
)

private val noDrafts = MemoDraftsSnapshot(newMemoOpen = false, newMemoText = "", openEdit = null, closedEdits = emptyList())

/** The unsaved texts as JSON, or null when there are none or they are too long for the saved state. */
fun MemosState.saveDrafts(): String? {
  val snapshot =
    MemoDraftsSnapshot(
      newMemoOpen = showCreateDialog,
      newMemoText = createDialogContent,
      openEdit = editDialogMemo?.let { SavedEdit(it.toSavedMemo(), editDialogContent) },
      closedEdits = editDrafts.values.map { SavedEdit(it.memo.toSavedMemo(), it.content) },
    )
  if (snapshot == noDrafts) return null
  val json = Json.encodeToString(snapshot)
  return if (json.length <= MAX_JSON_LENGTH) {
    json
  } else {
    Log.w(TAG, "Drafts are too long to be saved: ${json.length} characters")
    null
  }
}

/** A first state that holds only the drafts of [json], the result of [saveDrafts]; without them when it cannot be read. */
fun restoreDrafts(json: String): MemosState =
  try {
    Json.decodeFromString<MemoDraftsSnapshot>(json).toMemosState()
  } catch (e: IllegalArgumentException) {
    // The message of the exception quotes the JSON, and with it the text of the user
    Log.w(TAG, "Saved drafts cannot be read: ${e.logName()}")
    MemosState()
  }

private fun MemoDraftsSnapshot.toMemosState(): MemosState =
  MemosState(
    showCreateDialog = newMemoOpen,
    createDialogContent = newMemoText,
    showEditDialog = openEdit != null,
    editDialogMemo = openEdit?.memo?.toMemo(),
    editDialogContent = openEdit?.text.orEmpty(),
    editDrafts = closedEdits.associate { it.memo.name to EditDraft(it.memo.toMemo(), it.text) },
  )

private fun Memo.toSavedMemo() = SavedMemo(name, content, createTime, updateTime)

private fun SavedMemo.toMemo() = Memo(name, content, createTime, updateTime)
