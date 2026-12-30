package space.be1ski.vibits.feature.onboarding.domain.usecase

import dev.zacsweers.metro.Inject
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository

@Inject
class CreateFirstCheckInUseCase(
  private val memosRepository: MemosRepository,
  private val saveDailyHabitMemo: SaveDailyHabitMemoUseCase,
) {
  suspend operator fun invoke(date: LocalDate): Result<Unit> =
    runSuspendCatching {
      val memos = memosRepository.cachedMemos()
      val timeZone = TimeZoneContext.System.currentTimeZone()
      val configEntries = ExtractHabitsConfigUseCase(memos, timeZone)
      val latestConfig =
        ExtractHabitsConfigUseCase.forDate(configEntries, date)
          ?: error("No habits config found")

      val firstHabit =
        latestConfig.habits.firstOrNull()
          ?: error("Config has no habits")

      val results = saveDailyHabitMemo(date, mapOf(firstHabit.tag to true), isDeleteConfirmed = false)
      results.filterIsInstance<SaveDailyMemoResult.Error>().forEach { throw it.exception ?: IllegalStateException(it.message) }
    }
}
