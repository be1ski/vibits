package space.be1ski.vibits.feature.memos.domain.repository

import space.be1ski.vibits.feature.memos.domain.model.Memo

/** The last known server list. */
interface MemoCache {
  /**
   * @return null when no list was stored yet, or none since the last [clear]. An empty list is a list, and a database
   * always has one.
   */
  suspend fun readMemos(): List<Memo>?

  suspend fun replaceMemos(memos: List<Memo>)

  /** Does nothing as long as there is no list. */
  suspend fun upsertMemo(memo: Memo)

  /** Does nothing as long as there is no list. */
  suspend fun deleteMemo(name: String)

  suspend fun clear()
}
