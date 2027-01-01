package space.be1ski.vibits.feature.habits.presentation
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.ActivitySummary
import space.be1ski.vibits.feature.habits.domain.model.ActivityWeek
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import space.be1ski.vibits.feature.habits.domain.model.PrewarmResult
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.action.openDayAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.reducer.habitsReducer
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.EditableHabit
import space.be1ski.vibits.feature.habits.presentation.state.HabitsDialogError
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmOutcome
import space.be1ski.vibits.feature.habits.presentation.state.shouldStartPrewarm
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.time.Instant

class HabitsReducerTest {
  private val testDay =
    ContributionDay(
      date = LocalDate(2024, 1, 15),
      count = 1,
      totalHabits = 2,
      completionRatio = 0.5f,
      habitStatuses =
        listOf(
          HabitStatus("exercise", "Exercise", done = true),
          HabitStatus("reading", "Reading", done = false),
        ),
      day = null,
      inRange = true,
    )

  private val emptyDay =
    testDay.copy(
      count = 0,
      completionRatio = 0f,
      habitStatuses =
        listOf(
          HabitStatus("exercise", "Exercise", done = false),
          HabitStatus("reading", "Reading", done = false),
        ),
    )

  private val markedDay = testDay.copy(day = day("2024-01-15", "exercise"))

  private fun open(day: ContributionDay) = HabitsAction.Editor.OpenEditor(day, testConfig)

  private val testConfig =
    listOf(
      HabitConfig("exercise", "Exercise"),
      HabitConfig("reading", "Reading"),
    )

  private val inputsA = PrewarmInputs(memosRevision = 5, appMode = AppMode.ONLINE, today = LocalDate(2026, 11, 30))
  private val inputsB = inputsA.copy(today = LocalDate(2026, 12, 1))
  private val prewarmJournal = journal(thoughts = listOf(thought("test", "2026-11-30T08:00:00Z")))
  private val staleActivity = CachedActivity(ActivitySummary(emptyList(), 0, 0), emptyList(), null)

  private val testConfigMemo =
    Memo(
      name = "memos/config_old",
      content = "#habits/config\\n\\nexercise | #habits/exercise | #4CAF50\\nreading | #habits/reading | #2196F3",
      createTime = null,
      updateTime = null,
    )

  private val warningShown =
    HabitsState(
      showConfigDialog = true,
      showEditConfigWarning = true,
      editingHabits = testConfig.mapIndexed { index, habit -> EditableHabit.fromHabitConfig(habit, "habit_$index") },
      editingConfigMemo = testConfigMemo,
    )

  @Test
  fun `when OpenEditor then sets editor state`() =
    habitsReducer.test(HabitsState()) {
      send(open(testDay))

      assertState {
        editorDay == testDay &&
          editorConfig == testConfig &&
          editorSelections.isNotEmpty() &&
          dialogError == null
      }
      assertNoEffects()
    }

  @Test
  fun `when CloseEditor then clears editor state`() =
    habitsReducer.test(
      HabitsState(
        editorDay = testDay,
        editorConfig = testConfig,
        editorSelections = mapOf("exercise" to true),
        sentHabits = setOf("exercise"),
        lastSaveId = 1,
        runningSaveId = 1,
        dialogError = HabitsDialogError.NOT_SAVED,
      ),
    ) {
      send(HabitsAction.Editor.CloseEditor)

      assertState {
        editorDay == null &&
          editorConfig.isEmpty() &&
          editorSelections.isEmpty() &&
          sentHabits.isEmpty() &&
          !isSaving &&
          dialogError == null
      }
      assertNoEffects()
    }

