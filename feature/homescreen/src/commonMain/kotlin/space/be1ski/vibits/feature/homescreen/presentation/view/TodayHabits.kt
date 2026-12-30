package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.HabitsConfigEntry
import space.be1ski.vibits.feature.homescreen.presentation.TodayHabits
import space.be1ski.vibits.feature.homescreen.presentation.buildTodayHabits
import space.be1ski.vibits.feature.memos.domain.model.Memo

@Composable
internal fun rememberTodayHabits(
  habitsTimeline: List<HabitsConfigEntry>,
  memos: List<Memo>,
  today: LocalDate,
): TodayHabits = remember(habitsTimeline, memos, today) { buildTodayHabits(habitsTimeline, memos, today) }
