package space.be1ski.vibits.feature.settings.presentation.effect

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.feature.settings.domain.usecase.ExportService
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction

class SettingsExportEffectHandler(
  private val exportService: ExportService,
) : EffectHandler<SettingsEffect.Command.Export, SettingsAction> {
  override fun invoke(command: SettingsEffect.Command.Export): Flow<SettingsAction> =
    actions {
      val result =
        when (command) {
          is SettingsEffect.Command.ExportLogs -> exportService.exportLogs()
          is SettingsEffect.Command.ExportData -> exportService.exportData()
        }
      emit(SettingsAction.Export.Exported(command.exportId, result))
    }
}
