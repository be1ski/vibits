package space.be1ski.vibits.feature.mode.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Command
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Notification
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import space.be1ski.vibits.feature.mode.presentation.state.withCredentialsDialogClosed
import space.be1ski.vibits.feature.mode.presentation.state.withoutConnection

internal val connectionReducer: Reducer<ModeSelectionAction.Connection, ModeSelectionState, Command, Notification> =
  reducer { action, state ->
    val checked = state.checked ?: return@reducer
    when (action) {
      is ModeSelectionAction.Connection.Connected -> {
        state { state.withoutConnection().withCredentialsDialogClosed().copy(showQuickOnlineDialog = false) }
        notify(Notification.ModeSelected(AppMode.ONLINE))
      }

      is ModeSelectionAction.Connection.UnsentChangesFound -> {
        if (state.isSubmittedPairOnScreen) {
          state { state.copy(isConnecting = false, showDiscardQuestion = true) }
        } else {
          state { state.withoutConnection() }
        }
      }

      is ModeSelectionAction.Connection.Failed -> {
        state { state.withoutConnection().copy(error = CredentialValidationError.SAVE_FAILED) }
      }

      is ModeSelectionAction.Connection.ConfirmDiscard -> {
        state { state.copy(isConnecting = true) }
        command(Command.Connect(checked, discardUnsent = true))
      }

      is ModeSelectionAction.Connection.CancelDiscard -> {
        state { state.withoutConnection() }
      }
    }
  }
