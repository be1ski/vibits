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
import space.be1ski.vibits.feature.habits.domain.repository.DailyMarksQueue
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository

private const val TAG = "SaveDailyHabitMemo"

/**
 * Sets habit marks of a day: queues them for the server, or carries out the changes of [dailyMemoChanges] in a mode without a queue.
 *
 * The mutex makes each read-edit-write atomic, so rapid marks for one date land in one memo.
 */
@Inject
@SingleIn(AppScope::class)
class SaveDailyHabitMemoUseCase(
  private val memosRepository: MemosRepository,
  private val dailyMarksQueue: DailyMarksQueue,
) {
  private val mutex = Mutex()

  /**
   * @param marks Habits to change; all other content of the memos stays
   * @return One result for each memo that changes, none when the day already has these marks. A failed write is the last one.
   * Only [SaveDailyMemoResult.DeleteNotConfirmed], and nothing written or queued, when a delete is needed and not agreed to.
   */
  suspend operator fun invoke(
    date: LocalDate,
    marks: Map<HabitTag, IsSelected>,
    isDeleteConfirmed: Boolean,
  ): List<SaveDailyMemoResult> =
    mutex.withLock {
      val results = mutableListOf<SaveDailyMemoResult>()
      runSuspendCatching {
        val queued = dailyMarksQueue.queueMarks(date, marks, isDeleteConfirmed)
        if (queued != null) results += queued else writeMarks(date, marks, isDeleteConfirmed, results)
      }.onFailure { e ->
        Log.e(TAG, "Failed to save daily memo for $date", e)
        results += SaveDailyMemoResult.Error(e.message ?: "Failed to save memo", e)
      }
      results
    }

  private suspend fun writeMarks(
    date: LocalDate,
    marks: Map<HabitTag, IsSelected>,
    isDeleteConfirmed: Boolean,
    results: MutableList<SaveDailyMemoResult>,
  ) {
    val memos = memosRepository.cachedMemos()
    val changes = dailyMemoChanges(memos, date, marks)
    if (!isDeleteConfirmed && changes.any { it is DailyMemoChange.Delete }) {
      results += SaveDailyMemoResult.DeleteNotConfirmed
      return
    }
    changes.forEach { results += carryOut(it, memos) }
  }

  private suspend fun carryOut(
    change: DailyMemoChange,
    memos: List<Memo>,
  ): SaveDailyMemoResult =
    when (change) {
      is DailyMemoChange.Create -> SaveDailyMemoResult.Created(memosRepository.createMemo(change.content))
      is DailyMemoChange.Update ->
        SaveDailyMemoResult.Updated(memosRepository.updateMemo(memos.first { it.name == change.name }, change.content))
      is DailyMemoChange.Delete -> SaveDailyMemoResult.Deleted(memosRepository.deleteMemo(memos.first { it.name == change.name }))
    }
}
