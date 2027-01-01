package space.be1ski.vibits.feature.habits.presentation.effect

import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.journal.domain.Journal

sealed interface HabitsEffect {
  /** A change of the journal of [owner]; its answer carries [saveId] back. */
  data class Send(
    val command: Command,
    val owner: String?,
    val saveId: Int,
  ) : HabitsEffect

  sealed interface Refresh : HabitsEffect

  sealed interface Activity : HabitsEffect

  data object RefreshMemos : Refresh

  data class RunPrewarmAllRanges(
    val journal: Journal,
    val inputs: PrewarmInputs,
  ) : Activity
}
