package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.feature.homescreen.presentation.TodayHabits
import space.be1ski.vibits.feature.homescreen.presentation.buildTodayHabits
import space.be1ski.vibits.feature.journal.domain.Journal

@Composable
internal fun rememberTodayHabits(
  journal: Journal,
  today: LocalDate,
): TodayHabits {
  val timeZone = remember { TimeZoneContext.System.currentTimeZone() }
  return remember(journal, today, timeZone) { buildTodayHabits(journal, today, timeZone) }
}
