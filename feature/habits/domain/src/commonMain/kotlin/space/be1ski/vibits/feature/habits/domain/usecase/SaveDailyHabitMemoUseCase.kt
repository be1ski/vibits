package space.be1ski.vibits.feature.habits.domain.usecase

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.habits.domain.dailyMemoChanges
import space.be1ski.vibits.feature.habits.domain.model.DailyMemoChange
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository

private const val TAG = "SaveDailyHabitMemo"

/**
 * Sets habit marks of a day in its daily memos: carries out the changes of [dailyMemoChanges].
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
   * @param marks Habits to change; all other content of the memos stays
   * @return One result for each write, none when the day already has these marks. A failed write is the last one.
   * Only [SaveDailyMemoResult.DeleteNotConfirmed], and nothing written, when a delete is needed and not agreed to.
   */
  suspend operator fun invoke(
    date: LocalDate,
    marks: Map<HabitTag, IsSelected>,
    isDeleteConfirmed: Boolean,
  ): List<SaveDailyMemoResult> =
    mutex.withLock {
      val results = mutableListOf<SaveDailyMemoResult>()
      runSuspendCatching {
        val changes = dailyMemoChanges(memosRepository.cachedMemos(), date, marks)
        if (!isDeleteConfirmed && changes.any { it is DailyMemoChange.Delete }) {
          results += SaveDailyMemoResult.DeleteNotConfirmed
        } else {
          changes.forEach { results += carryOut(it) }
        }
      }.onFailure { e ->
        Log.e(TAG, "Failed to save daily memo for $date", e)
        results += SaveDailyMemoResult.Error(e.message ?: "Failed to save memo", e)
      }
      results
    }

  private suspend fun carryOut(change: DailyMemoChange): SaveDailyMemoResult =
    when (change) {
      is DailyMemoChange.Create -> SaveDailyMemoResult.Created(memosRepository.createMemo(change.content))
      is DailyMemoChange.Update -> SaveDailyMemoResult.Updated(memosRepository.updateMemo(change.name, change.content))
      is DailyMemoChange.Delete -> {
        memosRepository.deleteMemo(change.name)
        SaveDailyMemoResult.Deleted(change.name)
      }
    }
}
