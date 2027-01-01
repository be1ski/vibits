package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.listOn
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.toHabitConfigs
import space.be1ski.vibits.feature.habits.domain.usecase.BuildHabitDayUseCase
import space.be1ski.vibits.feature.journal.domain.Journal

internal class TodayHabits(
  val config: List<HabitConfig>,
  val day: ContributionDay?,
)

internal fun buildTodayHabits(
  journal: Journal,
  date: LocalDate,
  timeZone: TimeZone,
): TodayHabits =
  TodayHabits(
    config = journal.lists.listOn(date, timeZone).toHabitConfigs(),
    day = BuildHabitDayUseCase(journal, date, timeZone),
  )
