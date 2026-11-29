package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.datetime.LocalDate

internal fun shouldTriggerCelebration(
  previous: CelebrationBaseline?,
  today: LocalDate,
  allDone: Boolean,
): Boolean = previous != null && previous.date == today && !previous.allDone && allDone

internal data class CelebrationBaseline(
  val date: LocalDate,
  val allDone: Boolean,
)
