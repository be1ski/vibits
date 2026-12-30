package space.be1ski.vibits.feature.memos.domain.repository

import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.time.Instant

data class MemosPage(
  val memos: List<Memo>,
  val nextPageToken: String?,
)

interface MemosRemoteSource {
  suspend fun listMemos(
    credentials: Credentials,
    pageSize: Int,
    pageToken: String?,
  ): MemosPage

  /**
   * @param name the final name of the memo, chosen by the app
   * @return the stored memo, or null when the server already has a memo of this name and leaves it as it is
   */
  suspend fun createMemo(
    credentials: Credentials,
    name: String,
    content: String,
    createdAt: Instant,
  ): Memo?

  /** @return the stored memo, or null when the server has no memo of this name */
  suspend fun updateMemo(
    credentials: Credentials,
    name: String,
    content: String,
  ): Memo?

  suspend fun deleteMemo(
    credentials: Credentials,
    name: String,
  )
}
