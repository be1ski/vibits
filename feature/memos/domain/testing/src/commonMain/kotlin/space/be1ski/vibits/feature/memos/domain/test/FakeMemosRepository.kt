package space.be1ski.vibits.feature.memos.domain.test

import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository

class FakeMemosRepository : MemosRepository {
  var cachedMemosResult: List<Memo> = emptyList()
  var cachedMemosError: Throwable? = null
  var listMemosResult: Result<List<Memo>> = Result.success(emptyList())
  var updateMemoResult: Result<Memo> = Result.success(Memo())
  var createMemoResult: Result<Memo> = Result.success(Memo())

  /** Null: the name of the memo as the caller saw it. */
  var deleteMemoResult: Result<String>? = null
  var lastCreatedContent: String = ""
    private set

  /** The memo as the caller saw it and its new text. */
  var lastUpdate: Pair<Memo, String>? = null
    private set

  var lastDelete: Memo? = null
    private set
  var listMemosCalls: Int = 0
    private set
  var cachedMemosCalls: Int = 0
    private set
  var updateMemoCalls: Int = 0
    private set
  var createMemoCalls: Int = 0
    private set
  var deleteMemoCalls: Int = 0
    private set

  override suspend fun listMemos(): List<Memo> {
    listMemosCalls += 1
    return listMemosResult.getOrThrow()
  }

  override suspend fun cachedMemos(): List<Memo> {
    cachedMemosCalls += 1
    cachedMemosError?.let { throw it }
    return cachedMemosResult
  }

  override suspend fun updateMemo(
    memo: Memo,
    content: String,
  ): Memo {
    updateMemoCalls += 1
    lastUpdate = memo to content
    return updateMemoResult.getOrThrow()
  }

  override suspend fun createMemo(content: String): Memo {
    createMemoCalls += 1
    lastCreatedContent = content
    return createMemoResult.getOrThrow()
  }

  override suspend fun deleteMemo(memo: Memo): String {
    deleteMemoCalls += 1
    lastDelete = memo
    return deleteMemoResult?.getOrThrow() ?: memo.name
  }
}