  @Test
  fun `when ToggleHabit then updates selection`() =
    habitsReducer.test(HabitsState(editorDay = testDay, editorSelections = mapOf("exercise" to false))) {
      send(HabitsAction.Editor.ToggleHabit("exercise", true))

      assertState { editorSelections["exercise"] == true }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditor with no selection and no existing memo then shows error`() =
    habitsReducer.test(HabitsState()) {
      send(open(emptyDay))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { dialogError == HabitsDialogError.NOTHING_SELECTED && isEditorOpen }
      assertNoEffects()
    }

  @Test
  fun `when the last mark is unchecked then Save sends it at once`() =
    habitsReducer.test(HabitsState()) {
      send(open(markedDay))
      send(HabitsAction.Editor.ToggleHabit("exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { isEditorOpen && isSaving }
      assertCommands(saveOfExercise(false, saveId = 1))
    }

  @Test
  fun `when the editor was closed before the save answered then no error shows`() =
    habitsReducer.test(HabitsState(lastSaveId = 1, runningSaveId = 1, editorDay = testDay)) {
      send(HabitsAction.Editor.CloseEditor)
      send(HabitsAction.Response.MemoOperationFailed(saveId = 1, HabitsDialogError.NOT_SAVED))

      assertState { dialogError == null && !isSaving }
      assertNoEffects()
    }

  @Test
  fun `when the save of another day fails then the open day shows no error`() =
    habitsReducer.test(HabitsState(lastSaveId = 1, runningSaveId = 1)) {
      send(open(testDay))
      send(HabitsAction.Editor.ToggleHabit("exercise", false))
      send(HabitsAction.Response.MemoOperationFailed(saveId = 1, HabitsDialogError.NOT_SAVED))

      assertState { dialogError == null && !isSaving }
      assertNoEffects()
    }

  @Test
  fun `when the day is opened again and another habit is clicked before the save fails then no error shows`() =
    habitsReducer.test(HabitsState()) {
      val opened = open(markedDay)
      send(opened)
      send(HabitsAction.Editor.ToggleHabit("exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)
      send(HabitsAction.Editor.CloseEditor)
      send(opened)
      send(HabitsAction.Editor.ToggleHabit("reading", true))
      send(HabitsAction.Response.MemoOperationFailed(saveId = 1, HabitsDialogError.NOT_SAVED))

      assertState { dialogError == null && isEditorOpen && !isSaving }
      assertNoEffects()
    }

  @Test
  fun `when a habit is clicked between Save and its answer then the click is ignored and the error shows`() =
    habitsReducer.test(HabitsState()) {
      send(open(markedDay))
      send(HabitsAction.Editor.ToggleHabit("exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)
      send(HabitsAction.Editor.ToggleHabit("exercise", true))
      send(HabitsAction.Response.MemoOperationFailed(saveId = 1, HabitsDialogError.NOT_SAVED))

      assertState { dialogError == HabitsDialogError.NOT_SAVED && editorSelections["exercise"] == false && !isSaving }
      assertNoEffects()
    }

  @Test
  fun `when a day is opened again then Save does not send the earlier clicks`() =
    habitsReducer.test(HabitsState()) {
      val opened = open(markedDay)
      send(opened)
      send(HabitsAction.Editor.ToggleHabit("exercise", false))
      send(opened)
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { !isEditorOpen && !isSaving }
      assertNoEffects()
    }

  @Test
  fun `when a habit is clicked on and off again then Save sends only the other changes`() =
    habitsReducer.test(HabitsState()) {
      send(open(markedDay))
      send(HabitsAction.Editor.ToggleHabit("reading", true))
      send(HabitsAction.Editor.ToggleHabit("reading", false))
      send(HabitsAction.Editor.ToggleHabit("exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)

      assertCommands(saveOfExercise(false, saveId = 1))
    }

  @Test
  fun `when the only habit clicked is back as it was then Save sends nothing and closes the editor`() =
    habitsReducer.test(HabitsState()) {
      send(open(markedDay))
      send(HabitsAction.Editor.ToggleHabit("reading", true))
      send(HabitsAction.Editor.ToggleHabit("reading", false))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { !isEditorOpen && !isSaving }
      assertNoEffects()
    }

  @Test
  fun `when a habit is clicked back after its save failed then the second Save sends it as it stands now`() =
    mapOf(markedDay to false, emptyDay to true).forEach { (day, firstClick) ->
      habitsReducer.test(HabitsState()) {
        send(open(day))
        listOf(firstClick, !firstClick).forEachIndexed { index, isSelected ->
          val saveId = index + 1
          send(HabitsAction.Editor.ToggleHabit("exercise", isSelected))
          send(HabitsAction.Editor.ConfirmEditor)

          assertState { isEditorOpen && isSaving && dialogError == null }
          assertCommands(saveOfExercise(isSelected, saveId))
          send(HabitsAction.Response.MemoOperationFailed(saveId, HabitsDialogError.NOT_SAVED))
        }
      }
    }

  private fun saveOfExercise(
    isSelected: Boolean,
    saveId: Int,
  ) = HabitsEffect.SaveDailyMarks(LocalDate(2024, 1, 15), mapOf("#habits/exercise" to isSelected), saveId)

  @Test
  fun `when another day is opened after a save then the habits of that save are not sent for it`() =
    habitsReducer.test(HabitsState()) {
      send(open(markedDay))
      send(HabitsAction.Editor.ToggleHabit("exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)
      send(open(markedDay.copy(date = LocalDate(2024, 1, 16))))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { !isEditorOpen }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditor with nothing changed on a day with no done mark then closes editor`() =
    habitsReducer.test(HabitsState()) {
      send(open(emptyDay.copy(day = Day(LocalDate(2024, 1, 15), listOf(Mark("exercise", done = false))))))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { !isEditorOpen }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditor with nothing selected and the memo of the day has only a header then asks for a habit`() =
    habitsReducer.test(HabitsState()) {
      val memos =
        listOf(
          Memo("memos/list", "#habits/config\n\nExercise", createTime = Instant.parse("2024-01-10T12:00:00Z")),
          Memo("memos/day", "#habits/daily 2024-01-15\n", createTime = Instant.parse("2024-01-15T12:00:00Z")),
        )
      send(assertNotNull(openDayAction(journalOf(memos), LocalDate(2024, 1, 15), TimeZone.UTC)))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { dialogError == HabitsDialogError.NOTHING_SELECTED && isEditorOpen && !isEditing }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditor on marked day opened without statuses then does not offer to delete it`() =
    habitsReducer.test(HabitsState()) {
      send(open(markedDay.copy(habitStatuses = emptyList())))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { !isEditorOpen }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditor with existing memo then sends only the changed marks`() =
    habitsReducer.test(HabitsState()) {
      send(open(markedDay))
      send(HabitsAction.Editor.ToggleHabit("reading", true))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { isSaving && isEditorOpen }
      assertCommands(
        HabitsEffect.SaveDailyMarks(LocalDate(2024, 1, 15), mapOf("#habits/reading" to true), saveId = 1),
      )
    }

  @Test
  fun `when ConfirmEditor without memo then sends the selected marks`() =
    habitsReducer.test(HabitsState()) {
      send(open(emptyDay))
      send(HabitsAction.Editor.ToggleHabit("exercise", true))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { isSaving }
      assertCommands(saveOfExercise(true, saveId = 1))
    }

  @Test
  fun `when ConfirmEditor with null editorDay then does nothing`() =
    habitsReducer.test(
      HabitsState(
        editorDay = null,
        editorConfig = testConfig,
        editorSelections = mapOf("exercise" to true),
      ),
    ) {
      send(HabitsAction.Editor.ConfirmEditor)

      assertNoEffects()
    }

  @Test
  fun `when SelectDay then updates selection state`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.Selection.SelectDay(testDay, "section-1"))

      assertState { selectedDate == testDay.date && activeSelectionId == "section-1" }
    }

  @Test
  fun `when SelectWeek then updates selected week`() =
    habitsReducer.test(HabitsState()) {
      val week = ActivityWeek(startDate = LocalDate(2024, 1, 15), days = emptyList(), weeklyCount = 0)

      send(HabitsAction.Selection.SelectWeek(week))

      assertState { selectedWeek == week }
    }

  @Test
  fun `when ClearSelection then clears all selection state`() =
    habitsReducer.test(
      HabitsState(
        selectedDate = LocalDate(2024, 1, 15),
        selectedWeek = ActivityWeek(LocalDate(2024, 1, 15), emptyList(), 0),
        activeSelectionId = "section-1",
      ),
    ) {
      send(HabitsAction.Selection.ClearSelection)

      assertState { selectedDate == null && selectedWeek == null && activeSelectionId == null }
    }

  @Test
  fun `when MemoSaved then clears editor and emits refresh`() =
    habitsReducer.test(
      HabitsState(
        lastSaveId = 1,
        runningSaveId = 1,
        editorDay = testDay,
        editorConfig = testConfig,
      ),
    ) {
      send(HabitsAction.Response.MemoSaved(saveId = 1))

      assertState { !isSaving && editorDay == null && editorConfig.isEmpty() }
      assertCommands(HabitsEffect.RefreshMemos)
    }

  @Test
  fun `when the day is saved partly then the editor stays open with the error and Save sends the same marks again`() =
    habitsReducer.test(HabitsState()) {
      send(open(markedDay))
      send(HabitsAction.Editor.ToggleHabit("exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)
      send(HabitsAction.Response.DayPartlySaved)

      assertState { isEditorOpen }
      assertCommands(HabitsEffect.RefreshMemos)

      send(HabitsAction.Response.MemoOperationFailed(saveId = 1, HabitsDialogError.NOT_SAVED))

      assertState { !isSaving && isEditorOpen && dialogError == HabitsDialogError.NOT_SAVED }

      send(HabitsAction.Editor.ConfirmEditor)

      assertCommands(saveOfExercise(false, saveId = 2))
    }

  @Test
  fun `when a day is saved partly from the matrix then refreshes without an open editor`() =
    habitsReducer.test(
      HabitsState(lastSaveId = 1, runningSaveId = 1, singleToggleDay = testDay, singleToggleHabitTag = "exercise"),
    ) {
      send(HabitsAction.Response.DayPartlySaved)

      assertState { !isEditorOpen }
      assertCommands(HabitsEffect.RefreshMemos)
    }

  @Test
  fun `when MemoUnchanged then closes dialogs and refreshes the outdated day`() =
    habitsReducer.test(
      HabitsState(
        lastSaveId = 1,
        runningSaveId = 1,
        editorDay = markedDay,
        singleToggleDay = testDay,
        singleToggleHabitTag = "exercise",
      ),
    ) {
      send(HabitsAction.Response.MemoUnchanged(saveId = 1))

      assertState { !isSaving && !isEditorOpen && !showSingleToggleConfirm }
      assertCommands(HabitsEffect.RefreshMemos)
    }

  @Test
  fun `when MemoUnchanged answers the matrix then closes its dialog without a message`() =
    habitsReducer.test(
      HabitsState(lastSaveId = 1, runningSaveId = 1, singleToggleDay = testDay, singleToggleHabitTag = "exercise"),
    ) {
      send(HabitsAction.Response.MemoUnchanged(saveId = 1))

      assertState { !isSaving && !showSingleToggleConfirm && dialogError == null }
      assertCommands(HabitsEffect.RefreshMemos)
    }

  @Test
  fun `when the running save is answered then the editor closes and the cache stays and one run follows the new revision`() {
    val key = ActivityCacheKey(ActivityRange.Week(LocalDate(2024, 1, 15)), ActivityMode.HABITS, AppMode.ONLINE)
    val saving =
      HabitsState(
        editorDay = markedDay,
        lastSaveId = 1,
        runningSaveId = 1,
        activityDataCache = mapOf(key to staleActivity),
        lastStartedPrewarm = inputsA,
        lastFinishedPrewarm = PrewarmOutcome(inputsA, failed = false),
      )
    val reloaded = inputsA.copy(memosRevision = 6)
    listOf(HabitsAction.Response.MemoSaved(saveId = 1), HabitsAction.Response.MemoUnchanged(saveId = 1)).forEach { response ->
      habitsReducer.test(saving) {
        send(response)

        assertState("$response") { !isEditorOpen && !isSaving && activityDataCache == saving.activityDataCache }
        assertState("$response") { !shouldStartPrewarm(inputsA, hasRecords = true) && shouldStartPrewarm(reloaded, hasRecords = true) }
        assertCommands(HabitsEffect.RefreshMemos)

        repeat(2) { send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmJournal, reloaded)) }

        assertEquals(
          listOf(HabitsEffect.RefreshMemos, HabitsEffect.RunPrewarmAllRanges(prewarmJournal, reloaded)),
          allEmittedCommands,
          "$response",
        )
      }
    }
  }

  @Test
  fun `when a late answer arrives then the state asks for no run of its own and the memos are loaded again`() {
    val idle = HabitsState(lastStartedPrewarm = inputsA, lastFinishedPrewarm = PrewarmOutcome(inputsA, failed = false))
    listOf(
      HabitsAction.Response.MemoSaved(saveId = 1),
      HabitsAction.Response.MemoUnchanged(saveId = 1),
      HabitsAction.Response.DayPartlySaved,
    ).forEach { response ->
      habitsReducer.test(idle) {
        send(response)

        assertState("$response") { !shouldStartPrewarm(inputsA, hasRecords = true) }
        assertCommands(HabitsEffect.RefreshMemos)
      }
    }
  }

  @Test
  fun `when an earlier save answers while the next one runs then the open dialog still waits for its own answer`() {
    val saving = HabitsState(lastSaveId = 2, runningSaveId = 2, editorDay = emptyDay)
    mapOf(
      HabitsAction.Response.MemoSaved(saveId = 1) to listOf(HabitsEffect.RefreshMemos),
      HabitsAction.Response.MemoUnchanged(saveId = 1) to listOf(HabitsEffect.RefreshMemos),
      HabitsAction.Response.DayPartlySaved to listOf(HabitsEffect.RefreshMemos),
      HabitsAction.Response.MemoOperationFailed(saveId = 1, HabitsDialogError.NOT_SAVED) to emptyList(),
    ).forEach { (answer, effects) ->
      habitsReducer.test(saving) {
        send(answer)

        assertState(saving)
        assertCommands(effects)
      }
    }
  }

  @Test
  fun `when MemoOperationFailed then sets error and stops loading`() =
    habitsReducer.test(HabitsState(lastSaveId = 1, runningSaveId = 1)) {
      send(HabitsAction.Response.MemoOperationFailed(saveId = 1, HabitsDialogError.NOT_SAVED))

      assertState { !isSaving && dialogError == HabitsDialogError.NOT_SAVED }
      assertNoEffects()
    }

  @Test
  fun `when OpenConfigDialog then shows dialog with editable habits`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.Config.OpenConfigDialog(testConfig, todayConfigMemo = null))

      assertState { showConfigDialog && editingHabits.size == 2 && editingHabits.first().label == "Exercise" }
      assertNoEffects()
    }

  @Test
  fun `when CloseConfigDialog then hides dialog and clears habits`() =
    habitsReducer.test(
      HabitsState(
        showConfigDialog = true,
        editingHabits = listOf(EditableHabit("1", "test", "Test", HabitColor(0xFF0000L))),
      ),
    ) {
      send(HabitsAction.Config.CloseConfigDialog)

      assertState { !showConfigDialog && editingHabits.isEmpty() }
      assertNoEffects()
    }

  @Test
  fun `when AddHabit then adds new empty habit`() =
    habitsReducer.test(HabitsState(showConfigDialog = true, editingHabits = emptyList())) {
      send(HabitsAction.Config.AddHabit)

      assertState { editingHabits.size == 1 && editingHabits.first().label == "" }
      assertNoEffects()
    }

  @Test
  fun `when UpdateHabitLabel then updates label only`() =
    habitsReducer.test(
      HabitsState(showConfigDialog = true, editingHabits = listOf(EditableHabit("habit_1", null, "", HabitColor(0xFF0000L)))),
    ) {
      send(HabitsAction.Config.UpdateHabitLabel("habit_1", "Morning Run"))

      assertState {
        editingHabits.first().label == "Morning Run" &&
          editingHabits.first().tag == null
      }
      assertNoEffects()
    }

  @Test
  fun `when toHabitConfig without a tag then generates tag from label`() {
    val editable = EditableHabit("habit_1", null, "Morning Run", HabitColor(0xFF0000L))
    val config = editable.toHabitConfig()

    assertEquals("Morning_Run", config.tag)
    assertEquals("Morning Run", config.label)
  }

  @Test
  fun `when toHabitConfig with existing tag then keeps the tag`() {
    val editable = EditableHabit("habit_1", "custom", "Morning Run", HabitColor(0xFF0000L))
    val config = editable.toHabitConfig()

    assertEquals("custom", config.tag)
    assertEquals("Morning Run", config.label)
  }

  @Test
  fun `when toHabitConfig with cyrillic label then generates correct tag`() {
    val editable = EditableHabit("habit_1", null, "фывфывфывфыв", HabitColor(0xFF0000L))
    val config = editable.toHabitConfig()

    assertEquals("фывфывфывфыв", config.tag)
    assertEquals("фывфывфывфыв", config.label)
  }

  @Test
  fun `when UpdateHabitLabel for non-matching id then keeps other habits unchanged`() =
    habitsReducer.test(
      HabitsState(
        showConfigDialog = true,
        editingHabits =
          listOf(
            EditableHabit("habit_1", "a", "A", HabitColor(0xFF0000L)),
            EditableHabit("habit_2", "b", "B", HabitColor(0x00FF00L)),
          ),
      ),
    ) {
      send(HabitsAction.Config.UpdateHabitLabel("habit_1", "Updated A"))

      assertState {
        editingHabits[0].label == "Updated A" &&
          editingHabits[1].label == "B" &&
          editingHabits[1].tag == "b"
      }
    }

  @Test
  fun `when UpdateHabitColor then updates color`() =
    habitsReducer.test(
      HabitsState(showConfigDialog = true, editingHabits = listOf(EditableHabit("habit_1", "test", "Test", HabitColor(0xFF0000L)))),
    ) {
      send(HabitsAction.Config.UpdateHabitColor("habit_1", HabitColor(0x00FF00L)))

      assertState { editingHabits.first().color == HabitColor(0x00FF00L) }
      assertNoEffects()
    }

  @Test
  fun `when UpdateHabitColor for non-matching id then keeps other habits unchanged`() =
    habitsReducer.test(
      HabitsState(
        showConfigDialog = true,
        editingHabits =
          listOf(
            EditableHabit("habit_1", "a", "A", HabitColor(0xFF0000L)),
            EditableHabit("habit_2", "b", "B", HabitColor(0x00FF00L)),
          ),
      ),
    ) {
      send(HabitsAction.Config.UpdateHabitColor("habit_1", HabitColor(0xFFFFFFFL)))

      assertState {
        editingHabits[0].color == HabitColor(0xFFFFFFFL) &&
          editingHabits[1].color == HabitColor(0x00FF00L)
      }
    }

  @Test
  fun `when DeleteHabit then removes habit from list`() =
    habitsReducer.test(
      HabitsState(
        showConfigDialog = true,
        editingHabits =
          listOf(
            EditableHabit("habit_1", "a", "A", HabitColor(0xFF0000L)),
            EditableHabit("habit_2", "b", "B", HabitColor(0x00FF00L)),
          ),
      ),
    ) {
      send(HabitsAction.Config.DeleteHabit("habit_1"))

      assertState { editingHabits.size == 1 && editingHabits.first().id == "habit_2" }
      assertNoEffects()
    }

  @Test
  fun `when SaveConfigDialog then emits SaveConfig with config content`() =
    habitsReducer.test(
      HabitsState(
        showConfigDialog = true,
        editingHabits = listOf(EditableHabit("habit_1", "exercise", "Exercise", HabitColor(0xFF0000L))),
      ),
    ) {
      send(HabitsAction.Config.SaveConfigDialog)

      assertState { isSaving }
      assertHasCommand<HabitsEffect.SaveConfig>()
    }

  @Test
  fun `when the settings opened with a memo of today then every save carries it until one succeeds`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.Config.OpenConfigDialog(testConfig, todayConfigMemo = testConfigMemo))
      assertState { showConfigDialog && editingConfigMemo == null }

      send(HabitsAction.Config.AddHabit)
      send(HabitsAction.Config.UpdateHabitLabel(state.editingHabits.last().id, "Water"))
      send(HabitsAction.Config.SaveConfigDialog)
      assertEquals(testConfigMemo, assertHasCommand<HabitsEffect.SaveConfig>().openedMemo)

      send(HabitsAction.Response.MemoOperationFailed(saveId = 1, HabitsDialogError.NOT_SAVED))
      send(HabitsAction.Config.SaveConfigDialog)
      assertEquals(testConfigMemo, assertHasCommand<HabitsEffect.SaveConfig>().openedMemo)

      send(HabitsAction.Response.MemoSaved(saveId = 2))
      assertState { !showConfigDialog && todayConfigMemo == null }
    }

  @Test
  fun `when the settings opened without a memo of today then the save carries none`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.Config.OpenConfigDialog(testConfig, todayConfigMemo = testConfigMemo))
      send(HabitsAction.Config.CloseConfigDialog)
      assertState(HabitsState())

      send(HabitsAction.Config.OpenConfigDialog(testConfig, todayConfigMemo = null))
      send(HabitsAction.Config.DeleteHabit("habit_0"))
      send(HabitsAction.Config.SaveConfigDialog)

      assertEquals(null, assertHasCommand<HabitsEffect.SaveConfig>().openedMemo)
    }

  @Test
  fun `when SaveConfigDialog with blank habits then filters them out`() =
    habitsReducer.test(
      HabitsState(
        showConfigDialog = true,
        editingHabits =
          listOf(
            EditableHabit("habit_1", "exercise", "Exercise", HabitColor(0xFF0000L)),
            EditableHabit("habit_2", null, "", HabitColor(0x00FF00L)),
            EditableHabit("habit_3", "reading", "Reading", HabitColor(0x0000FFL)),
          ),
      ),
    ) {
      send(HabitsAction.Config.SaveConfigDialog)

      val effect = assertHasCommand<HabitsEffect.SaveConfig>()
      assertEquals(true, effect.content.contains("Exercise"))
      assertEquals(true, effect.content.contains("Reading"))
      assertEquals(false, effect.content.contains("habit_2"))
    }

  @Test
  fun `when RequestSingleHabitToggle then sets single toggle state`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.SingleToggle.RequestSingleHabitToggle(testDay, "exercise", "Exercise", testConfig))

      assertState {
        singleToggleDay == testDay &&
          singleToggleHabitTag == "exercise" &&
          singleToggleHabitLabel == "Exercise" &&
          singleToggleConfig == testConfig
      }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmSingleHabitToggle on a done habit then sends not done`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.SingleToggle.RequestSingleHabitToggle(markedDay, "exercise", "Exercise", testConfig))
      send(HabitsAction.SingleToggle.ConfirmSingleHabitToggle)

      assertState { isSaving }
      assertCommands(saveOfExercise(false, saveId = 1))
    }

  @Test
  fun `when ConfirmSingleHabitToggle on a habit that is not done then sends done`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.SingleToggle.RequestSingleHabitToggle(emptyDay, "reading", "Reading", testConfig))
      send(HabitsAction.SingleToggle.ConfirmSingleHabitToggle)

