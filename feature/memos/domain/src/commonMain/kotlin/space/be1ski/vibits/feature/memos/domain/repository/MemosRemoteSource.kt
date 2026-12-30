package space.be1ski.vibits.feature.memos.domain.repository

import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.memos.domain.model.Memo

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

  suspend fun createMemo(
    credentials: Credentials,
    content: String,
  ): Memo

  suspend fun updateMemo(
    credentials: Credentials,
    name: String,
    content: String,
  ): Memo

  suspend fun deleteMemo(
    credentials: Credentials,
    name: String,
  )
}
