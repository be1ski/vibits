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
      state.isBusy || action is ModeSelectionAction.Connection || action is ModeSelectionAction.OldData -> groupReducer(action, state)
      // The user goes on without an answer to the question.
      else -> groupReducer(action, state.withoutConnection())
    }
  }

/**
 * One check, connect step or save at a time: a result counts only while its work runs, and nothing else starts until then.
 * A check can be cancelled. Its request may go on in the background, but only the newest check can bring a result.
 */
private fun ModeSelectionState.accepts(action: ModeSelectionAction): Boolean =
  when (action) {
    is ModeSelectionAction.QuickOnline.Show,
    is ModeSelectionAction.Input,
    -> true

    is ModeSelectionAction.Validation.Succeeded -> waitsFor(action.validationId)

    is ModeSelectionAction.Validation.Failed -> waitsFor(action.validationId)

    is ModeSelectionAction.Connection.Connected,
    is ModeSelectionAction.Connection.OtherDataFound,
    is ModeSelectionAction.Connection.Failed,
    -> isConnecting

    is ModeSelectionAction.Connection.ConfirmDiscard,
    is ModeSelectionAction.Connection.CancelDiscard,
    -> unsentToDrop != null && !isConnecting

    is ModeSelectionAction.QuickOnline.UseStoredCredentials,
    -> showQuickOnlineDialog && !isBusy

    is ModeSelectionAction.QuickOnline.Dismiss,
    is ModeSelectionAction.Dialog.Dismiss,
    -> !isConnecting

    is ModeSelectionAction.Selection.Saved,
    is ModeSelectionAction.Selection.SaveFailed,
    -> isSavingMode

    is ModeSelectionAction.Validation.Submit,
    is ModeSelectionAction.Dialog.Show,
    is ModeSelectionAction.Selection.SelectMode,
    -> !isBusy

    is ModeSelectionAction.OldData -> acceptsOldData(action)
  }

private fun ModeSelectionState.waitsFor(check: Int): Boolean = isValidating && check == validationId

private fun ModeSelectionState.acceptsOldData(action: ModeSelectionAction.OldData): Boolean =
  when (action) {
    is ModeSelectionAction.OldData.Found -> true

    is ModeSelectionAction.OldData.Save -> hasOldData && !isBusy

    is ModeSelectionAction.OldData.Saved,
    is ModeSelectionAction.OldData.SaveFailed,
    -> isSavingOldData
  }

private val ignoringReducer: Reducer<ModeSelectionAction, ModeSelectionState, Command, Notification> =
  reducer { _, _ -> }

private val groupReducer: Reducer<ModeSelectionAction, ModeSelectionState, Command, Notification> =
  { action, state ->
    when (action) {
      is ModeSelectionAction.QuickOnline -> quickOnlineReducer(action, state)
      is ModeSelectionAction.Dialog -> dialogReducer(action, state)
      is ModeSelectionAction.Input -> inputReducer(action, state)
      is ModeSelectionAction.Validation -> validationReducer(action, state)
      is ModeSelectionAction.Connection -> connectionReducer(action, state)
      is ModeSelectionAction.Selection -> selectionReducer(action, state)
      is ModeSelectionAction.OldData -> oldDataReducer(action, state)
    }
  }
