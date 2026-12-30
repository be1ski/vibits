package space.be1ski.vibits.feature.sync.domain.test

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations

class FakeOfflineFirstMemoOperations : OfflineFirstMemoOperations {
  private val cachedMemos = mutableListOf<Memo>()
  var clearOnlineDataFailure: Throwable? = null
  var hasUnsentChangesResult: Result<Boolean> = Result.success(false)
  var clearOnlineDataCalls: Int = 0
    private set

  override suspend fun createMemoLocally(content: String): Memo =
    Memo(name = "memos/new-${cachedMemos.size}", content = content).also { cachedMemos += it }

  override suspend fun updateMemoLocally(
    memo: Memo,
    content: String,
  ): Memo {
    deleteMemoLocally(memo)
    return Memo(name = memo.name, content = content).also { cachedMemos += it }
  }

  override suspend fun deleteMemoLocally(memo: Memo): String {
    cachedMemos.removeAll { it.name == memo.name }
    return memo.name
  }

  override suspend fun queueMarks(
    date: LocalDate,
    marks: Map<HabitTag, IsSelected>,
    isDeleteConfirmed: Boolean,
  ): List<SaveDailyMemoResult> = emptyList()

  override suspend fun getCachedMemos(): List<Memo> = cachedMemos.toList()

  override suspend fun hasUnsentChanges(): Boolean = hasUnsentChangesResult.getOrThrow()

  override suspend fun clearOnlineData(afterwards: () -> Unit) {
    clearOnlineDataCalls += 1
    clearOnlineDataFailure?.let { throw it }
    cachedMemos.clear()
    afterwards()
  }

  override suspend fun clearOnlineDataIfSent(afterwards: () -> Unit): Boolean {
    if (hasUnsentChanges()) return false
    clearOnlineData(afterwards)
    return true
  }
}
