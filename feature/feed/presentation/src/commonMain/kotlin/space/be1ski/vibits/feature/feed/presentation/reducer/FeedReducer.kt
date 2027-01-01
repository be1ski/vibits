package space.be1ski.vibits.feature.feed.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffect
import space.be1ski.vibits.feature.feed.presentation.state.FeedState

internal val feedReducer: Reducer<FeedAction, FeedState, FeedEffect, Nothing> =
  { action, state ->
    when (action) {
      is FeedAction.Loading -> loadingReducer(action, state)
      is FeedAction.Crud -> crudReducer(action, state)
      is FeedAction.CreateDialog -> createDialogReducer(action, state)
      is FeedAction.EditDialog -> editDialogReducer(action, state)
      is FeedAction.Held -> heldReducer(action, state)
      is FeedAction.Sync -> syncReducer(action, state)
    }
  }
