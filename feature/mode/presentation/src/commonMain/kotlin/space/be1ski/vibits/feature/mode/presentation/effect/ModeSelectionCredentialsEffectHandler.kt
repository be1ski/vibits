package space.be1ski.vibits.feature.mode.presentation.effect

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.core.ui.form.toCredentialValidationError
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.isFilled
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
      runSuspendCatching { checkConnection(credentials()).getOrThrow() }
        .onSuccess { checked -> emit(ModeSelectionAction.Validation.Succeeded(validationId, checked)) }
        .onFailure {
          Log.w(TAG, "Check failed: ${it.logName()}")
          emit(ModeSelectionAction.Validation.Failed(validationId, it.toCredentialValidationError()))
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
}
