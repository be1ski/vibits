package space.be1ski.vibits.feature.mode.presentation.effect

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.isFilled
import space.be1ski.vibits.feature.auth.domain.usecase.LoadStoredOrConfiguredCredentialsUseCase
import space.be1ski.vibits.feature.mode.domain.model.CheckResult
import space.be1ski.vibits.feature.mode.domain.model.ConnectResult
import space.be1ski.vibits.feature.mode.domain.usecase.CheckServer
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectServer
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction

private const val TAG = "ModeCredentialsEffect"

class ModeSelectionCredentialsEffectHandler(
  private val checkServer: CheckServer,
  private val connectServer: ConnectServer,
  private val loadStoredOrConfiguredCredentials: LoadStoredOrConfiguredCredentialsUseCase,
) : EffectHandler<ModeSelectionEffect.Command.Credentials, ModeSelectionAction> {
  override fun invoke(command: ModeSelectionEffect.Command.Credentials): Flow<ModeSelectionAction> =
    when (command) {
      ModeSelectionEffect.Command.InitializeFromLocalConfig -> handleInitializeFromLocalConfig()
      is ModeSelectionEffect.Command.UseStoredCredentialsWithValidation ->
        validate(command.validationId) { loadStoredOrConfiguredCredentials() }
      is ModeSelectionEffect.Command.ValidateCredentials ->
        validate(command.validationId) { Credentials(command.baseUrl, command.token) }
      is ModeSelectionEffect.Command.Connect -> handleConnect(command)
    }

  private fun handleInitializeFromLocalConfig(): Flow<ModeSelectionAction> =
    actions {
      if (loadStoredOrConfiguredCredentials().isFilled) {
        Log.d(TAG, "Stored or configured credentials found")
        emit(ModeSelectionAction.QuickOnline.Show)
      } else {
        Log.d(TAG, "No stored or configured credentials")
      }
    }

  private fun validate(
    validationId: Int,
    credentials: () -> Credentials,
  ): Flow<ModeSelectionAction> =
    actions {
      Log.d(TAG, "Testing connection")
      val result =
        runSuspendCatching { credentials() }
          .onFailure { Log.w(TAG, "The stored pair does not read: ${it.logName()}") }
          .fold(onSuccess = { checkServer(it) }, onFailure = { CheckResult.Failed(CredentialValidationError.Unreadable) })
      val action =
        when (result) {
          is CheckResult.Ready -> ModeSelectionAction.Validation.Succeeded(validationId, result.checked)
          is CheckResult.Failed -> ModeSelectionAction.Validation.Failed(validationId, result.error)
        }
      emit(action)
    }

  private fun handleConnect(command: ModeSelectionEffect.Command.Connect): Flow<ModeSelectionAction> =
    actions {
      Log.i(TAG, "Connecting, dropCopy=${command.dropCopy}")
      val action =
        when (val result = connectServer(command.checked, command.dropCopy)) {
          is ConnectResult.Connected -> ModeSelectionAction.Connection.Connected
          is ConnectResult.OtherData -> ModeSelectionAction.Connection.OtherDataFound(result.unsent)
          ConnectResult.Unreadable -> ModeSelectionAction.Connection.Failed(CredentialValidationError.Unreadable)
          ConnectResult.Failed -> ModeSelectionAction.Connection.Failed(CredentialValidationError.SaveFailed)
        }
      emit(action)
    }
}
