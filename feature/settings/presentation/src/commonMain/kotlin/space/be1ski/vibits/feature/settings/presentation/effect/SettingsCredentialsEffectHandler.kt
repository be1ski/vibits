package space.be1ski.vibits.feature.settings.presentation.effect

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.mode.domain.model.ConnectResult
import space.be1ski.vibits.feature.mode.domain.usecase.CheckConnectionUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectOnlineUseCase
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction

private const val TAG = "SettingsCredentialsEffect"

class SettingsCredentialsEffectHandler(
  private val checkConnection: CheckConnectionUseCase,
  private val connectOnline: ConnectOnlineUseCase,
) : EffectHandler<SettingsEffect.Command.Credentials, SettingsAction> {
  override fun invoke(command: SettingsEffect.Command.Credentials): Flow<SettingsAction> =
    when (command) {
      is SettingsEffect.Command.ValidateCredentials -> handleValidateCredentials(command)
      is SettingsEffect.Command.Connect -> handleConnect(command)
    }

  private fun handleValidateCredentials(command: SettingsEffect.Command.ValidateCredentials): Flow<SettingsAction> =
    actions {
      Log.d(TAG, "Testing connection")
      checkConnection(Credentials(command.baseUrl, command.token))
        .onSuccess { checked -> emit(SettingsAction.Validation.ValidationSucceeded(command.validationId, checked)) }
        .onFailure {
          Log.w(TAG, "Check failed: ${it.logName()}")
          emit(SettingsAction.Validation.ValidationFailed(command.validationId, CredentialValidationError.CONNECTION_FAILED))
        }
    }

  private fun handleConnect(command: SettingsEffect.Command.Connect): Flow<SettingsAction> =
    actions {
      Log.i(TAG, "Connecting, discardUnsent=${command.discardUnsent}")
      val action =
        when (val result = connectOnline(command.checked, command.discardUnsent)) {
          is ConnectResult.Connected -> SettingsAction.Connection.Connected(result.accountChanged)
          is ConnectResult.UnsentChanges -> SettingsAction.Connection.UnsentChangesFound
          is ConnectResult.Failed -> SettingsAction.Connection.Failed
        }
      emit(action)
    }
}
