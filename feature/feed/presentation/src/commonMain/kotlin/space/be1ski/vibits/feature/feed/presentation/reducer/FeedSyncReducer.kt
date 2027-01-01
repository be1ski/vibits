package space.be1ski.vibits.feature.feed.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffect
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.journal.domain.owns

internal val syncReducer: Reducer<FeedAction.Sync, FeedState, FeedEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is FeedAction.Sync.AppResumed -> {
        command(FeedEffect.SynchronizeAfterResume)
      }

      is FeedAction.Sync.StatusClicked -> {
        state {
          when {
            // A late click: the other modes have no dot
            !AppMode.ONLINE.owns(state.owner) -> state
            state.held.isEmpty() -> state.copy(showSyncLogDialog = true)
            else -> state.copy(showHeldDialog = true)
          }
        }
      }

      is FeedAction.Sync.DismissSyncLogDialog -> {
        state { state.copy(showSyncLogDialog = false) }
      }
    }
  }
