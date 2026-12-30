package space.be1ski.vibits.feature.mode.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.isFilled
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Command
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Notification
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import space.be1ski.vibits.feature.mode.presentation.state.withoutConnection

internal val validationReducer: Reducer<ModeSelectionAction.Validation, ModeSelectionState, Command, Notification> =
  reducer { action, state ->
    when (action) {
      is ModeSelectionAction.Validation.Submit -> {
        val credentials = state.typedCredentials
        if (!credentials.isFilled) {
          state { state.copy(error = CredentialValidationError.FILL_ALL_FIELDS) }
        } else {
          val validationId = state.validationId + 1
          state {
            state.copy(
              isValidating = true,
              validationId = validationId,
              submittedCredentials = credentials,
              unsavedMode = null,
              error = null,
            )
          }
          command(Command.ValidateCredentials(credentials.baseUrl, credentials.token, validationId))
        }
      }

      is ModeSelectionAction.Validation.Succeeded -> {
        if (state.isSubmittedPairOnScreen) {
          state { state.copy(isValidating = false, isConnecting = true, checked = action.checked) }
          command(Command.Connect(action.checked, discardUnsent = false))
        } else {
          state { state.withoutConnection().copy(isValidating = false) }
        }
      }

      is ModeSelectionAction.Validation.Failed -> {
        val error = action.error.takeIf { state.isSubmittedPairOnScreen }
        state { state.withoutConnection().copy(isValidating = false, error = error) }
      }
    }
  }
