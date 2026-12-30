package space.be1ski.vibits.feature.mode.di

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadKeychainCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadStoredOrConfiguredCredentialsUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.CheckConnectionUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectOnlineUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.SaveAppModeUseCase

@Inject
class ModeSelectionDependencies(
  val checkConnection: CheckConnectionUseCase,
  val connectOnline: ConnectOnlineUseCase,
  val loadStoredOrConfiguredCredentials: LoadStoredOrConfiguredCredentialsUseCase,
  val loadCredentials: LoadCredentialsUseCase,
  val loadKeychainCredentials: LoadKeychainCredentialsUseCase,
  val saveAppMode: SaveAppModeUseCase,
)
