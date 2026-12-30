package space.be1ski.vibits.feature.habits.presentation.action

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.habitsFromMemo
import space.be1ski.vibits.feature.habits.domain.model.HabitsConfigEntry
import space.be1ski.vibits.feature.habits.domain.usecase.BuildHabitDayUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractDailyMemosUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo

/**
 * Opens [date] with the habit set valid on it and the marks of all its daily memos in [memos]. Without a set the tags
 * of these memos are the habits; null when there is no daily memo either.
 *
 * @param clickedMemo Daily memo the user opened the day from, null when it was opened by its date
 */
fun openDayAction(
  configTimeline: List<HabitsConfigEntry>,
  date: LocalDate,
  memos: List<Memo>,
  clickedMemo: Memo?,
): HabitsAction.Editor.OpenEditor? {
  val dailyMemos = ExtractDailyMemosUseCase.forDate(memos, date)
  val habitSet = ExtractHabitsConfigUseCase.forDate(configTimeline, date)?.habits.orEmpty()
  val config = habitSet.ifEmpty { dailyMemos.flatMap { habitsFromMemo(it.content) }.distinct() }
  return BuildHabitDayUseCase(date, config, dailyMemos)?.let { day ->
    HabitsAction.Editor.OpenEditor(day, config, memoToDelete = clickedMemo ?: dailyMemos.firstOrNull())
  }
}
