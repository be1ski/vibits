package space.be1ski.vibits.feature.habits.presentation.action

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.habitsFromMemo
import space.be1ski.vibits.feature.habits.domain.model.DailyMemo
import space.be1ski.vibits.feature.habits.domain.model.HabitsConfigEntry
import space.be1ski.vibits.feature.habits.domain.usecase.BuildHabitDayUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase

/**
 * Opens [date] with the habit set valid on it and the marks of [dailyMemo]. Without a set the tags of the memo are
 * the habits; null when there is no memo either.
 */
fun openDayAction(
  configTimeline: List<HabitsConfigEntry>,
  date: LocalDate,
  dailyMemo: DailyMemo?,
): HabitsAction.Editor.OpenEditor? {
  val habitSet = ExtractHabitsConfigUseCase.forDate(configTimeline, date)?.habits.orEmpty()
  val config = habitSet.ifEmpty { dailyMemo?.let { habitsFromMemo(it.content) }.orEmpty() }
  return BuildHabitDayUseCase(date, config, dailyMemo)?.let { day -> HabitsAction.Editor.OpenEditor(day, config) }
}
