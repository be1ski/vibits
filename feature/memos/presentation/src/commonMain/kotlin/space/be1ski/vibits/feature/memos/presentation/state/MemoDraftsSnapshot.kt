package space.be1ski.vibits.feature.memos.presentation.state

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.model.isSameUser
import space.be1ski.vibits.feature.auth.domain.model.normalizeBaseUrl
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.time.Instant

private const val TAG = "MemoDrafts"

// Android passes the saved state of the whole app to the system in one call of about 500 KB
private const val MAX_JSON_LENGTH = 100_000

/**
 * @property serverUrl where the edited memos live: the address of their server, or null when they are local
 * @property user whose they are on that server, or null when it is not known
 */
@Serializable
internal data class MemoDraftsSnapshot(
  val serverUrl: String?,
  val user: SavedUser?,
  val newMemoOpen: Boolean,
  val newMemoText: String,
  val openEdit: SavedEdit?,
  val closedEdits: List<SavedEdit>,
)

@Serializable
internal data class SavedUser(
  val name: String,
  val createTime: Instant?,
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

private val noDrafts =
  MemoDraftsSnapshot(
    serverUrl = null,
    user = null,
    newMemoOpen = false,
    newMemoText = "",
    openEdit = null,
    closedEdits = emptyList(),
  )

private val MemosState.serverUrl: String? get() = if (isOfflineMode) null else baseUrl.normalizeBaseUrl()

/** The unsaved texts of [user] as JSON, or null when there are none or they are too long for the saved state. */
fun MemosState.saveDrafts(user: ServerUser?): String? {
  val snapshot =
    MemoDraftsSnapshot(
      serverUrl = serverUrl,
      user = user?.takeUnless { isOfflineMode }?.toSavedUser(),
      newMemoOpen = showCreateDialog,
      newMemoText = createDialogContent,
      openEdit = editDialogMemo?.let { SavedEdit(it.toSavedMemo(), editDialogContent) },
      closedEdits = editDrafts.values.map { SavedEdit(it.memo.toSavedMemo(), it.content) },
    )
  if (snapshot == noDrafts.copy(serverUrl = snapshot.serverUrl, user = snapshot.user)) return null
  val json = Json.encodeToString(snapshot)
  return if (json.length <= MAX_JSON_LENGTH) {
    json
  } else {
    Log.w(TAG, "Drafts are too long to be saved: ${json.length} characters")
    null
  }
}

/**
 * This first state with the drafts of [json], the result of [saveDrafts]; without them when it cannot be read.
 * The edits come back only to the server and the user of their memos: elsewhere another memo can have the same name.
 * A user that is not known on one side counts as the same, because the text would be lost for no reason.
 */
fun MemosState.restoreDrafts(
  json: String,
  user: ServerUser?,
): MemosState =
  try {
    withDrafts(Json.decodeFromString(json), user)
  } catch (e: IllegalArgumentException) {
    // The message of the exception quotes the JSON, and with it the text of the user
    Log.w(TAG, "Saved drafts cannot be read: ${e.logName()}")
    this
  }

private fun MemosState.withDrafts(
  snapshot: MemoDraftsSnapshot,
  user: ServerUser?,
): MemosState {
  val withNewMemo = copy(showCreateDialog = snapshot.newMemoOpen, createDialogContent = snapshot.newMemoText)
  val savedUser = snapshot.user?.toServerUser()
  val isOtherUser = savedUser != null && user != null && !savedUser.isSameUser(user)
  if (snapshot.serverUrl != serverUrl || isOtherUser) return withNewMemo
  val withClosedEdits =
    withNewMemo.copy(editDrafts = snapshot.closedEdits.associate { it.memo.name to EditDraft(it.memo.toMemo(), it.text) })
  return if (snapshot.openEdit == null) {
    withClosedEdits
  } else {
    withClosedEdits.copy(
      showEditDialog = true,
      editDialogMemo = snapshot.openEdit.memo.toMemo(),
      editDialogContent = snapshot.openEdit.text,
    )
  }
}

private fun ServerUser.toSavedUser() = SavedUser(name, createTime)

private fun SavedUser.toServerUser() = ServerUser(name, createTime)

private fun Memo.toSavedMemo() = SavedMemo(name, content, createTime, updateTime)

private fun SavedMemo.toMemo() = Memo(name, content, createTime, updateTime)
