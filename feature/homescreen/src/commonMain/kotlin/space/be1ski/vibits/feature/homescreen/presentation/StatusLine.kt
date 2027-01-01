package space.be1ski.vibits.feature.homescreen.presentation

import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PeriodContent
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.habits.presentation.state.prewarmFailedFor
import space.be1ski.vibits.feature.habits.presentation.state.prewarmSucceededFor
import space.be1ski.vibits.feature.journal.domain.emptyJournal

data class StatusLine(
  val refreshing: Boolean,
  val calcFailed: Boolean,
)

fun resolvePeriodContent(
  key: ActivityCacheKey,
  feedState: FeedState,
  habitsState: HabitsState,
  inputs: PrewarmInputs,
): PeriodContent =
  when {
    feedState.journal == emptyJournal -> if (feedState.initialDataLoaded) PeriodContent.EMPTY else PeriodContent.LOADING
    key in habitsState.activityDataCache -> PeriodContent.DATA
    habitsState.prewarmSucceededFor(inputs) -> PeriodContent.EMPTY
    habitsState.prewarmFailedFor(inputs) -> PeriodContent.CALC_ERROR
    else -> PeriodContent.LOADING
  }

fun resolveStatusLine(
  feedState: FeedState,
  habitsState: HabitsState,
  inputs: PrewarmInputs,
): StatusLine {
  val calcFailed = habitsState.prewarmFailedFor(inputs)
  val awaitingPrewarm =
    feedState.journal != emptyJournal && habitsState.lastSucceededPrewarmRevision < feedState.lastReadRevision && !calcFailed
  val refreshing = inputs.appMode == AppMode.ONLINE && (feedState.isPassRunning || awaitingPrewarm)
  return StatusLine(refreshing = refreshing, calcFailed = calcFailed)
}
