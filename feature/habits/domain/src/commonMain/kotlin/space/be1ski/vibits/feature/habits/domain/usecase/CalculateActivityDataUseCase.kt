package space.be1ski.vibits.feature.habits.domain.usecase

import dev.zacsweers.metro.Inject
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.memos.domain.model.Memo

/**
 * Reads the memos once; the returned function calculates any period from what was read.
 */
@Inject
class CalculateActivityDataUseCase(
  private val buildActivityDataUseCase: BuildActivityDataUseCase,
) {
  operator fun invoke(
    memos: List<Memo>,
    today: LocalDate,
  ): (ActivityRange, ActivityMode) -> CachedActivity {
    val timeZone = TimeZoneContext.System.currentTimeZone()
    val configTimeline = ExtractHabitsConfigUseCase(memos, timeZone)
    val dailyMemos = ExtractDailyMemosUseCase(memos)
    val counts = CountDailyPostsUseCase(memos, timeZone)
    val configStartDate = configTimeline.firstOrNull()?.date

    return { range, mode ->
      val weekData =
        buildActivityDataUseCase.buildWeekData(
          configTimeline = configTimeline,
          dailyMemos = dailyMemos,
          counts = counts,
          range = range,
          mode = mode,
          today = today,
        )
      val successRate =
        if (mode == ActivityMode.HABITS && configTimeline.isNotEmpty()) {
          CalculateSuccessRateUseCase(weekData, range, today, configStartDate)
        } else {
          null
        }
      CachedActivity(weekData = weekData, configTimeline = configTimeline, successRate = successRate)
    }
  }
}
