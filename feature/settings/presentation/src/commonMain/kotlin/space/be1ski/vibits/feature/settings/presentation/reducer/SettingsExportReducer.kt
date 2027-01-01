package space.be1ski.vibits.feature.settings.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState

internal val exportReducer: Reducer<SettingsAction.Export, SettingsState, SettingsEffect.Command, SettingsEffect.Notification> =
  reducer { action, state ->
    when (action) {
      SettingsAction.Export.ExportLogs -> {
        val exportId = state.exportId + 1
        state { state.copy(exportId = exportId, exportResult = null) }
        command(SettingsEffect.Command.ExportLogs(exportId))
      }

      SettingsAction.Export.ExportData -> {
        val exportId = state.exportId + 1
        state { state.copy(exportId = exportId, exportResult = null) }
        command(SettingsEffect.Command.ExportData(exportId))
      }

      is SettingsAction.Export.Exported -> {
        if (action.exportId == state.exportId) {
          state { state.copy(exportResult = action.result) }
        }
      }

      is SettingsAction.Export.HideResult -> {
        if (action.exportId == state.exportId) {
          state { state.copy(exportResult = null) }
        }
      }
    }
  }
