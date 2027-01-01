package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.feature.homescreen.presentation.TodayHabits
import space.be1ski.vibits.feature.homescreen.presentation.buildTodayHabits
import space.be1ski.vibits.feature.memos.presentation.state.MemosState

@Composable
internal fun rememberTodayHabits(
  memosState: MemosState,
  today: LocalDate,
): TodayHabits {
  val timeZone = remember { TimeZoneContext.System.currentTimeZone() }
  return remember(memosState.memos, today, timeZone) { buildTodayHabits(memosState.journal, memosState.memos, today, timeZone) }
}
