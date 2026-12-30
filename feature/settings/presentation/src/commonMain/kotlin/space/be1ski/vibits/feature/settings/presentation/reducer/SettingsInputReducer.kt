package space.be1ski.vibits.feature.settings.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState

internal val inputReducer: Reducer<SettingsAction.Input, SettingsState, SettingsEffect.Command, SettingsEffect.Notification> =
  reducer { action, state ->
    when (action) {
      is SettingsAction.Input.UpdateBaseUrl -> {
        state { state.withoutConnection().copy(editBaseUrl = action.value, validationError = null, isValidating = false) }
      }

      is SettingsAction.Input.UpdateToken -> {
        state { state.withoutConnection().copy(editToken = action.value, validationError = null, isValidating = false) }
      }

      is SettingsAction.Input.SelectMode -> {
        state { state.withoutConnection().copy(appMode = action.mode, validationError = null, isValidating = false) }
      }

      is SettingsAction.Input.SelectLanguage -> {
        state { state.copy(selectedLanguage = action.language, languageChanged = true) }
      }

      is SettingsAction.Input.SelectTheme -> {
        state { state.copy(selectedTheme = action.theme) }
      }

      is SettingsAction.Input.SelectSyncDebounce -> {
        state { state.copy(selectedSyncDebounceSeconds = action.seconds) }
      }

      is SettingsAction.Input.ModeSwitched -> {
        notify(SettingsEffect.Notification.ModeChanged(state.appMode))
      }
    }
  }
