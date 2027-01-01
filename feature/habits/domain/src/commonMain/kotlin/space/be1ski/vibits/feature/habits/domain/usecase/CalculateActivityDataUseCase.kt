package space.be1ski.vibits.feature.habits.domain.usecase

import dev.zacsweers.metro.Inject
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.feature.habits.domain.dateIn
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.journal.domain.Journal

/**
 * Reads the journal once; the returned function calculates any period from what was read.
 */
@Inject
class CalculateActivityDataUseCase(
  private val buildActivityDataUseCase: BuildActivityDataUseCase,
) {
  operator fun invoke(
    journal: Journal,
    today: LocalDate,
  ): (ActivityRange, ActivityMode) -> CachedActivity {
    val timeZone = TimeZoneContext.System.currentTimeZone()
    val lists = journal.lists
    val firstDay = FirstDayUseCase(journal, timeZone)
    val days = journal.days.filter { firstDay != null && it.date >= firstDay }.associateBy { it.date }
    val counts = CountDailyPostsUseCase(journal, timeZone)
    val firstListDate = lists.firstOrNull()?.since?.dateIn(timeZone)
    return { range, mode ->
      val weekData =
        buildActivityDataUseCase.buildWeekData(
          lists = lists,
          timeZone = timeZone,
          days = days,
          counts = counts,
          range = range,
          mode = mode,
          today = today,
        )
      val successRate =
        if (mode == ActivityMode.HABITS && lists.isNotEmpty()) {
          CalculateSuccessRateUseCase(weekData, range, today, firstListDate)
        } else {
          null
        }
      CachedActivity(weekData = weekData, lists = lists, successRate = successRate)
    }
  }
}
