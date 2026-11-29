package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.feature.habits.domain.model.HabitsConfigEntry
import space.be1ski.vibits.feature.homescreen.presentation.TodayHabits
import space.be1ski.vibits.feature.homescreen.presentation.buildTodayHabits
import space.be1ski.vibits.feature.memos.domain.model.Memo

@Composable
internal fun rememberTodayHabits(
  habitsTimeline: List<HabitsConfigEntry>,
  memos: List<Memo>,
  timeZone: TimeZone,
  today: LocalDate,
): TodayHabits = remember(habitsTimeline, memos, timeZone, today) { buildTodayHabits(habitsTimeline, memos, timeZone, today) }
