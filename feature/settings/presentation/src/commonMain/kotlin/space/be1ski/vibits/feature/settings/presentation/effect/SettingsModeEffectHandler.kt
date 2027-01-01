package space.be1ski.vibits.feature.settings.presentation.effect

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.mode.domain.model.ResetResult
import space.be1ski.vibits.feature.mode.domain.repository.CountUnsent
import space.be1ski.vibits.feature.mode.domain.usecase.ResetAppUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.SwitchAppModeUseCase
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction

private const val TAG = "SettingsModeEffect"

class SettingsModeEffectHandler(
  private val switchAppMode: SwitchAppModeUseCase,
  private val resetApp: ResetAppUseCase,
  private val countUnsent: CountUnsent,
) : EffectHandler<SettingsEffect.Command.Mode, SettingsAction> {
  override fun invoke(command: SettingsEffect.Command.Mode): Flow<SettingsAction> =
    when (command) {
      is SettingsEffect.Command.SwitchMode -> handleSwitchMode(command)
      is SettingsEffect.Command.CheckUnsentChanges -> handleCheckUnsentChanges(command)
      is SettingsEffect.Command.ResetApp -> handleReset(command)
    }

  private fun handleSwitchMode(command: SettingsEffect.Command.SwitchMode): Flow<SettingsAction> =
    actions {
      Log.i(TAG, "Switching mode to ${command.mode}")
      val changed = switchAppMode(command.mode)
      if (changed) {
        emit(SettingsAction.Input.ModeSwitched)
      }
    }

  private fun handleCheckUnsentChanges(command: SettingsEffect.Command.CheckUnsentChanges): Flow<SettingsAction> =
    actions {
      val hasUnsentChanges =
        runSuspendCatching { countUnsent() > 0 }
          .getOrElse { error ->
            // A false warning is better than a silent loss.
            Log.e(TAG, "Failed to check for unsent changes", error)
            true
          }
      emit(SettingsAction.Reset.UnsentChangesChecked(command.checkId, hasUnsentChanges))
    }

  private fun handleReset(command: SettingsEffect.Command.ResetApp): Flow<SettingsAction> =
    actions {
      Log.i(TAG, "Resetting, everything=${command.everything}")
      val action =
        when (resetApp(command.everything)) {
          ResetResult.COMPLETE -> SettingsAction.Reset.ResetCompleted
          ResetResult.INCOMPLETE -> SettingsAction.Reset.ResetIncomplete
          ResetResult.MODE_KEPT -> SettingsAction.Reset.ResetFailed
        }
      emit(action)
    }
}
