package space.be1ski.vibits.feature.mode.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Command
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Notification
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import space.be1ski.vibits.feature.mode.presentation.state.withCredentialsDialogClosed
import space.be1ski.vibits.feature.mode.presentation.state.withoutConnection

internal val dialogReducer: Reducer<ModeSelectionAction.Dialog, ModeSelectionState, Command, Notification> =
  reducer { action, state ->
    when (action) {
      is ModeSelectionAction.Dialog.Show -> {
        state { state.copy(showCredentialsDialog = true, unsavedMode = null, error = null) }
      }

      is ModeSelectionAction.Dialog.Dismiss -> {
        state { state.withoutConnection().withCredentialsDialogClosed().copy(isValidating = false) }
      }
    }
  }
