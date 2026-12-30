package space.be1ski.vibits.feature.mode.presentation.effect

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.mode.domain.usecase.SaveAppModeUseCase
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction

private const val TAG = "ModeModeEffect"

class ModeSelectionModeEffectHandler(
  private val saveAppMode: SaveAppModeUseCase,
) : EffectHandler<ModeSelectionEffect.Command.Mode, ModeSelectionAction> {
  override fun invoke(command: ModeSelectionEffect.Command.Mode): Flow<ModeSelectionAction> =
    when (command) {
      is ModeSelectionEffect.Command.SaveMode -> handleSaveMode(command)
    }

  private fun handleSaveMode(command: ModeSelectionEffect.Command.SaveMode): Flow<ModeSelectionAction> =
    actions {
      Log.i(TAG, "Saving mode: ${command.mode}")
      runSuspendCatching { saveAppMode(command.mode) }
        .onSuccess { emit(ModeSelectionAction.Selection.Saved(command.mode)) }
        .onFailure {
          Log.e(TAG, "Saving the mode failed: ${it.logName()}")
          emit(ModeSelectionAction.Selection.SaveFailed(command.mode))
        }
    }
}
