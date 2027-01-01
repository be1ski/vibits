package space.be1ski.vibits.feature.feed.presentation.effect

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.sideEffect
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.SyncState
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val RESUME_INTERVAL = 60.seconds

internal class FeedEffectHandler(
  private val journals: Journals,
  private val clock: Clock,
  private val writeHandler: FeedWriteEffectHandler,
) : EffectHandler<FeedEffect, FeedAction> {
  override fun invoke(effect: FeedEffect): Flow<FeedAction> =
    when (effect) {
      FeedEffect.ObserveJournal -> observeJournal()
      FeedEffect.Synchronize -> sideEffect { journals.current.value.synchronize() }
      FeedEffect.SynchronizeAfterResume -> sideEffect { synchronizeAfterResume() }
      is FeedEffect.Write -> writeHandler(effect)
    }

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun observeJournal(): Flow<FeedAction> = journals.current.flatMapLatest { it.view }.map(FeedAction.Loading::ViewChanged)

  private suspend fun synchronizeAfterResume() {
    val journal = journals.current.value
    // Not the view of the state: a pass that has just started may not have come there yet.
    val view = journal.view.value
    if (view.state != SyncState.Running && isLongAgo(view.passEndedAt)) journal.synchronize()
  }

  private fun isLongAgo(passEndedAt: Instant?): Boolean {
    val age = clock.now() - (passEndedAt ?: return true)
    // Negative after the clock was set back: without a pass now it could take hours until the next one.
    return age !in Duration.ZERO..<RESUME_INTERVAL
  }
}
