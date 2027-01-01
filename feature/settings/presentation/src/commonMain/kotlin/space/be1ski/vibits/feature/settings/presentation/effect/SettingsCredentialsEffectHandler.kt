package space.be1ski.vibits.feature.settings.presentation.effect

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.mode.domain.model.CheckResult
import space.be1ski.vibits.feature.mode.domain.model.ConnectResult
import space.be1ski.vibits.feature.mode.domain.usecase.CheckServer
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectServer
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction

private const val TAG = "SettingsCredentialsEffect"

class SettingsCredentialsEffectHandler(
  private val checkServer: CheckServer,
  private val connectServer: ConnectServer,
) : EffectHandler<SettingsEffect.Command.Credentials, SettingsAction> {
  override fun invoke(command: SettingsEffect.Command.Credentials): Flow<SettingsAction> =
    when (command) {
      is SettingsEffect.Command.ValidateCredentials -> handleValidateCredentials(command)
      is SettingsEffect.Command.Connect -> handleConnect(command)
    }

  private fun handleValidateCredentials(command: SettingsEffect.Command.ValidateCredentials): Flow<SettingsAction> =
    actions {
      Log.d(TAG, "Testing connection")
      val action =
        when (val result = checkServer(Credentials(command.baseUrl, command.token))) {
          is CheckResult.Ready -> SettingsAction.Validation.ValidationSucceeded(command.validationId, result.checked)
          is CheckResult.Failed -> SettingsAction.Validation.ValidationFailed(command.validationId, result.error)
        }
      emit(action)
    }

  private fun handleConnect(command: SettingsEffect.Command.Connect): Flow<SettingsAction> =
    actions {
      Log.i(TAG, "Connecting, dropCopy=${command.dropCopy}")
      val action =
        when (val result = connectServer(command.checked, command.dropCopy)) {
          is ConnectResult.Connected -> SettingsAction.Connection.Connected(result.accountChanged)
          is ConnectResult.OtherData -> SettingsAction.Connection.OtherDataFound(result.unsent)
          ConnectResult.Unreadable -> SettingsAction.Connection.Failed(CredentialValidationError.Unreadable)
          ConnectResult.Failed -> SettingsAction.Connection.Failed(CredentialValidationError.SaveFailed)
        }
      emit(action)
    }
}
