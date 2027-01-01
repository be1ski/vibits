package space.be1ski.vibits.feature.mode.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Command
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Notification
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState

internal val oldDataReducer: Reducer<ModeSelectionAction.OldData, ModeSelectionState, Command, Notification> =
  reducer { action, state ->
    when (action) {
      is ModeSelectionAction.OldData.Found -> {
        state { state.copy(hasOldData = true) }
      }

      is ModeSelectionAction.OldData.Save -> {
        state { state.copy(isSavingOldData = true, oldDataFile = null, isOldDataFailed = false) }
        command(Command.SaveOldData)
      }

      is ModeSelectionAction.OldData.Saved -> {
        state { state.copy(isSavingOldData = false, oldDataFile = action.file) }
      }

      is ModeSelectionAction.OldData.SaveFailed -> {
        state { state.copy(isSavingOldData = false, isOldDataFailed = true) }
      }
    }
  }