      assertState { isSaving }
      assertCommands(
        HabitsEffect.SaveDailyMarks(LocalDate(2024, 1, 15), mapOf("#habits/reading" to true), saveId = 1),
      )
    }

  @Test
  fun `when ConfirmSingleHabitToggle with null day then does nothing`() =
    habitsReducer.test(
      HabitsState(
        singleToggleDay = null,
        singleToggleHabitTag = "ex",
        singleToggleConfig = testConfig,
      ),
    ) {
      send(HabitsAction.SingleToggle.ConfirmSingleHabitToggle)

      assertNoEffects()
    }

  @Test
  fun `when ConfirmSingleHabitToggle with null habit tag then does nothing`() =
    habitsReducer.test(
      HabitsState(
        singleToggleDay = testDay,
        singleToggleHabitTag = null,
        singleToggleConfig = testConfig,
      ),
    ) {
      send(HabitsAction.SingleToggle.ConfirmSingleHabitToggle)

      assertNoEffects()
    }

  @Test
  fun `when CancelSingleHabitToggle then clears single toggle state`() =
    habitsReducer.test(
      HabitsState(
        singleToggleDay = testDay,
        singleToggleHabitTag = "exercise",
        singleToggleHabitLabel = "Exercise",
        singleToggleConfig = testConfig,
      ),
    ) {
      send(HabitsAction.SingleToggle.CancelSingleHabitToggle)

      assertState {
        singleToggleDay == null &&
          singleToggleHabitTag == null &&
          singleToggleHabitLabel == null &&
          singleToggleConfig.isEmpty()
      }
      assertNoEffects()
    }

  @Test
  fun `when OpenConfigDialog with existing memo then opens dialog for editing`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.Config.OpenConfigDialog(testConfig, todayConfigMemo = null, existingMemo = testConfigMemo))

      assertState {
        showConfigDialog &&
          editingHabits.size == 2 &&
          editingConfigMemo == testConfigMemo &&
          !showEditConfigWarning
      }
      assertNoEffects()
    }

  @Test
  fun `when OpenConfigDialog without existing memo then opens dialog for new config`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.Config.OpenConfigDialog(testConfig, todayConfigMemo = null, existingMemo = null))

      assertState {
        showConfigDialog &&
          editingHabits.size == 2 &&
          editingConfigMemo == null &&
          !showEditConfigWarning
      }
      assertNoEffects()
    }

  @Test
  fun `when SaveConfigDialog with existing memo then shows warning`() =
    habitsReducer.test(
      HabitsState(
        showConfigDialog = true,
        editingHabits =
          listOf(
            EditableHabit("1", "exercise", "Exercise", HabitColor(0xFF4CAF50L)),
            EditableHabit("2", "reading", "Reading", HabitColor(0xFF2196F3L)),
          ),
        editingConfigMemo = testConfigMemo,
      ),
    ) {
      send(HabitsAction.Config.SaveConfigDialog)

      assertState {
        showEditConfigWarning &&
          showConfigDialog &&
          editingHabits.size == 2
      }
      assertNoEffects()
    }

  @Test
  fun `when SaveConfigDialog without existing memo then saves config with dedup`() =
    habitsReducer.test(
      HabitsState(
        showConfigDialog = true,
        editingHabits =
          listOf(
            EditableHabit("1", "exercise", "Exercise", HabitColor(0xFF4CAF50L)),
          ),
        editingConfigMemo = null,
      ),
    ) {
      send(HabitsAction.Config.SaveConfigDialog)

      assertState { isSaving }
      assertHasCommand<HabitsEffect.SaveConfig>()
    }

  @Test
  fun `when DismissEditConfigWarning then only the warning closes`() =
    habitsReducer.test(warningShown) {
      send(HabitsAction.ConfigWarning.DismissEditConfigWarning)

      assertState(warningShown.copy(showEditConfigWarning = false))
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditExistingConfig then updates existing config and the list stays until the answer`() =
    habitsReducer.test(warningShown) {
      send(HabitsAction.ConfigWarning.ConfirmEditExistingConfig)

      assertState { !showEditConfigWarning && isSaving && showConfigDialog && editingHabits == warningShown.editingHabits }
      val effect = assertHasCommand<HabitsEffect.UpdateMemo>()
      assertEquals(testConfigMemo, effect.openedMemo)
    }

  @Test
  fun `when ConfirmEditExistingConfig without an opened memo then does nothing`() =
    habitsReducer.test(warningShown.copy(editingConfigMemo = null)) {
      send(HabitsAction.ConfigWarning.ConfirmEditExistingConfig)

      assertState { !isSaving }
      assertNoEffects()
    }

  @Test
  fun `when CreateNewConfigInstead then creates new config and the list stays until the answer`() =
    habitsReducer.test(warningShown) {
      send(HabitsAction.ConfigWarning.CreateNewConfigInstead)

      assertState { !showEditConfigWarning && isSaving && showConfigDialog && editingHabits == warningShown.editingHabits }
      assertHasCommand<HabitsEffect.CreateMemo>()
    }

  @Test
  fun `when RequestDeleteConfig then shows delete confirm`() =
    habitsReducer.test(HabitsState(showConfigDialog = true)) {
      send(HabitsAction.ConfigDelete.RequestDeleteConfig)

      assertState { showDeleteConfigConfirm }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmDeleteConfig then emits DeleteMemo effect and the list stays until the answer`() =
    habitsReducer.test(
      HabitsState(
        showConfigDialog = true,
        editingHabits = warningShown.editingHabits,
        editingConfigMemo = testConfigMemo,
        showDeleteConfigConfirm = true,
      ),
    ) {
      send(HabitsAction.ConfigDelete.ConfirmDeleteConfig)

      assertState {
        !showDeleteConfigConfirm &&
          showConfigDialog &&
          editingHabits == warningShown.editingHabits &&
          isSaving
      }
      val effect = assertHasCommand<HabitsEffect.DeleteMemo>()
      assertEquals(testConfigMemo, effect.memo)
    }

  @Test
  fun `when ConfirmDeleteConfig with null editingConfigMemo then does nothing`() =
    habitsReducer.test(
      HabitsState(
        editingConfigMemo = null,
        showDeleteConfigConfirm = true,
      ),
    ) {
      send(HabitsAction.ConfigDelete.ConfirmDeleteConfig)

      assertState { !isSaving }
      assertNoEffects()
    }

  @Test
  fun `when CancelDeleteConfig then hides delete confirm`() =
    habitsReducer.test(HabitsState(showDeleteConfigConfirm = true)) {
      send(HabitsAction.ConfigDelete.CancelDeleteConfig)

      assertState { !showDeleteConfigConfirm }
      assertNoEffects()
    }

  @Test
  fun `when RequestPrewarmAllRanges while idle then the prewarm starts with these inputs`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmJournal, inputsA))

      assertState { lastStartedPrewarm == inputsA && isInitialLoading }
      assertCommands(HabitsEffect.RunPrewarmAllRanges(prewarmJournal, inputsA))
    }

  @Test
  fun `when a prewarm starts then the previous outcome is cleared`() =
    listOf(true, false).forEach { failed ->
      habitsReducer.test(HabitsState(lastStartedPrewarm = inputsA, lastFinishedPrewarm = PrewarmOutcome(inputsA, failed))) {
        send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmJournal, inputsB))

        assertState { lastFinishedPrewarm == null && isInitialLoading }
        assertCommands(HabitsEffect.RunPrewarmAllRanges(prewarmJournal, inputsB))
      }
    }

  @Test
  fun `when a request arrives during a prewarm then it is dropped`() {
    val running = HabitsState(isInitialLoading = true, lastStartedPrewarm = inputsA)
    habitsReducer.test(running) {
      send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmJournal, inputsB))

      assertState(running)
      assertNoEffects()
    }
  }

  @Test
  fun `when a late duplicate arrives in idle then it is dropped`() =
    listOf(true, false).forEach { failed ->
      val finished = HabitsState(lastStartedPrewarm = inputsA, lastFinishedPrewarm = PrewarmOutcome(inputsA, failed))
      habitsReducer.test(finished) {
        send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmJournal, inputsA))

        assertState(finished)
        assertNoEffects()
      }
    }

  @Test
  fun `when PrewarmSucceeded then it replaces every key of its app mode`() {
    val week23 = ActivityRange.Week(LocalDate(2026, 11, 23))
    val week30 = ActivityRange.Week(LocalDate(2026, 11, 30))
    val fresh = ActivitySummary(weeks = emptyList(), maxDaily = 3, maxWeekly = 7)
    habitsReducer.test(
      HabitsState(
        isInitialLoading = true,
        lastStartedPrewarm = inputsA,
        activityDataCache =
          mapOf(
            ActivityCacheKey(week23, ActivityMode.HABITS, AppMode.ONLINE) to staleActivity,
            ActivityCacheKey(week23, ActivityMode.HABITS, AppMode.DEMO) to staleActivity,
          ),
      ),
    ) {
      send(
        HabitsAction.Cache.PrewarmSucceeded(
          inputsA,
          listOf(PrewarmResult(week30, ActivityMode.HABITS, AppMode.ONLINE, fresh, emptyList(), null)),
        ),
      )

      assertEquals(
        mapOf(
          ActivityCacheKey(week23, ActivityMode.HABITS, AppMode.DEMO) to staleActivity,
          ActivityCacheKey(week30, ActivityMode.HABITS, AppMode.ONLINE) to CachedActivity(fresh, emptyList(), null),
        ),
        state.activityDataCache,
      )
      assertEquals(PrewarmOutcome(inputsA, failed = false), state.lastFinishedPrewarm)
      assertEquals(5, state.lastSucceededPrewarmRevision)
      assertFalse(state.isInitialLoading)
      assertNoEffects()
    }
  }

  @Test
  fun `when PrewarmFailed then the cache stays and the failure is recorded`() {
    val cache =
      mapOf(ActivityCacheKey(ActivityRange.Week(LocalDate(2026, 11, 23)), ActivityMode.HABITS, AppMode.ONLINE) to staleActivity)
    habitsReducer.test(
      HabitsState(
        isInitialLoading = true,
        lastStartedPrewarm = inputsA,
        activityDataCache = cache,
        lastSucceededPrewarmRevision = 4,
      ),
    ) {
      send(HabitsAction.Cache.PrewarmFailed(inputsA))

      assertEquals(cache, state.activityDataCache)
      assertEquals(PrewarmOutcome(inputsA, failed = true), state.lastFinishedPrewarm)
      assertEquals(4, state.lastSucceededPrewarmRevision)
      assertFalse(state.isInitialLoading)
      assertNoEffects()
    }
  }

  @Test
  fun `when the cache is invalidated then the outcome is cleared`() =
    habitsReducer.test(
      HabitsState(
        activityDataCache =
          mapOf(ActivityCacheKey(ActivityRange.Week(LocalDate(2024, 1, 1)), ActivityMode.HABITS, AppMode.ONLINE) to staleActivity),
        lastStartedPrewarm = inputsA,
        lastFinishedPrewarm = PrewarmOutcome(inputsA, failed = true),
      ),
    ) {
      send(HabitsAction.Cache.InvalidateAllCache)

      assertState { lastFinishedPrewarm == null && activityDataCache.isEmpty() }
      assertNoEffects()
    }

  @Test
  fun `when the cache is invalidated then a request with the inputs of the last run is accepted again`() =
    habitsReducer.test(HabitsState(lastStartedPrewarm = inputsA, lastFinishedPrewarm = PrewarmOutcome(inputsA, failed = false))) {
      send(HabitsAction.Cache.InvalidateAllCache)
      send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmJournal, inputsA))

      assertState { lastStartedPrewarm == inputsA && isInitialLoading }
      assertCommands(HabitsEffect.RunPrewarmAllRanges(prewarmJournal, inputsA))
    }

  @Test
  fun `when the cache is invalidated during a prewarm then the same inputs run again after it`() =
    habitsReducer.test(HabitsState(isInitialLoading = true, lastStartedPrewarm = inputsA)) {
      send(HabitsAction.Cache.InvalidateAllCache)
      send(HabitsAction.Cache.PrewarmSucceeded(inputsA, emptyList()))
      send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmJournal, inputsA))

      assertCommands(HabitsEffect.RunPrewarmAllRanges(prewarmJournal, inputsA))
    }
}
