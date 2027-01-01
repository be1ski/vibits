package space.be1ski.vibits.feature.settings.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState

val settingsReducer: Reducer<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification> =
  { action, state ->
    if (state.isConnecting && action !is SettingsAction.Connection && action !is SettingsAction.Export) {
      typedTextReducer(action, state)
    } else {
      when (action) {
        is SettingsAction.Dialog -> dialogReducer(action, state)
        is SettingsAction.Input -> inputReducer(action, state)
        is SettingsAction.Validation -> validationReducer(action, state)
        is SettingsAction.Connection -> connectionReducer(action, state)
        is SettingsAction.Reset -> resetReducer(action, state)
        is SettingsAction.Export -> exportReducer(action, state)
        is SettingsAction.SaveAndLogs -> saveAndLogsReducer(action, state)
      }
    }
  }

/** Only text the fields already show is taken: the next Save has to check it. */
private val typedTextReducer: Reducer<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification> =
  reducer { action, state ->
    if (action is SettingsAction.Input.UpdateBaseUrl) state { state.copy(editBaseUrl = action.value) }
    if (action is SettingsAction.Input.UpdateToken) state { state.copy(editToken = action.value) }
  }
