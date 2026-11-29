package space.be1ski.vibits.feature.habits.presentation.effect

import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.habits.domain.model.PrewarmResult
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.memos.domain.model.Memo

private const val TAG = "HabitsActivityEffect"

class HabitsActivityEffectHandler(
  private val prewarm: suspend (memos: List<Memo>, appMode: AppMode, today: LocalDate) -> List<PrewarmResult>,
) : EffectHandler<HabitsEffect.Activity, HabitsAction> {
  override fun invoke(effect: HabitsEffect.Activity): Flow<HabitsAction> =
    when (effect) {
      is HabitsEffect.RunPrewarmAllRanges -> runPrewarm(effect)
    }

  private fun runPrewarm(effect: HabitsEffect.RunPrewarmAllRanges): Flow<HabitsAction> =
    actions {
      Log.d(TAG, "Prewarming all ranges for ${effect.inputs}")
      val action =
        runSuspendCatching { prewarm(effect.memos, effect.inputs.appMode, effect.inputs.today) }.fold(
          onSuccess = { HabitsAction.Cache.PrewarmSucceeded(effect.inputs, it) },
          onFailure = {
            Log.e(TAG, "Prewarm failed for ${effect.inputs}", it)
            HabitsAction.Cache.PrewarmFailed(effect.inputs)
          },
        )
      emit(action)
    }
}
