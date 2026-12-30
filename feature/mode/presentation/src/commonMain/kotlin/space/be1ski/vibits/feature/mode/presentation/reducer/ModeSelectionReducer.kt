package space.be1ski.vibits.feature.mode.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Command
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Notification
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import space.be1ski.vibits.feature.mode.presentation.state.withoutConnection

val modeSelectionReducer: Reducer<ModeSelectionAction, ModeSelectionState, Command, Notification> =
  { action, state ->
    when {
      !state.accepts(action) -> ignoringReducer(action, state)
      state.isBusy || action is ModeSelectionAction.Connection -> groupReducer(action, state)
      // The user goes on without an answer to the question.
      else -> groupReducer(action, state.withoutConnection())
    }
  }

/** One check or connect step at a time: a result counts only while its work runs, and nothing else starts until then. */
private fun ModeSelectionState.accepts(action: ModeSelectionAction): Boolean =
  when (action) {
    is ModeSelectionAction.StoredCredentials,
    is ModeSelectionAction.Input,
    -> true

    is ModeSelectionAction.Validation.Succeeded,
    is ModeSelectionAction.Validation.Failed,
    is ModeSelectionAction.Keychain.Loaded,
    is ModeSelectionAction.Keychain.NotFound,
    -> isValidating

    is ModeSelectionAction.Connection.Connected,
    is ModeSelectionAction.Connection.UnsentChangesFound,
    is ModeSelectionAction.Connection.Failed,
    -> isConnecting

    is ModeSelectionAction.Connection.ConfirmDiscard,
    is ModeSelectionAction.Connection.CancelDiscard,
    -> showDiscardQuestion && !isConnecting

    is ModeSelectionAction.QuickOnline.UseStoredCredentials,
    -> showQuickOnlineDialog && !isBusy

    is ModeSelectionAction.Validation.Submit,
    is ModeSelectionAction.QuickOnline.Dismiss,
    is ModeSelectionAction.Dialog,
    is ModeSelectionAction.Keychain.Restore,
    is ModeSelectionAction.Selection,
    -> !isBusy
  }

private val ignoringReducer: Reducer<ModeSelectionAction, ModeSelectionState, Command, Notification> =
  reducer { _, _ -> }

private val groupReducer: Reducer<ModeSelectionAction, ModeSelectionState, Command, Notification> =
  { action, state ->
    when (action) {
      is ModeSelectionAction.StoredCredentials -> storedCredentialsReducer(action, state)
      is ModeSelectionAction.QuickOnline -> quickOnlineReducer(action, state)
      is ModeSelectionAction.Dialog -> dialogReducer(action, state)
      is ModeSelectionAction.Input -> inputReducer(action, state)
      is ModeSelectionAction.Validation -> validationReducer(action, state)
      is ModeSelectionAction.Connection -> connectionReducer(action, state)
      is ModeSelectionAction.Selection -> selectionReducer(action, state)
      is ModeSelectionAction.Keychain -> keychainReducer(action, state)
    }
  }
