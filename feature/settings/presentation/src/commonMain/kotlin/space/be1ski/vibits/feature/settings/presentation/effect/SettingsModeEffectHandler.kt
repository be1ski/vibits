package space.be1ski.vibits.feature.settings.presentation.effect

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.mode.domain.usecase.ResetAppUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ResetAppWithMemosUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.SwitchAppModeUseCase
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations

private const val TAG = "SettingsModeEffect"

class SettingsModeEffectHandler(
  private val switchAppMode: SwitchAppModeUseCase,
  private val resetApp: ResetAppUseCase,
  private val resetAppWithMemos: ResetAppWithMemosUseCase,
  private val offlineFirstMemoOperations: OfflineFirstMemoOperations,
) : EffectHandler<SettingsEffect.Command.Mode, SettingsAction> {
  override fun invoke(command: SettingsEffect.Command.Mode): Flow<SettingsAction> =
    when (command) {
      is SettingsEffect.Command.SwitchMode -> handleSwitchMode(command)
      is SettingsEffect.Command.CheckUnsentChanges -> handleCheckUnsentChanges(command)
      SettingsEffect.Command.ResetApp -> handleReset("app") { resetApp() }
      SettingsEffect.Command.ResetAppWithMemos -> handleReset("app with memos") { resetAppWithMemos() }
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
        runSuspendCatching { offlineFirstMemoOperations.hasUnsentChanges() }
          .getOrElse { error ->
            // A false warning is better than a silent loss.
            Log.e(TAG, "Failed to check for unsent changes", error)
            true
          }
      emit(SettingsAction.Reset.UnsentChangesChecked(command.checkId, hasUnsentChanges))
    }

  private fun handleReset(
    target: String,
    reset: suspend () -> Unit,
  ): Flow<SettingsAction> =
    actions {
      Log.i(TAG, "Resetting $target")
      runSuspendCatching { reset() }
        .onSuccess { emit(SettingsAction.Reset.ResetCompleted) }
        .onFailure { error ->
          Log.e(TAG, "Failed to reset $target", error)
          emit(SettingsAction.Reset.ResetFailed)
        }
    }
}
