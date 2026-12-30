package space.be1ski.vibits.feature.mode.presentation.effect

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.core.utils.logging.maskUrl
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.isFilled
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadKeychainCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadStoredOrConfiguredCredentialsUseCase
import space.be1ski.vibits.feature.mode.domain.model.ConnectResult
import space.be1ski.vibits.feature.mode.domain.usecase.CheckConnectionUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectOnlineUseCase
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction

private const val TAG = "ModeCredentialsEffect"

class ModeSelectionCredentialsEffectHandler(
  private val checkConnection: CheckConnectionUseCase,
  private val connectOnline: ConnectOnlineUseCase,
  private val loadStoredOrConfiguredCredentials: LoadStoredOrConfiguredCredentialsUseCase,
  private val loadCredentials: LoadCredentialsUseCase,
  private val loadKeychainCredentials: LoadKeychainCredentialsUseCase,
) : EffectHandler<ModeSelectionEffect.Command.Credentials, ModeSelectionAction> {
  override fun invoke(command: ModeSelectionEffect.Command.Credentials): Flow<ModeSelectionAction> =
    when (command) {
      ModeSelectionEffect.Command.InitializeFromLocalConfig -> handleInitializeFromLocalConfig()
      ModeSelectionEffect.Command.CheckStoredCredentials -> handleCheckStoredCredentials()
      ModeSelectionEffect.Command.UseStoredCredentialsWithValidation -> validate { loadStoredOrConfiguredCredentials() }
      is ModeSelectionEffect.Command.ValidateCredentials -> validate { Credentials(command.baseUrl, command.token) }
      is ModeSelectionEffect.Command.Connect -> handleConnect(command)
      ModeSelectionEffect.Command.LoadFromKeychain -> handleLoadFromKeychain()
    }

  private fun handleInitializeFromLocalConfig(): Flow<ModeSelectionAction> =
    actions {
      val keychainAvailable = loadKeychainCredentials.isAvailable()
      if (loadStoredOrConfiguredCredentials().isFilled) {
        Log.d(TAG, "Stored or configured credentials found")
        emit(ModeSelectionAction.StoredCredentials.Found(isKeychainAvailable = keychainAvailable))
      } else {
        Log.d(TAG, "No stored or configured credentials")
        emit(ModeSelectionAction.StoredCredentials.NotFound(isKeychainAvailable = keychainAvailable))
      }
    }

  private fun handleCheckStoredCredentials(): Flow<ModeSelectionAction> =
    actions {
      val keychainAvailable = loadKeychainCredentials.isAvailable()
      val credentials = loadCredentials()
      if (credentials.isFilled) {
        Log.d(TAG, "Stored credentials found")
        emit(ModeSelectionAction.StoredCredentials.Found(isKeychainAvailable = keychainAvailable))
      } else {
        Log.d(TAG, "No stored credentials")
        emit(ModeSelectionAction.StoredCredentials.NotFound(isKeychainAvailable = keychainAvailable))
      }
    }

  private fun validate(credentials: () -> Credentials): Flow<ModeSelectionAction> =
    actions {
      Log.d(TAG, "Testing connection")
      runSuspendCatching { checkConnection(credentials()).getOrThrow() }
        .onSuccess { checked -> emit(ModeSelectionAction.Validation.Succeeded(checked)) }
        .onFailure {
          Log.w(TAG, "Check failed: ${it.logName()}")
          emit(ModeSelectionAction.Validation.Failed)
        }
    }

  private fun handleConnect(command: ModeSelectionEffect.Command.Connect): Flow<ModeSelectionAction> =
    actions {
      Log.i(TAG, "Connecting, discardUnsent=${command.discardUnsent}")
      val action =
        when (connectOnline(command.checked, command.discardUnsent)) {
          is ConnectResult.Connected -> ModeSelectionAction.Connection.Connected
          is ConnectResult.UnsentChanges -> ModeSelectionAction.Connection.UnsentChangesFound
          is ConnectResult.Failed -> ModeSelectionAction.Connection.Failed
        }
      emit(action)
    }

  private fun handleLoadFromKeychain(): Flow<ModeSelectionAction> =
    actions {
      val credentials = loadKeychainCredentials()
      if (credentials != null) {
        Log.d(TAG, "Keychain credentials loaded: baseUrl=${credentials.baseUrl.maskUrl()}")
        emit(ModeSelectionAction.Keychain.Loaded(baseUrl = credentials.baseUrl, token = credentials.token))
      } else {
        Log.d(TAG, "No keychain credentials found")
        emit(ModeSelectionAction.Keychain.NotFound)
      }
    }
}
