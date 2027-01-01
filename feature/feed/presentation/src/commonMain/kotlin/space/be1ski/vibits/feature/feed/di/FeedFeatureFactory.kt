package space.be1ski.vibits.feature.feed.di

import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.elm.FeatureImpl
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffect
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffectHandler
import space.be1ski.vibits.feature.feed.presentation.effect.FeedWriteEffectHandler
import space.be1ski.vibits.feature.feed.presentation.reducer.feedReducer
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.state.restoreDrafts

/** [savedDrafts] is the result of `saveDrafts` in an earlier process. */
fun createFeedFeature(
  dependencies: FeedDependencies,
  savedDrafts: String?,
): Feature<FeedAction, FeedState, FeedEffect, Nothing> =
  FeatureImpl(
    name = "feed",
    initialState = savedDrafts?.let(FeedState()::restoreDrafts) ?: FeedState(),
    reducer = feedReducer,
    effectHandler =
      FeedEffectHandler(
        journals = dependencies.journals,
        clock = dependencies.clock,
        writeHandler = FeedWriteEffectHandler(dependencies.journals, dependencies.newId, dependencies.clock),
      ),
    initialCommands = listOf(FeedEffect.ObserveJournal),
  )
