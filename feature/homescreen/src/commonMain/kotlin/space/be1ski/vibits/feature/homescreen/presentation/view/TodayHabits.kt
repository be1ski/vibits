package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitsConfigEntry
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractDailyMemosUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.view.buildHabitDay
import space.be1ski.vibits.feature.memos.domain.model.Memo

internal class TodayHabits(
  val config: List<HabitConfig>,
  val day: ContributionDay?,
)

internal fun buildTodayHabits(
  habitsTimeline: List<HabitsConfigEntry>,
  memos: List<Memo>,
  timeZone: TimeZone,
  date: LocalDate,
): TodayHabits {
  val config = ExtractHabitsConfigUseCase.forDate(habitsTimeline, date)?.habits.orEmpty()
  val dailyMemo = ExtractDailyMemosUseCase.forDate(memos, timeZone, date)
  return TodayHabits(config = config, day = buildHabitDay(date = date, habitsConfig = config, dailyMemo = dailyMemo))
}

internal fun todayEditorAction(
  habitsTimeline: List<HabitsConfigEntry>,
  memos: List<Memo>,
  timeZone: TimeZone,
  date: LocalDate,
): HabitsAction.Editor.OpenEditor? {
  val todayHabits = buildTodayHabits(habitsTimeline, memos, timeZone, date)
  return todayHabits.day?.let { HabitsAction.Editor.OpenEditor(day = it, config = todayHabits.config) }
}

@Composable
internal fun rememberTodayHabits(
  habitsTimeline: List<HabitsConfigEntry>,
  memos: List<Memo>,
  timeZone: TimeZone,
  today: LocalDate,
): TodayHabits = remember(habitsTimeline, memos, timeZone, today) { buildTodayHabits(habitsTimeline, memos, timeZone, today) }
