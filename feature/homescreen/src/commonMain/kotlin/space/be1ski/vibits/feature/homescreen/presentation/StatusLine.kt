package space.be1ski.vibits.feature.homescreen.presentation

import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PeriodContent
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.habits.presentation.state.prewarmFailedFor
import space.be1ski.vibits.feature.habits.presentation.state.prewarmSucceededFor
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.memos.presentation.state.MemosState

data class StatusLine(
  val refreshing: Boolean,
  val calcFailed: Boolean,
)

fun resolvePeriodContent(
  key: ActivityCacheKey,
  memosState: MemosState,
  habitsState: HabitsState,
  inputs: PrewarmInputs,
): PeriodContent =
  when {
    memosState.journal == emptyJournal -> if (memosState.initialDataLoaded) PeriodContent.EMPTY else PeriodContent.LOADING
    key in habitsState.activityDataCache -> PeriodContent.DATA
    habitsState.prewarmSucceededFor(inputs) -> PeriodContent.EMPTY
    habitsState.prewarmFailedFor(inputs) -> PeriodContent.CALC_ERROR
    else -> PeriodContent.LOADING
  }

fun resolveStatusLine(
  memosState: MemosState,
  habitsState: HabitsState,
  inputs: PrewarmInputs,
): StatusLine {
  val calcFailed = habitsState.prewarmFailedFor(inputs)
  val awaitingPrewarm =
    memosState.journal != emptyJournal && habitsState.lastSucceededPrewarmRevision < memosState.lastRemoteRevision && !calcFailed
  val refreshing = inputs.appMode == AppMode.ONLINE && (memosState.remoteLoadsInFlight > 0 || awaitingPrewarm)
  return StatusLine(refreshing = refreshing, calcFailed = calcFailed)
}
