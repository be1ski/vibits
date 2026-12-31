package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitsConfigEntry
import space.be1ski.vibits.feature.habits.domain.usecase.BuildHabitDayUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractDailyMemosUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo

internal class TodayHabits(
  val config: List<HabitConfig>,
  val configMemo: Memo?,
  val day: ContributionDay?,
)

internal fun buildTodayHabits(
  habitsTimeline: List<HabitsConfigEntry>,
  memos: List<Memo>,
  date: LocalDate,
): TodayHabits {
  val config = ExtractHabitsConfigUseCase.forDate(habitsTimeline, date)?.habits.orEmpty()
  val dailyMemos = ExtractDailyMemosUseCase.forDate(memos, date)
  return TodayHabits(
    config = config,
    configMemo = ExtractHabitsConfigUseCase.memoOf(habitsTimeline, date),
    day = BuildHabitDayUseCase(date = date, habitsConfig = config, dailyMemos = dailyMemos),
  )
}
