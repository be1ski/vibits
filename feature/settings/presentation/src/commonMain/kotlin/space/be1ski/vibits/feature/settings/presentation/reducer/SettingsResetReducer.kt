package space.be1ski.vibits.feature.settings.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState

internal val resetReducer: Reducer<SettingsAction.Reset, SettingsState, SettingsEffect.Command, SettingsEffect.Notification> =
  reducer { action, state ->
    when (action) {
      is SettingsAction.Reset.RequestReset -> {
        val checkId = state.resetCheckId + 1
        state { state.withoutConnection().copy(showResetConfirmation = true, hasUnsentChanges = null, resetCheckId = checkId) }
        command(SettingsEffect.Command.CheckUnsentChanges(checkId))
      }

      is SettingsAction.Reset.UnsentChangesChecked -> {
        if (action.checkId == state.resetCheckId) {
          state { state.copy(hasUnsentChanges = action.hasUnsentChanges) }
        }
      }

      is SettingsAction.Reset.ConfirmReset -> {
        if (state.canConfirmReset) {
          state { state.copy(isResetting = true, resetFailed = false, isValidating = false) }
          command(SettingsEffect.Command.ResetApp)
        }
      }

      is SettingsAction.Reset.ConfirmResetWithMemos -> {
        if (state.canConfirmReset) {
          state { state.copy(isResetting = true, resetFailed = false, isValidating = false) }
          command(SettingsEffect.Command.ResetAppWithMemos)
        }
      }

      is SettingsAction.Reset.CancelReset -> {
        if (!state.isResetting) {
          state { state.copy(showResetConfirmation = false) }
        }
      }

      is SettingsAction.Reset.ResetCompleted -> {
        state { state.copy(isOpen = false, showResetConfirmation = false, isResetting = false) }
        notify(SettingsEffect.Notification.ResetCompleted)
      }

      is SettingsAction.Reset.ResetFailed -> {
        state { state.copy(showResetConfirmation = false, isResetting = false, resetFailed = true) }
      }
    }
  }
