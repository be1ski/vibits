package space.be1ski.vibits.feature.mode.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Command
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Notification
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import space.be1ski.vibits.feature.mode.presentation.state.withoutConnection

internal val quickOnlineReducer: Reducer<ModeSelectionAction.QuickOnline, ModeSelectionState, Command, Notification> =
  reducer { action, state ->
    when (action) {
      is ModeSelectionAction.QuickOnline.Show -> {
        state { state.copy(showQuickOnlineDialog = true, unsavedMode = null) }
      }

      is ModeSelectionAction.QuickOnline.Dismiss -> {
        state { state.withoutConnection().copy(showQuickOnlineDialog = false, isValidating = false, error = null) }
      }

      is ModeSelectionAction.QuickOnline.UseStoredCredentials -> {
        val validationId = state.validationId + 1
        state { state.copy(isValidating = true, validationId = validationId, unsavedMode = null, error = null) }
        command(Command.UseStoredCredentialsWithValidation(validationId))
      }
    }
  }
