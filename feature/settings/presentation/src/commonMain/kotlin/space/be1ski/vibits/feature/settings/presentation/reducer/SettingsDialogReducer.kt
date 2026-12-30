package space.be1ski.vibits.feature.settings.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.trimmed
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState

internal val dialogReducer: Reducer<SettingsAction.Dialog, SettingsState, SettingsEffect.Command, SettingsEffect.Notification> =
  reducer { action, state ->
    if (state.isResetting) {
      return@reducer
    }
    when (action) {
      is SettingsAction.Dialog.Open -> {
        if (state.isOpen) {
          return@reducer
        }
        state {
          state.copy(
            isOpen = true,
            openedMode = action.appMode,
            openedCredentials = Credentials(action.baseUrl, action.token).trimmed(),
            editBaseUrl = action.baseUrl,
            editToken = action.token,
            credentialsFillId = state.credentialsFillId + 1,
            appMode = action.appMode,
            selectedLanguage = action.language,
            languageChanged = false,
            selectedTheme = action.theme,
            selectedSyncDebounceSeconds = action.syncDebounceSeconds,
            isValidating = false,
            validationError = null,
            showResetConfirmation = false,
            resetFailed = false,
            showLogsDialog = false,
          )
        }
      }

      is SettingsAction.Dialog.Close -> {
        state {
          state.copy(
            isOpen = false,
            isValidating = false,
            validationError = null,
            showResetConfirmation = false,
            showLogsDialog = false,
          )
        }
        notify(SettingsEffect.Notification.DialogClosed)
      }

      is SettingsAction.Dialog.Dismiss -> {
        state {
          state.copy(
            isOpen = false,
            isValidating = false,
            validationError = null,
            showResetConfirmation = false,
            showLogsDialog = false,
          )
        }
        notify(SettingsEffect.Notification.DialogClosed)
      }
    }
  }
