package space.be1ski.vibits.feature.habits.presentation.action

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.listOn
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.toHabitConfigs
import space.be1ski.vibits.feature.habits.domain.usecase.BuildHabitDayUseCase
import space.be1ski.vibits.feature.journal.domain.Journal

/**
 * Opens [date] with the habits of its list, done or not. Without a list the marks of the day are the habits; null when it has
 * no mark either.
 */
fun openDayAction(
  journal: Journal,
  owner: String?,
  date: LocalDate,
  timeZone: TimeZone,
): HabitsAction.Editor.OpenEditor? =
  BuildHabitDayUseCase(journal, date, timeZone)?.let { day ->
    val listed = journal.lists.listOn(date, timeZone).toHabitConfigs()
    HabitsAction.Editor.OpenEditor(day, config = listed.ifEmpty { day.habitStatuses.map { HabitConfig(it.tag, it.label) } }, owner)
  }
