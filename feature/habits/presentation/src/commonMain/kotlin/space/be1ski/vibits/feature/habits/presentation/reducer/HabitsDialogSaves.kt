package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.core.elm.ReducerContext
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState

/**
 * Sends [change] to the journal that the open dialog shows. The dialog, as it stands in [dialog], waits for the answer.
 * From then on no list of habits counts as unchanged: a save that failed can have been stored.
 */
internal fun ReducerContext<HabitsState, HabitsEffect, Nothing>.send(
  change: Command,
  dialog: HabitsState,
) {
  val saveId = dialog.lastSaveId + 1
  state { dialog.copy(lastSaveId = saveId, runningSaveId = saveId, dialogError = null, openedHabits = null) }
  command(HabitsEffect.Send(change, dialog.dialogOwner, saveId))
}

/** Closes whichever habit dialog is open and forgets its running save, so that a late answer touches no dialog. */
internal fun HabitsState.closeDialogs(): HabitsState =
  copy(
    dialogOwner = null,
    runningSaveId = null,
    dialogError = null,
    editorDay = null,
    editorConfig = emptyList(),
    editorSelections = emptyMap(),
    sentHabits = emptySet(),
    singleToggleDay = null,
    singleToggleHabitTag = null,
    singleToggleHabitLabel = null,
    singleToggleConfig = emptyList(),
    showConfigDialog = false,
    editingHabits = emptyList(),
    openedHabits = null,
    openedList = null,
    newestList = null,
    takenHabitIds = emptySet(),
    showDeleteConfigConfirm = false,
    showEditConfigWarning = false,
    replacedListDate = null,
  )
