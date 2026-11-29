package space.be1ski.vibits.feature.homescreen.presentation.effect

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.sideEffect
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.settings.domain.usecase.SavePostsTimeRangeTabUseCase

internal class AppEffectHandler(
  private val savePostsTimeRangeTab: SavePostsTimeRangeTabUseCase,
) : EffectHandler<AppEffect, AppAction> {
  override fun invoke(effect: AppEffect): Flow<AppAction> =
    sideEffect {
      when (effect) {
        is AppEffect.SavePostsTimeRangeTab -> {
          savePostsTimeRangeTab(effect.tab)
        }
      }
    }
}
