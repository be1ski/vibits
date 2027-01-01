package space.be1ski.vibits.feature.settings.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.trimmed
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState

internal val connectionReducer: Reducer<SettingsAction.Connection, SettingsState, SettingsEffect.Command, SettingsEffect.Notification> =
  reducer { action, state ->
    val checked = state.checked ?: return@reducer
    when (action) {
      is SettingsAction.Connection.Connected -> {
        state { state.withoutConnection().copy(isOpen = false, appMode = AppMode.ONLINE, unfinishedCredentials = emptySet()) }
        savePreferences(state)
        notify(SettingsEffect.Notification.OnlineConnected(checked.credentials, action.accountChanged))
      }

      is SettingsAction.Connection.OtherDataFound -> {
        // Text typed during the connect step was not checked: the question would be about a pair that is not on the screen.
        val isCheckedPairOnScreen = Credentials(state.editBaseUrl, state.editToken).trimmed() == checked.credentials
        if (isCheckedPairOnScreen) {
          state { state.copy(isConnecting = false, unsentToDrop = action.unsent, showLogsDialog = false) }
        } else {
          state { state.withoutConnection() }
        }
      }

      is SettingsAction.Connection.Failed -> {
        val failed = state.withoutConnection().copy(validationError = action.error)
        // The queue is read before the first write.
        val isNothingWritten = action.error == CredentialValidationError.Unreadable
        val unfinished = state.unfinishedCredentials + checked.credentials
        state { if (isNothingWritten) failed else failed.copy(openedCredentials = noPair, unfinishedCredentials = unfinished) }
      }

      is SettingsAction.Connection.ConfirmDiscard -> {
        if (state.unsentToDrop != null && !state.isConnecting) {
          state { state.copy(isConnecting = true) }
          command(SettingsEffect.Command.Connect(checked, dropCopy = true))
        }
      }

      is SettingsAction.Connection.CancelDiscard -> {
        if (!state.isConnecting) {
          state { state.withoutConnection() }
        }
      }
    }
  }

private val noPair = Credentials(baseUrl = "", token = "")

/** The question goes together with the pair it is about: a late answer finds nothing to connect. */
internal fun SettingsState.withoutConnection(): SettingsState = copy(checked = null, isConnecting = false, unsentToDrop = null)
