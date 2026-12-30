package space.be1ski.vibits.feature.habits.domain.usecase

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.PrewarmResult
import space.be1ski.vibits.feature.memos.domain.model.Memo

@Inject
class PrewarmActivityDataUseCase(
  private val calculateActivityDataUseCase: CalculateActivityDataUseCase,
) {
  suspend operator fun invoke(
    memos: List<Memo>,
    appMode: AppMode,
    today: LocalDate,
  ): List<PrewarmResult> =
    withContext(Dispatchers.Default) {
      val timeZone = TimeZoneContext.System.currentTimeZone()
      val earliestDate = EarliestMemoDateUseCase(memos, timeZone) ?: return@withContext emptyList()
      val calculatePeriod = calculateActivityDataUseCase(memos, today)

      GenerateActivityRangesUseCase(earliestDate, today).flatMap { range ->
        ActivityMode.entries.map { mode ->
          val data = calculatePeriod(range, mode)
          PrewarmResult(range, mode, appMode, data.weekData, data.configTimeline, data.successRate)
        }
      }
    }
}
