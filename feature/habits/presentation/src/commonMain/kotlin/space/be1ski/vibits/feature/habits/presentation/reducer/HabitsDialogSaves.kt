package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.memos.domain.model.PostTags

/** The open dialog now waits for the answer with [saveId], the id its effect has to carry. */
internal fun HabitsState.withRunningSave(saveId: Int): HabitsState = copy(lastSaveId = saveId, runningSaveId = saveId, dialogError = null)

/** Closes whichever habit dialog is open and forgets its running save, so that a late answer touches no dialog. */
internal fun HabitsState.closeDialogs(): HabitsState =
  copy(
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
    editingConfigMemo = null,
    todayConfigMemo = null,
    showDeleteConfigConfirm = false,
    showEditConfigWarning = false,
  )

/** The dialogs have the ids of the journal, the memos the tags made of them: a mark under a bare id would not be read back. */
internal fun habitTagOf(id: String): HabitTag = PostTags.HABITS_PREFIX + id
