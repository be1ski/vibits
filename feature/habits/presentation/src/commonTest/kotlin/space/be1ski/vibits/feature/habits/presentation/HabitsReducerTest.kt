package space.be1ski.vibits.feature.habits.presentation

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.platform.mode.AppMode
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
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull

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

  private fun open(day: ContributionDay) = HabitsAction.Editor.OpenEditor(day, testConfig, owner = "offline")

  private val testConfig =
    listOf(
      HabitConfig("exercise", "Exercise"),
      HabitConfig("reading", "Reading"),
    )

  private val inputsA = PrewarmInputs(memosRevision = 5, appMode = AppMode.ONLINE, today = LocalDate(2026, 11, 30))
  private val inputsB = inputsA.copy(today = LocalDate(2026, 12, 1))
  private val prewarmJournal = journal(thoughts = listOf(thought("test", "2026-11-30T08:00:00Z")))
  private val staleActivity = CachedActivity(ActivitySummary(emptyList(), 0, 0), emptyList(), null)

  private val reducer = habitsReducer(newId = { "new id" }, clock = clockAt("2027-01-05T08:00:00Z"))
  private val testList = habitList("2026-12-28T08:00:00Z", "exercise" to "Exercise", "reading" to "Reading")
  private val testListJournal = journal(lists = listOf(testList))
  private val editedHabits = listOf(Habit("exercise", "Exercise", "#4CAF50"), Habit("reading", "Reading", "#4CAF50"))

  private val warningShown =
    HabitsState(
      showConfigDialog = true,
      showEditConfigWarning = true,
      editingHabits = testConfig.mapIndexed { index, habit -> EditableHabit("habit_$index", habit.tag, habit.label, habit.color) },
      openedList = testList,
      newestList = testList,
    )

  @Test
  fun `when OpenEditor then sets editor state`() =
    reducer.test(HabitsState()) {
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
    reducer.test(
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
    reducer.test(HabitsState(editorDay = testDay, editorSelections = mapOf("exercise" to false))) {
      send(HabitsAction.Editor.ToggleHabit("exercise", true))

      assertState { editorSelections["exercise"] == true }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditor with no selection and no existing memo then shows error`() =
    reducer.test(HabitsState()) {
      send(open(emptyDay))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { dialogError == HabitsDialogError.NOTHING_SELECTED && isEditorOpen }
      assertNoEffects()
    }

  @Test
  fun `when the last mark is unchecked then Save sends it at once`() =
    reducer.test(HabitsState()) {
      send(open(markedDay))
      send(HabitsAction.Editor.ToggleHabit("exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { isEditorOpen && isSaving }
      assertCommands(saveOfExercise(false, saveId = 1))
    }

  @Test
  fun `when the editor was closed before the save answered then no error shows`() =
    reducer.test(HabitsState(lastSaveId = 1, runningSaveId = 1, editorDay = testDay)) {
      send(HabitsAction.Editor.CloseEditor)
      send(HabitsAction.Response.NotSaved(saveId = 1, HabitsDialogError.NOT_SAVED))

      assertState { dialogError == null && !isSaving }
      assertNoEffects()
    }

  @Test
  fun `when the save of another day fails then the open day shows no error`() =
    reducer.test(HabitsState(lastSaveId = 1, runningSaveId = 1)) {
      send(open(testDay))
      send(HabitsAction.Editor.ToggleHabit("exercise", false))
      send(HabitsAction.Response.NotSaved(saveId = 1, HabitsDialogError.NOT_SAVED))

      assertState { dialogError == null && !isSaving }
      assertNoEffects()
    }

  @Test
  fun `when the day is opened again and another habit is clicked before the save fails then no error shows`() =
    reducer.test(HabitsState()) {
      val opened = open(markedDay)
      send(opened)
      send(HabitsAction.Editor.ToggleHabit("exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)
      send(HabitsAction.Editor.CloseEditor)
      send(opened)
      send(HabitsAction.Editor.ToggleHabit("reading", true))
      send(HabitsAction.Response.NotSaved(saveId = 1, HabitsDialogError.NOT_SAVED))

      assertState { dialogError == null && isEditorOpen && !isSaving }
      assertNoEffects()
    }

  @Test
  fun `when a habit is clicked between Save and its answer then the click is ignored and the error shows`() =
    reducer.test(HabitsState()) {
      send(open(markedDay))
      send(HabitsAction.Editor.ToggleHabit("exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)
      send(HabitsAction.Editor.ToggleHabit("exercise", true))
      send(HabitsAction.Response.NotSaved(saveId = 1, HabitsDialogError.NOT_SAVED))

      assertState { dialogError == HabitsDialogError.NOT_SAVED && editorSelections["exercise"] == false && !isSaving }
      assertNoEffects()
    }

  @Test
  fun `when a day is opened again then Save does not send the earlier clicks`() =
    reducer.test(HabitsState()) {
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
    reducer.test(HabitsState()) {
      send(open(markedDay))
      send(HabitsAction.Editor.ToggleHabit("reading", true))
      send(HabitsAction.Editor.ToggleHabit("reading", false))
      send(HabitsAction.Editor.ToggleHabit("exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)

      assertCommands(saveOfExercise(false, saveId = 1))
    }

  @Test
  fun `when the only habit clicked is back as it was then Save sends nothing and closes the editor`() =
    reducer.test(HabitsState()) {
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
      reducer.test(HabitsState()) {
        send(open(day))
        listOf(firstClick, !firstClick).forEachIndexed { index, isSelected ->
          val saveId = index + 1
          send(HabitsAction.Editor.ToggleHabit("exercise", isSelected))
          send(HabitsAction.Editor.ConfirmEditor)

          assertState { isEditorOpen && isSaving && dialogError == null }
          assertCommands(saveOfExercise(isSelected, saveId))
          send(HabitsAction.Response.NotSaved(saveId, HabitsDialogError.NOT_SAVED))
        }
      }
    }

  private fun saveOfExercise(
    isSelected: Boolean,
    saveId: Int,
  ) = HabitsEffect.Send(SetMarks("new id", LocalDate(2024, 1, 15), listOf(Mark("exercise", isSelected))), "offline", saveId)

  @Test
  fun `when another day is opened after a save then the habits of that save are not sent for it`() =
    reducer.test(HabitsState()) {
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
    reducer.test(HabitsState()) {
      send(open(emptyDay.copy(day = Day(LocalDate(2024, 1, 15), listOf(Mark("exercise", done = false))))))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { !isEditorOpen }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditor with nothing selected on a day that the journal does not have then asks for a habit`() =
    reducer.test(HabitsState()) {
      val journal = journal(lists = listOf(habitList("2024-01-10T12:00:00Z", "exercise" to "Exercise")))
      send(assertNotNull(openDayAction(journal, "offline", LocalDate(2024, 1, 15), TimeZone.UTC)))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { dialogError == HabitsDialogError.NOTHING_SELECTED && isEditorOpen && !isEditing }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditor on marked day opened without statuses then does not offer to delete it`() =
    reducer.test(HabitsState()) {
      send(open(markedDay.copy(habitStatuses = emptyList())))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { !isEditorOpen }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditor with existing memo then sends only the changed marks`() =
    reducer.test(HabitsState()) {
      send(open(markedDay))
      send(HabitsAction.Editor.ToggleHabit("reading", true))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { isSaving && isEditorOpen }
      assertCommands(
        HabitsEffect.Send(SetMarks("new id", LocalDate(2024, 1, 15), listOf(Mark("reading", done = true))), "offline", saveId = 1),
      )
    }

  @Test
  fun `when ConfirmEditor without memo then sends the selected marks`() =
    reducer.test(HabitsState()) {
      send(open(emptyDay))
      send(HabitsAction.Editor.ToggleHabit("exercise", true))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { isSaving }
      assertCommands(saveOfExercise(true, saveId = 1))
    }

  @Test
  fun `when ConfirmEditor with null editorDay then does nothing`() =
    reducer.test(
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
    reducer.test(HabitsState()) {
      send(HabitsAction.Selection.SelectDay(testDay, "section-1"))

      assertState { selectedDate == testDay.date && activeSelectionId == "section-1" }
    }

  @Test
  fun `when SelectWeek then updates selected week`() =
    reducer.test(HabitsState()) {
      val week = ActivityWeek(startDate = LocalDate(2024, 1, 15), days = emptyList(), weeklyCount = 0)

      send(HabitsAction.Selection.SelectWeek(week))

      assertState { selectedWeek == week }
    }

  @Test
  fun `when ClearSelection then clears all selection state`() =
    reducer.test(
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
  fun `when Saved then clears editor`() =
    reducer.test(
      HabitsState(
        lastSaveId = 1,
        runningSaveId = 1,
        editorDay = testDay,
        editorConfig = testConfig,
      ),
    ) {
      send(HabitsAction.Response.Saved(saveId = 1))

      assertState { !isSaving && editorDay == null && editorConfig.isEmpty() }
      assertNoEffects()
    }

  @Test
  fun `when the day is not saved then the editor stays open with the error and Save sends the same marks again`() =
    reducer.test(HabitsState()) {
      send(open(markedDay))
      send(HabitsAction.Editor.ToggleHabit("exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)
      send(HabitsAction.Response.NotSaved(saveId = 1, HabitsDialogError.NOT_SAVED))

      assertState { !isSaving && isEditorOpen && dialogError == HabitsDialogError.NOT_SAVED }
      assertNoEffects()

      send(HabitsAction.Editor.ConfirmEditor)

      assertCommands(saveOfExercise(false, saveId = 2))
    }

  @Test
  fun `when Saved answers the matrix then closes its dialog without a message`() =
    reducer.test(
      HabitsState(lastSaveId = 1, runningSaveId = 1, singleToggleDay = testDay, singleToggleHabitTag = "exercise"),
    ) {
      send(HabitsAction.Response.Saved(saveId = 1))

      assertState { !isSaving && !showSingleToggleConfirm && dialogError == null }
      assertNoEffects()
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
    reducer.test(saving) {
      send(HabitsAction.Response.Saved(saveId = 1))

      assertState { !isEditorOpen && !isSaving && activityDataCache == saving.activityDataCache }
      assertState { !shouldStartPrewarm(inputsA, hasRecords = true) && shouldStartPrewarm(reloaded, hasRecords = true) }

      repeat(2) { send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmJournal, reloaded)) }

      assertEquals(
        listOf<HabitsEffect>(HabitsEffect.RunPrewarmAllRanges(prewarmJournal, reloaded)),
        allEmittedCommands,
      )
    }
  }

  @Test
  fun `when a late answer arrives then the state asks for no run of its own`() {
    val idle = HabitsState(lastStartedPrewarm = inputsA, lastFinishedPrewarm = PrewarmOutcome(inputsA, failed = false))
    listOf(
      HabitsAction.Response.Saved(saveId = 1),
      HabitsAction.Response.NotSaved(saveId = 1, HabitsDialogError.NOT_SAVED),
    ).forEach { response ->
      reducer.test(idle) {
        send(response)

        assertState("$response") { !shouldStartPrewarm(inputsA, hasRecords = true) }
        assertNoEffects()
      }
    }
  }

  @Test
  fun `when an earlier save answers while the next one runs then the open dialog still waits for its own answer`() {
    val saving = HabitsState(lastSaveId = 2, runningSaveId = 2, editorDay = emptyDay)
    listOf(
      HabitsAction.Response.Saved(saveId = 1),
      HabitsAction.Response.NotSaved(saveId = 1, HabitsDialogError.NOT_SAVED),
    ).forEach { answer ->
      reducer.test(saving) {
        send(answer)

        assertState(saving)
        assertNoEffects()
      }
    }
  }

  @Test
  fun `when NotSaved then sets error and stops loading`() =
    reducer.test(HabitsState(lastSaveId = 1, runningSaveId = 1)) {
      send(HabitsAction.Response.NotSaved(saveId = 1, HabitsDialogError.NOT_SAVED))

      assertState { !isSaving && dialogError == HabitsDialogError.NOT_SAVED }
      assertNoEffects()
    }

  @Test
  fun `when OpenConfigDialog then shows dialog with editable habits`() =
    reducer.test(HabitsState()) {
      send(HabitsAction.Config.OpenConfigDialog(testListJournal, "offline", list = null))

      assertState { showConfigDialog && editingHabits.size == 2 && editingHabits.first().label == "Exercise" }
      assertNoEffects()
    }

  @Test
  fun `when CloseConfigDialog then hides dialog and clears habits`() =
    reducer.test(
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
    reducer.test(HabitsState(showConfigDialog = true, editingHabits = emptyList())) {
      send(HabitsAction.Config.AddHabit)

      assertState { editingHabits.size == 1 && editingHabits.first().label == "" }
      assertNoEffects()
    }

  @Test
  fun `when UpdateHabitLabel then updates label only`() =
    reducer.test(
      HabitsState(showConfigDialog = true, editingHabits = listOf(EditableHabit("habit_1", null, "", HabitColor(0xFF0000L)))),
    ) {
      send(HabitsAction.Config.UpdateHabitLabel("habit_1", "Morning Run"))

      assertState {
        editingHabits.first().label == "Morning Run" &&
          editingHabits.first().id == null
      }
      assertNoEffects()
    }

  @Test
  fun `when UpdateHabitLabel for non-matching id then keeps other habits unchanged`() =
    reducer.test(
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
          editingHabits[1].id == "b"
      }
    }

  @Test
  fun `when UpdateHabitColor then updates color`() =
    reducer.test(
      HabitsState(showConfigDialog = true, editingHabits = listOf(EditableHabit("habit_1", "test", "Test", HabitColor(0xFF0000L)))),
    ) {
      send(HabitsAction.Config.UpdateHabitColor("habit_1", HabitColor(0x00FF00L)))

      assertState { editingHabits.first().color == HabitColor(0x00FF00L) }
      assertNoEffects()
    }

  @Test
  fun `when UpdateHabitColor for non-matching id then keeps other habits unchanged`() =
    reducer.test(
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
    reducer.test(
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

      assertState { editingHabits.size == 1 && editingHabits.first().rowId == "habit_2" }
      assertNoEffects()
    }

  @Test
  fun `when SaveConfigDialog then sends the habits`() =
    reducer.test(
      HabitsState(
        showConfigDialog = true,
        editingHabits = listOf(EditableHabit("habit_1", "exercise", "Exercise", HabitColor(0xFF0000L))),
      ),
    ) {
      send(HabitsAction.Config.SaveConfigDialog)

      assertState { isSaving }
      assertEquals(listOf(Habit("exercise", "Exercise", "#FF0000")), sentList().habits)
    }

  @Test
  fun `when a save of the settings fails then the next one is made on the same list`() =
    reducer.test(HabitsState()) {
      val list = habitList("2027-01-05T08:00:00Z", "exercise" to "Exercise")
      send(HabitsAction.Config.OpenConfigDialog(journal(lists = listOf(list)), "offline", list = null))

      repeat(2) { attempt ->
        send(HabitsAction.Config.UpdateHabitLabel("habit_0", "Sport"))
        send(HabitsAction.Config.SaveConfigDialog)
        val edit = PutHabitList("new id", list.id, since = null, listOf(Habit("exercise", "Sport", "#4CAF50")), base = list.habits)
        assertCommands(HabitsEffect.Send(edit, "offline", saveId = attempt + 1))
        send(HabitsAction.Response.NotSaved(saveId = attempt + 1, HabitsDialogError.NOT_SAVED))
      }
    }

  @Test
  fun `when the settings close then nothing of them is left`() =
    reducer.test(HabitsState()) {
      send(HabitsAction.Config.OpenConfigDialog(testListJournal, "offline", testList))
      send(HabitsAction.Config.SaveConfigDialog)
      send(HabitsAction.Config.CloseConfigDialog)

      assertState(HabitsState())
    }

  @Test
  fun `when SaveConfigDialog with blank habits then filters them out`() =
    reducer.test(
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

      assertEquals(listOf("Exercise", "Reading"), sentList().habits.map { it.label })
    }

  @Test
  fun `when RequestSingleHabitToggle then sets single toggle state`() =
    reducer.test(HabitsState()) {
      send(HabitsAction.SingleToggle.RequestSingleHabitToggle(testDay, "exercise", "Exercise", testConfig, owner = "offline"))

      assertState {
        singleToggleDay == testDay &&
          singleToggleHabitTag == "exercise" &&
          singleToggleHabitLabel == "Exercise" &&
          singleToggleConfig == testConfig &&
          dialogOwner == "offline"
      }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmSingleHabitToggle on a done habit then sends not done`() =
    reducer.test(HabitsState()) {
      send(HabitsAction.SingleToggle.RequestSingleHabitToggle(markedDay, "exercise", "Exercise", testConfig, owner = "offline"))
      send(HabitsAction.SingleToggle.ConfirmSingleHabitToggle)

      assertState { isSaving }
      assertCommands(saveOfExercise(false, saveId = 1))
    }

  @Test
  fun `when ConfirmSingleHabitToggle on a habit that is not done then sends done`() =
    reducer.test(HabitsState()) {
      send(HabitsAction.SingleToggle.RequestSingleHabitToggle(emptyDay, "reading", "Reading", testConfig, owner = "offline"))
      send(HabitsAction.SingleToggle.ConfirmSingleHabitToggle)

      assertState { isSaving }
      assertCommands(
        HabitsEffect.Send(SetMarks("new id", LocalDate(2024, 1, 15), listOf(Mark("reading", done = true))), "offline", saveId = 1),
      )
    }

  @Test
  fun `when ConfirmSingleHabitToggle with null day then does nothing`() =
    reducer.test(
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
    reducer.test(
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
    reducer.test(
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
  fun `when OpenConfigDialog with a list then opens it for editing`() =
    reducer.test(HabitsState()) {
      send(HabitsAction.Config.OpenConfigDialog(testListJournal, "offline", testList))

      assertState {
        showConfigDialog &&
          editingHabits.size == 2 &&
          openedList == testList &&
          !showEditConfigWarning
      }
      assertNoEffects()
    }

  @Test
  fun `when OpenConfigDialog without a list then shows the newest one`() =
    reducer.test(HabitsState()) {
      send(HabitsAction.Config.OpenConfigDialog(testListJournal, "offline", list = null))

      assertState {
        showConfigDialog &&
          editingHabits.size == 2 &&
          openedList == null &&
          newestList == testList &&
          !showEditConfigWarning
      }
      assertNoEffects()
    }

  @Test
  fun `when SaveConfigDialog with an opened list then shows warning`() =
    reducer.test(
      HabitsState(
        showConfigDialog = true,
        editingHabits =
          listOf(
            EditableHabit("1", "exercise", "Exercise", HabitColor(0xFF4CAF50L)),
            EditableHabit("2", "reading", "Reading", HabitColor(0xFF2196F3L)),
          ),
        openedList = testList,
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
  fun `when DismissEditConfigWarning then only the warning closes`() =
    reducer.test(warningShown) {
      send(HabitsAction.ConfigWarning.DismissEditConfigWarning)

      assertState(warningShown.copy(showEditConfigWarning = false))
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditExistingConfig then edits the opened list and the dialog stays until the answer`() =
    reducer.test(warningShown) {
      send(HabitsAction.ConfigWarning.ConfirmEditExistingConfig)

      assertState { !showEditConfigWarning && isSaving && showConfigDialog && editingHabits == warningShown.editingHabits }
      assertEquals(PutHabitList("new id", testList.id, since = null, editedHabits, base = testList.habits), sentList())
    }

  @Test
  fun `when ConfirmEditExistingConfig without an opened list then does nothing`() =
    reducer.test(warningShown.copy(openedList = null)) {
      send(HabitsAction.ConfigWarning.ConfirmEditExistingConfig)

      assertState { !isSaving }
      assertNoEffects()
    }

  @Test
  fun `when CreateNewConfigInstead then makes a new list and the dialog stays until the answer`() =
    reducer.test(warningShown) {
      send(HabitsAction.ConfigWarning.CreateNewConfigInstead)

      assertState { !showEditConfigWarning && isSaving && showConfigDialog && editingHabits == warningShown.editingHabits }
      assertEquals(
        PutHabitList("new id", "new id", since = moment("2027-01-05T08:00:00Z"), editedHabits, base = testList.habits),
        sentList(),
      )
    }

  @Test
  fun `when RequestDeleteConfig then shows delete confirm`() =
    reducer.test(HabitsState(showConfigDialog = true)) {
      send(HabitsAction.ConfigDelete.RequestDeleteConfig)

      assertState { showDeleteConfigConfirm }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmDeleteConfig then deletes the opened list and the dialog stays until the answer`() =
    reducer.test(
      HabitsState(
        showConfigDialog = true,
        editingHabits = warningShown.editingHabits,
        openedList = testList,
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
      assertEquals(DeleteHabitList("new id", testList.id, base = testList.habits), assertHasCommand<HabitsEffect.Send>().command)
    }

  @Test
  fun `when ConfirmDeleteConfig without an opened list then does nothing`() =
    reducer.test(
      HabitsState(
        openedList = null,
        showDeleteConfigConfirm = true,
      ),
    ) {
      send(HabitsAction.ConfigDelete.ConfirmDeleteConfig)

      assertState { !isSaving }
      assertNoEffects()
    }

  @Test
  fun `when CancelDeleteConfig then hides delete confirm`() =
    reducer.test(HabitsState(showDeleteConfigConfirm = true)) {
      send(HabitsAction.ConfigDelete.CancelDeleteConfig)

      assertState { !showDeleteConfigConfirm }
      assertNoEffects()
    }

  @Test
  fun `when RequestPrewarmAllRanges while idle then the prewarm starts with these inputs`() =
    reducer.test(HabitsState()) {
      send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmJournal, inputsA))

      assertState { lastStartedPrewarm == inputsA && isInitialLoading }
      assertCommands(HabitsEffect.RunPrewarmAllRanges(prewarmJournal, inputsA))
    }

  @Test
  fun `when a prewarm starts then the previous outcome is cleared`() =
    listOf(true, false).forEach { failed ->
      reducer.test(HabitsState(lastStartedPrewarm = inputsA, lastFinishedPrewarm = PrewarmOutcome(inputsA, failed))) {
        send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmJournal, inputsB))

        assertState { lastFinishedPrewarm == null && isInitialLoading }
        assertCommands(HabitsEffect.RunPrewarmAllRanges(prewarmJournal, inputsB))
      }
    }

  @Test
  fun `when a request arrives during a prewarm then it is dropped`() {
    val running = HabitsState(isInitialLoading = true, lastStartedPrewarm = inputsA)
    reducer.test(running) {
      send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmJournal, inputsB))

      assertState(running)
      assertNoEffects()
    }
  }

  @Test
  fun `when a late duplicate arrives in idle then it is dropped`() =
    listOf(true, false).forEach { failed ->
      val finished = HabitsState(lastStartedPrewarm = inputsA, lastFinishedPrewarm = PrewarmOutcome(inputsA, failed))
      reducer.test(finished) {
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
    reducer.test(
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
    reducer.test(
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
    reducer.test(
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
    reducer.test(HabitsState(lastStartedPrewarm = inputsA, lastFinishedPrewarm = PrewarmOutcome(inputsA, failed = false))) {
      send(HabitsAction.Cache.InvalidateAllCache)
      send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmJournal, inputsA))

      assertState { lastStartedPrewarm == inputsA && isInitialLoading }
      assertCommands(HabitsEffect.RunPrewarmAllRanges(prewarmJournal, inputsA))
    }

  @Test
  fun `when the cache is invalidated during a prewarm then its result is dropped and the same inputs run again`() {
    val week = ActivityRange.Week(LocalDate(2026, 11, 23))
    val numbers = PrewarmResult(week, ActivityMode.HABITS, AppMode.ONLINE, ActivitySummary(emptyList(), 3, 5), emptyList(), null)
    val outcomes =
      listOf(
        HabitsAction.Cache.PrewarmSucceeded(inputsA, listOf(numbers)),
        HabitsAction.Cache.PrewarmFailed(inputsA),
      )
    outcomes.forEach { outcome ->
      reducer.test(HabitsState(isInitialLoading = true, lastStartedPrewarm = inputsA, lastSucceededPrewarmRevision = 4)) {
        send(HabitsAction.Cache.InvalidateAllCache)
        send(outcome)

        assertState("$outcome") { activityDataCache.isEmpty() && lastFinishedPrewarm == null && lastSucceededPrewarmRevision == 4 }

        send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmJournal, inputsA))

        assertCommands(HabitsEffect.RunPrewarmAllRanges(prewarmJournal, inputsA))
      }
    }
  }

  private fun HabitsTestScope.sentList(): PutHabitList = assertIs(assertHasCommand<HabitsEffect.Send>().command)
}
