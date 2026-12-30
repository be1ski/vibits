package space.be1ski.vibits.feature.memos.data.room

import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache

internal class RoomMemoCache(
  private val memoDao: () -> MemoDao,
) : MemoCache {
  override suspend fun readMemos(): List<Memo> = memoDao().loadAll().map(MemoEntityMapper::toDomain)

  override suspend fun replaceMemos(memos: List<Memo>) {
    val dao = memoDao()
    dao.clearAll()
    if (memos.isNotEmpty()) {
      dao.upsertAll(memos.map(MemoEntityMapper::toEntity))
    }
  }

  override suspend fun upsertMemo(memo: Memo) {
    memoDao().upsert(MemoEntityMapper.toEntity(memo))
  }

  override suspend fun deleteMemo(name: String) {
    memoDao().deleteByName(name)
  }

  override suspend fun clear() {
    memoDao().clearAll()
  }
}
