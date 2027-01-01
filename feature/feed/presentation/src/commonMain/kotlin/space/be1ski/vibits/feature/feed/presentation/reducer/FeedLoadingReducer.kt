package space.be1ski.vibits.feature.feed.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffect
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.state.withView

internal val loadingReducer: Reducer<FeedAction.Loading, FeedState, FeedEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is FeedAction.Loading.Retry -> {
        state { state.copy(writeFailure = null) }
        command(FeedEffect.Synchronize)
      }

      is FeedAction.Loading.ChangePostFilter -> {
        state { state.copy(activePostFilter = action.filter) }
      }

      is FeedAction.Loading.ViewChanged -> {
        state { state.withView(action.view) }
      }
    }
  }
