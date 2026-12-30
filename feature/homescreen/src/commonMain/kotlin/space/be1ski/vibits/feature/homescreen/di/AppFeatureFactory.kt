package space.be1ski.vibits.feature.homescreen.di

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.elm.FeatureImpl
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.homescreen.presentation.effect.AppEffect
import space.be1ski.vibits.feature.homescreen.presentation.effect.AppEffectHandler
import space.be1ski.vibits.feature.homescreen.presentation.reducer.appReducer
import space.be1ski.vibits.feature.settings.domain.model.UserPreferences
import space.be1ski.vibits.feature.settings.domain.usecase.SavePostsTimeRangeTabUseCase

internal fun createAppFeature(
  savePostsTimeRangeTab: SavePostsTimeRangeTabUseCase,
  initialMode: AppMode,
  currentDate: LocalDate,
  initialPrefs: UserPreferences,
): Feature<AppAction, AppState, AppEffect, Nothing> =
  FeatureImpl(
    name = "app",
    initialState =
      AppState(
        appMode = initialMode,
        periodStartDate = currentDate,
        postsTimeRangeTab = initialPrefs.postsTimeRangeTab,
      ),
    reducer = appReducer,
    effectHandler = AppEffectHandler(savePostsTimeRangeTab),
  )
