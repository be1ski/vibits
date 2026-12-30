package space.be1ski.vibits.feature.mode.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.isFilled
import space.be1ski.vibits.feature.auth.domain.model.trimmed
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Command
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Notification
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import space.be1ski.vibits.feature.mode.presentation.state.withCredentialsDialogClosed

internal val validationReducer: Reducer<ModeSelectionAction.Validation, ModeSelectionState, Command, Notification> =
  reducer { action, state ->
    when (action) {
      is ModeSelectionAction.Validation.Submit -> {
        val credentials = Credentials(state.baseUrl, state.token).trimmed()
        if (!credentials.isFilled) {
          state { state.copy(error = CredentialValidationError.FILL_ALL_FIELDS) }
        } else {
          state { state.copy(isValidating = true, checkedCredentials = credentials, error = null) }
          command(Command.ValidateCredentials(credentials.baseUrl, credentials.token))
        }
      }

      is ModeSelectionAction.Validation.Succeeded -> {
        state { state.withCredentialsDialogClosed() }
        state.checkedCredentials?.let { command(Command.SaveCredentials(it.baseUrl, it.token)) }
        command(Command.SaveMode(AppMode.ONLINE))
        notify(Notification.ModeSelected(AppMode.ONLINE))
      }

      is ModeSelectionAction.Validation.Failed -> {
        state { state.copy(isValidating = false, error = CredentialValidationError.CONNECTION_FAILED) }
      }
    }
  }
