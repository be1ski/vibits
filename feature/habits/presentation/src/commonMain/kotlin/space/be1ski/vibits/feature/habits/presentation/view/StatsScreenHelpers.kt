package space.be1ski.vibits.feature.habits.presentation.view

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.usecase.BuildHabitDayUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo

fun buildHabitDay(
  date: LocalDate,
  habitsConfig: List<HabitConfig>,
  dailyMemos: List<Memo>,
): ContributionDay? = BuildHabitDayUseCase(date, habitsConfig, dailyMemos)
