package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.datetime.LocalDate

internal fun shouldTriggerCelebration(
  previous: CelebrationBaseline?,
  today: LocalDate,
  allDone: Boolean,
): Boolean = previous != null && previous.date == today && !previous.allDone && allDone

@Composable
internal fun rememberAllHabitsJustCompleted(
  todayHabits: TodayHabits,
  today: LocalDate,
  celebrateImmediately: Boolean,
): Boolean {
  val allDone = todayHabits.day?.let { it.totalHabits > 0 && it.count == it.totalHabits } ?: false

  val initialValue = if (celebrateImmediately) CelebrationBaseline(today, allDone = false) else null
  var baseline by remember { mutableStateOf(initialValue) }
  val justCompleted = shouldTriggerCelebration(baseline, today, allDone)
  baseline = CelebrationBaseline(today, allDone)

  return justCompleted
}

internal data class CelebrationBaseline(
  val date: LocalDate,
  val allDone: Boolean,
)
