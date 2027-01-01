package space.be1ski.vibits.feature.settings.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.ReducerContext
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.isFilled
import space.be1ski.vibits.feature.auth.domain.model.trimmed
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState

internal val saveAndLogsReducer: Reducer<SettingsAction.SaveAndLogs, SettingsState, SettingsEffect.Command, SettingsEffect.Notification> =
  reducer { action, state ->
    when (action) {
      is SettingsAction.SaveAndLogs.OpenLogs -> {
        state { state.copy(showLogsDialog = true) }
      }

      is SettingsAction.SaveAndLogs.CloseLogs -> {
        state { state.copy(showLogsDialog = false) }
      }

      is SettingsAction.SaveAndLogs.Save -> {
        if (!state.isOpen) return@reducer
        if (state.appMode == AppMode.ONLINE) {
          val credentials = Credentials(state.editBaseUrl, state.editToken).trimmed()
          if (!credentials.isFilled) {
            state { state.withoutConnection().copy(isValidating = false, validationError = CredentialValidationError.FillAllFields) }
          } else if (state.isConnectedWith(credentials)) {
            state { state.withoutConnection().copy(isOpen = false) }
            savePreferences(state)
          } else {
            val validationId = state.validationId + 1
            state {
              state.withoutConnection().copy(isValidating = true, validationError = null, validationId = validationId)
            }
            command(SettingsEffect.Command.ValidateCredentials(credentials.baseUrl, credentials.token, validationId))
          }
        } else {
          state { state.withoutConnection().copy(isOpen = false) }
          command(SettingsEffect.Command.SwitchMode(state.appMode))
          savePreferences(state)
        }
      }
    }
  }

/** Nothing is left to ask the server about it. */
private fun SettingsState.isConnectedWith(credentials: Credentials): Boolean =
  openedMode == AppMode.ONLINE && credentials == openedCredentials && credentials !in unfinishedCredentials && !isOtherData

internal fun ReducerContext<SettingsState, SettingsEffect.Command, SettingsEffect.Notification>.savePreferences(state: SettingsState) {
  command(SettingsEffect.Command.SaveLanguage(state.selectedLanguage))
  command(SettingsEffect.Command.SaveTheme(state.selectedTheme))
  command(SettingsEffect.Command.SaveSyncDebounce(state.selectedSyncDebounceSeconds))
  notify(SettingsEffect.Notification.LanguageChanged(state.selectedLanguage))
  notify(SettingsEffect.Notification.ThemeChanged(state.selectedTheme))
}
