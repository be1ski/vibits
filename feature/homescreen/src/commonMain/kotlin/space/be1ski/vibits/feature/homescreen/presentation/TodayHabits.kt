package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.listOn
import space.be1ski.vibits.feature.habits.domain.dateIn
import space.be1ski.vibits.feature.habits.domain.journalId
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.toHabitConfigs
import space.be1ski.vibits.feature.habits.domain.usecase.BuildHabitDayUseCase
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.memos.domain.model.Memo

/** [configMemo] is the memo of the list made on this day, the one that saving the settings changes. */
internal class TodayHabits(
  val config: List<HabitConfig>,
  val configMemo: Memo?,
  val day: ContributionDay?,
)

/** [memos] are those that [journal] was made of. */
internal fun buildTodayHabits(
  journal: Journal,
  memos: List<Memo>,
  date: LocalDate,
  timeZone: TimeZone,
): TodayHabits {
  val list = journal.lists.listOn(date, timeZone)
  val isListOfToday = list?.since?.dateIn(timeZone) == date
  return TodayHabits(
    config = list.toHabitConfigs(),
    configMemo = if (isListOfToday) memos.find { it.journalId == list.id } else null,
    day = BuildHabitDayUseCase(journal, date, timeZone),
  )
}
