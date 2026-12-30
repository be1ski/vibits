package space.be1ski.vibits.feature.habits.domain.repository

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult

fun interface DailyMarksQueue {
  /**
   * Queues habit marks of a day for the server, where they are set in the texts the day has there.
   * @return one result for each memo of this device that they change. Null in a mode without a queue: the caller changes the memos.
   * Only [SaveDailyMemoResult.DeleteNotConfirmed], and nothing queued, when a memo would go and the user has not agreed to that
   */
  suspend fun queueMarks(
    date: LocalDate,
    marks: Map<HabitTag, IsSelected>,
    isDeleteConfirmed: Boolean,
  ): List<SaveDailyMemoResult>?
}
