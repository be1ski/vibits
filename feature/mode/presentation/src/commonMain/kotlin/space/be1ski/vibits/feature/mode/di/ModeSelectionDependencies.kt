package space.be1ski.vibits.feature.mode.di

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.feature.auth.domain.usecase.LoadStoredOrConfiguredCredentialsUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.CheckServer
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectServer
import space.be1ski.vibits.feature.mode.domain.usecase.SaveAppModeUseCase
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionOldDataEffectHandler

@Inject
class ModeSelectionDependencies(
  val checkServer: CheckServer,
  val connectServer: ConnectServer,
  val loadStoredOrConfiguredCredentials: LoadStoredOrConfiguredCredentialsUseCase,
  val saveAppMode: SaveAppModeUseCase,
  val oldDataHandler: ModeSelectionOldDataEffectHandler,
)
