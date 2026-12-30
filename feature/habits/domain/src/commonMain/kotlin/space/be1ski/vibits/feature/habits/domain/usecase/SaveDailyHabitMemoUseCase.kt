package space.be1ski.vibits.feature.habits.domain.usecase

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.habits.domain.emptyDailyContent
import space.be1ski.vibits.feature.habits.domain.hasOnlyDailyHeader
import space.be1ski.vibits.feature.habits.domain.model.DailyMemo
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.habits.domain.setHabitMarks
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository

private const val TAG = "SaveDailyHabitMemo"

/**
 * Sets habit marks of a day in its daily memo: creates, updates or deletes the memo.
 *
 * The mutex makes each read-edit-write atomic, so rapid marks for one date land in one memo.
 */
@Inject
@SingleIn(AppScope::class)
class SaveDailyHabitMemoUseCase(
  private val memosRepository: MemosRepository,
) {
  private val mutex = Mutex()

  /**
   * @param marks Habits to change; all other content of the memo stays
   * @param memoName Memo the user opened, null when the day had none
   */
  suspend operator fun invoke(
    date: LocalDate,
    marks: Map<HabitTag, IsSelected>,
    memoName: String?,
  ): SaveDailyMemoResult =
    mutex.withLock {
      runSuspendCatching { save(date, marks, memoName) }
        .getOrElse { e ->
          Log.e(TAG, "Failed to save daily memo for $date", e)
          SaveDailyMemoResult.Error(e.message ?: "Failed to save memo", e)
        }
    }

  private suspend fun save(
    date: LocalDate,
    marks: Map<HabitTag, IsSelected>,
    memoName: String?,
  ): SaveDailyMemoResult {
    val memo = findMemo(memosRepository.cachedMemos(), date, memoName)
    val oldContent = memo?.content ?: emptyDailyContent(date)
    val newContent = setHabitMarks(oldContent, marks)
    return when {
      newContent == oldContent -> SaveDailyMemoResult.Unchanged
      memo == null -> SaveDailyMemoResult.Created(memosRepository.createMemo(newContent))
      hasOnlyDailyHeader(newContent) -> {
        memosRepository.deleteMemo(memo.name)
        SaveDailyMemoResult.Deleted(memo.name)
      }
      else -> SaveDailyMemoResult.Updated(memosRepository.updateMemo(memo.name, newContent))
    }
  }

  /** Two memos can share a date, so the opened one goes first; a sync may have renamed it since. */
  private fun findMemo(
    memos: List<Memo>,
    date: LocalDate,
    memoName: String?,
  ): DailyMemo? =
    ExtractDailyMemosUseCase.forDate(memos.filter { it.name == memoName }, date)
      ?: ExtractDailyMemosUseCase.forDate(memos, date)
}
