package space.be1ski.vibits.feature.memos.domain.repository

import space.be1ski.vibits.feature.memos.domain.model.Memo

interface MemosRepository {
  suspend fun listMemos(): List<Memo>

  suspend fun cachedMemos(): List<Memo>

  /**
   * @param memo The memo the change was made on, as the caller saw it. The sync tells by its text whether the server has changed since
   */
  suspend fun updateMemo(
    memo: Memo,
    content: String,
  ): Memo

  suspend fun createMemo(content: String): Memo

  /**
   * @param memo The memo the user deletes, as the caller saw it
   * @return the name of the deleted memo. A sync can have given it another one than [memo] has
   */
  suspend fun deleteMemo(memo: Memo): String
}
