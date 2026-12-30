package space.be1ski.vibits.feature.sync.domain.model

import space.be1ski.vibits.feature.memos.domain.model.Memo

/**
 * A memo that has another text on the server than the one it was changed from here.
 * @property operation the first change of the memo that does not fit
 * @property operationIds all its unsent text changes, [operation] included; marks of its day are not part of the question
 * @property localMemo the memo as [operation] leaves it here, null for a DELETE
 * @property serverMemo null when the server lacks the memo
 */
data class SyncConflict(
  val operation: SyncOperation,
  val operationIds: Set<String>,
  val localMemo: Memo?,
  val serverMemo: Memo?,
)

enum class ConflictChoice {
  /** The changes made here are sent over the version of the server. */
  KEEP_LOCAL,

  /** The changes made here are dropped. */
  KEEP_SERVER,
}
