package space.be1ski.vibits.feature.habits.presentation.effect

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction

class HabitsEffectHandler(
  private val sendHandler: HabitsSendEffectHandler,
  private val activityHandler: HabitsActivityEffectHandler,
) : EffectHandler<HabitsEffect, HabitsAction> {
  override fun invoke(effect: HabitsEffect): Flow<HabitsAction> =
    when (effect) {
      is HabitsEffect.Send -> sendHandler(effect)
      is HabitsEffect.Activity -> activityHandler(effect)
    }
}
