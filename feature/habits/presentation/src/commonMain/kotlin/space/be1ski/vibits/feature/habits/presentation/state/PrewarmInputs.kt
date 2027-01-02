package space.be1ski.vibits.feature.habits.presentation.state

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.mode.AppMode

data class PrewarmInputs(
  val journalRevision: Int,
  val appMode: AppMode,
  val today: LocalDate,
)

data class PrewarmOutcome(
  val inputs: PrewarmInputs,
  val failed: Boolean,
)
