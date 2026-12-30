package space.be1ski.vibits.feature.memos.data.internal

import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache

/**
 * For the browser: the list lives as long as the page. One row per name and in the order in which Room reads them, so that
 * nothing that depends on the order differs there.
 */
class InMemoryMemoCache : MemoCache {
  private var memosByName: LinkedHashMap<String, Memo>? = null

  override suspend fun readMemos(): List<Memo>? = memosByName?.values?.sortedByDescending { it.updateTime }

  override suspend fun replaceMemos(memos: List<Memo>) {
    memosByName = LinkedHashMap()
    memos.forEach { upsertMemo(it) }
  }

  override suspend fun upsertMemo(memo: Memo) {
    deleteMemo(memo.name)
    memosByName?.put(memo.name, memo)
  }

  override suspend fun deleteMemo(name: String) {
    memosByName?.remove(name)
  }

  override suspend fun clear() {
    memosByName = null
  }
}
