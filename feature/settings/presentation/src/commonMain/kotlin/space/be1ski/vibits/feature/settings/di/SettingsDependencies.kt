package space.be1ski.vibits.feature.settings.di

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.feature.mode.domain.repository.CountUnsent
import space.be1ski.vibits.feature.mode.domain.usecase.CheckServer
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectServer
import space.be1ski.vibits.feature.mode.domain.usecase.ResetAppUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.SwitchAppModeUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.ExportService
import space.be1ski.vibits.feature.settings.domain.usecase.SaveLanguageUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveSyncDebounceUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveThemeUseCase

@Inject
@Suppress("LongParameterList")
class SettingsDependencies(
  val checkServer: CheckServer,
  val connectServer: ConnectServer,
  val switchAppMode: SwitchAppModeUseCase,
  val resetApp: ResetAppUseCase,
  val countUnsent: CountUnsent,
  val saveLanguage: SaveLanguageUseCase,
  val saveTheme: SaveThemeUseCase,
  val saveSyncDebounce: SaveSyncDebounceUseCase,
  val exportService: ExportService,
)
