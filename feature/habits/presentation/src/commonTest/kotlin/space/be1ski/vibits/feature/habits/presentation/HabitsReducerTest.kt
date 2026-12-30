package space.be1ski.vibits.feature.habits.presentation
import kotlinx.datetime.LocalDate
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
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.reducer.habitsReducer
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.DeleteConfirmation
import space.be1ski.vibits.feature.habits.presentation.state.EditableHabit
import space.be1ski.vibits.feature.habits.presentation.state.EditorError
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmOutcome
import space.be1ski.vibits.feature.habits.presentation.state.shouldStartPrewarm
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class HabitsReducerTest {
  private val testDay =
    ContributionDay(
      date = LocalDate(2024, 1, 15),
      count = 1,
      totalHabits = 2,
      completionRatio = 0.5f,
      habitStatuses =
        listOf(
          HabitStatus("#habits/exercise", "Exercise", done = true),
          HabitStatus("#habits/reading", "Reading", done = false),
        ),
      dailyMemos = emptyList(),
      inRange = true,
    )

  private val emptyDay =
    testDay.copy(
      count = 0,
      completionRatio = 0f,
      habitStatuses =
        listOf(
          HabitStatus("#habits/exercise", "Exercise", done = false),
          HabitStatus("#habits/reading", "Reading", done = false),
        ),
    )

  private fun dayWithContent(content: String) = testDay.copy(dailyMemos = listOf(Memo("memos/1", content)))

  private fun open(day: ContributionDay) = HabitsAction.Editor.OpenEditor(day, testConfig, memoToDelete = day.dailyMemos.firstOrNull())

  private val testConfig =
    listOf(
      HabitConfig("#habits/exercise", "Exercise"),
      HabitConfig("#habits/reading", "Reading"),
    )

  private val inputsA = PrewarmInputs(memosRevision = 5, appMode = AppMode.ONLINE, today = LocalDate(2026, 11, 30))
  private val inputsB = inputsA.copy(today = LocalDate(2026, 12, 1))
  private val prewarmMemos = listOf(Memo(name = "memos/1", content = "test"))
  private val staleActivity = CachedActivity(ActivitySummary(emptyList(), 0, 0), emptyList(), null)

  private val testConfigMemo =
    Memo(
      name = "memos/config_old",
      content = "#habits/config\\n\\nexercise | #habits/exercise | #4CAF50\\nreading | #habits/reading | #2196F3",
      createTime = null,
      updateTime = null,
    )

  @Test
  fun `when OpenEditor then sets editor state`() =
    habitsReducer.test(HabitsState()) {
      send(open(testDay))

      assertState {
        editorDay == testDay &&
          editorConfig == testConfig &&
          editorSelections.isNotEmpty() &&
          editorError == null
      }
      assertNoEffects()
    }

  @Test
  fun `when OpenEditor with existing memo then sets memoToDelete`() =
    habitsReducer.test(HabitsState()) {
      send(open(dayWithContent("content")))

      assertState { memoToDelete?.name == "memos/1" }
    }

  @Test
  fun `when CloseEditor then clears editor state`() =
    habitsReducer.test(
      HabitsState(
        editorDay = testDay,
        editorConfig = testConfig,
        editorSelections = mapOf("#habits/exercise" to true),
        sentHabits = setOf("#habits/exercise"),
        editorError = EditorError.OperationFailed("some error"),
        deleteConfirmation = DeleteConfirmation.NOTHING_LEFT,
      ),
    ) {
      send(HabitsAction.Editor.CloseEditor)

      assertState {
        editorDay == null &&
          editorConfig.isEmpty() &&
          editorSelections.isEmpty() &&
          sentHabits.isEmpty() &&
          editorError == null &&
          deleteConfirmation == null
      }
      assertNoEffects()
    }

  @Test
  fun `when ToggleHabit then updates selection`() =
    habitsReducer.test(HabitsState(editorSelections = mapOf("#habits/exercise" to false))) {
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", true))

      assertState { editorSelections["#habits/exercise"] == true }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditor with no selection and no existing memo then shows error`() =
    habitsReducer.test(HabitsState()) {
      send(open(emptyDay))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { editorError == EditorError.NoHabitSelected && isEditorOpen }
      assertNoEffects()
    }

  @Test
  fun `when Save needs a confirmed delete then asks and sends the same marks again with the agreement`() =
    habitsReducer.test(HabitsState()) {
      send(open(dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n")))
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { deleteConfirmation == null && isLoading }
      assertCommands(
        HabitsEffect.SaveDailyMarks(LocalDate(2024, 1, 15), mapOf("#habits/exercise" to false), isDeleteConfirmed = false),
      )

      send(HabitsAction.Response.DeleteNotConfirmed(LocalDate(2024, 1, 15), mapOf("#habits/exercise" to false)))

      assertState { deleteConfirmation == DeleteConfirmation.NOTHING_LEFT && isEditorOpen && !isLoading }
      assertNoEffects()

      send(HabitsAction.Editor.ConfirmDelete)

      assertState { deleteConfirmation == null && isEditorOpen && isLoading }
      assertCommands(
        HabitsEffect.SaveDailyMarks(LocalDate(2024, 1, 15), mapOf("#habits/exercise" to false), isDeleteConfirmed = true),
      )
    }

  @Test
  fun `when the editor was closed before the save answered then no question opens`() =
    habitsReducer.test(HabitsState(isLoading = true)) {
      send(HabitsAction.Response.DeleteNotConfirmed(LocalDate(2024, 1, 15), mapOf("#habits/exercise" to false)))

      assertState { deleteConfirmation == null && !isLoading }
      assertNoEffects()
    }

  @Test
  fun `when the save of another day answers then the open day gets no question`() =
    habitsReducer.test(HabitsState(isLoading = true)) {
      send(open(testDay))
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", false))
      send(HabitsAction.Response.DeleteNotConfirmed(LocalDate(2024, 1, 16), mapOf("#habits/exercise" to false)))

      assertState { deleteConfirmation == null && !isLoading }
      assertNoEffects()
    }

  @Test
  fun `when the day is opened again and another habit is clicked before the save answers then no question opens`() =
    habitsReducer.test(HabitsState()) {
      val opened = open(dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n"))
      send(opened)
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)
      send(HabitsAction.Editor.CloseEditor)
      send(opened)
      send(HabitsAction.Editor.ToggleHabit("#habits/reading", true))
      send(HabitsAction.Response.DeleteNotConfirmed(LocalDate(2024, 1, 15), mapOf("#habits/exercise" to false)))

      assertState { deleteConfirmation == null && isEditorOpen && !isLoading }
      assertNoEffects()
    }

  @Test
  fun `when the selection changed between Save and its answer then asks nothing and ends the loading state`() =
    habitsReducer.test(HabitsState()) {
      send(open(dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n")))
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", true))
      send(HabitsAction.Response.DeleteNotConfirmed(LocalDate(2024, 1, 15), mapOf("#habits/exercise" to false)))

      assertState { deleteConfirmation == null && isEditorOpen && !isLoading }
      assertNoEffects()
    }

  @Test
  fun `when Delete is pressed before the save of the same day answers then its question stays`() =
    habitsReducer.test(HabitsState(isLoading = true)) {
      send(open(testDay))
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", false))
      send(HabitsAction.Editor.RequestDelete)
      send(HabitsAction.Response.DeleteNotConfirmed(LocalDate(2024, 1, 15), mapOf("#habits/exercise" to false)))

      assertState { deleteConfirmation == DeleteConfirmation.DELETE_REQUESTED && !isLoading }
      assertNoEffects()
    }

  @Test
  fun `when a day is opened again then Save does not send the earlier clicks`() =
    habitsReducer.test(HabitsState()) {
      val opened = open(dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n"))
      send(opened)
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", false))
      send(opened)
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { !isEditorOpen && !isLoading }
      assertNoEffects()
    }

  @Test
  fun `when a habit is clicked on and off again then Save sends only the other changes`() =
    habitsReducer.test(HabitsState()) {
      send(open(dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n")))
      send(HabitsAction.Editor.ToggleHabit("#habits/reading", true))
      send(HabitsAction.Editor.ToggleHabit("#habits/reading", false))
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)

      assertCommands(HabitsEffect.SaveDailyMarks(LocalDate(2024, 1, 15), mapOf("#habits/exercise" to false), isDeleteConfirmed = false))
    }

  @Test
  fun `when the only habit clicked is back as it was then Save sends nothing and closes the editor`() =
    habitsReducer.test(HabitsState()) {
      send(open(dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n")))
      send(HabitsAction.Editor.ToggleHabit("#habits/reading", true))
      send(HabitsAction.Editor.ToggleHabit("#habits/reading", false))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { !isEditorOpen && !isLoading }
      assertNoEffects()
    }

  @Test
  fun `when a saved habit is clicked back before the answer then the second Save sends it as it stands now`() =
    mapOf(dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n") to false, emptyDay to true).forEach { (day, firstClick) ->
      habitsReducer.test(HabitsState()) {
        send(open(day))
        listOf(firstClick, !firstClick).forEach { isSelected ->
          send(HabitsAction.Editor.ToggleHabit("#habits/exercise", isSelected))
          send(HabitsAction.Editor.ConfirmEditor)

          assertState { isEditorOpen && isLoading && editorError == null }
          assertCommands(saveOfExercise(isSelected))
        }
      }
    }

  @Test
  fun `when the first of two saves needs a confirmed delete and the second has the mark again then nothing is asked`() =
    habitsReducer.test(HabitsState()) {
      send(open(dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n")))
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", true))
      send(HabitsAction.Editor.ConfirmEditor)
      send(HabitsAction.Response.DeleteNotConfirmed(LocalDate(2024, 1, 15), mapOf("#habits/exercise" to false)))

      assertState { deleteConfirmation == null && isEditorOpen }
      assertEquals(listOf(saveOfExercise(false), saveOfExercise(true)), allEmittedCommands)
    }

  @Test
  fun `when the delete is confirmed and the habit is set again before the answer then Save sends it`() =
    habitsReducer.test(HabitsState()) {
      send(open(dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n")))
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)
      send(HabitsAction.Response.DeleteNotConfirmed(LocalDate(2024, 1, 15), mapOf("#habits/exercise" to false)))
      send(HabitsAction.Editor.ConfirmDelete)
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", true))
      send(HabitsAction.Editor.ConfirmEditor)

      val confirmedDelete = saveOfExercise(false).copy(isDeleteConfirmed = true)
      assertEquals(listOf(saveOfExercise(false), confirmedDelete, saveOfExercise(true)), allEmittedCommands)
    }

  private fun saveOfExercise(isSelected: Boolean) =
    HabitsEffect.SaveDailyMarks(LocalDate(2024, 1, 15), mapOf("#habits/exercise" to isSelected), isDeleteConfirmed = false)

  @Test
  fun `when another day is opened after a save then the habits of that save are not sent for it`() =
    habitsReducer.test(HabitsState()) {
      val day = dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n")
      send(open(day))
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)
      send(open(day.copy(date = LocalDate(2024, 1, 16))))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { !isEditorOpen }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditor with nothing changed in memo with only a header then closes editor`() =
    habitsReducer.test(HabitsState()) {
      val day = emptyDay.copy(dailyMemos = listOf(Memo("memos/1", "#habits/daily 2024-01-15\n\n")))
      send(open(day))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { !isEditorOpen && deleteConfirmation == null }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditor on marked day opened without statuses then does not offer to delete it`() =
    habitsReducer.test(HabitsState()) {
      val day = dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n").copy(habitStatuses = emptyList())
      send(open(day))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { !isEditorOpen && deleteConfirmation == null }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditor with existing memo then sends only the changed marks`() =
    habitsReducer.test(HabitsState()) {
      send(open(dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n")))
      send(HabitsAction.Editor.ToggleHabit("#habits/reading", true))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { isLoading && isEditorOpen }
      assertCommands(HabitsEffect.SaveDailyMarks(LocalDate(2024, 1, 15), mapOf("#habits/reading" to true), isDeleteConfirmed = false))
    }

  @Test
  fun `when ConfirmEditor without memo then sends the selected marks`() =
    habitsReducer.test(HabitsState()) {
      send(open(emptyDay))
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", true))
      send(HabitsAction.Editor.ConfirmEditor)

      assertState { isLoading }
      assertCommands(HabitsEffect.SaveDailyMarks(LocalDate(2024, 1, 15), mapOf("#habits/exercise" to true), isDeleteConfirmed = false))
    }

  @Test
  fun `when ConfirmEditor with null editorDay then does nothing`() =
    habitsReducer.test(
      HabitsState(
        editorDay = null,
        editorConfig = testConfig,
        editorSelections = mapOf("#habits/exercise" to true),
      ),
    ) {
      send(HabitsAction.Editor.ConfirmEditor)

      assertNoEffects()
    }

  @Test
  fun `when RequestDelete then shows delete confirm`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.Editor.RequestDelete)

      assertState { deleteConfirmation == DeleteConfirmation.DELETE_REQUESTED }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmDelete without a shown confirmation then does nothing`() =
    habitsReducer.test(HabitsState(editorDay = testDay, memoToDelete = Memo("memos/1", "content"))) {
      send(HabitsAction.Editor.ConfirmDelete)

      assertState { !isLoading }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmDelete after Delete with the last mark unchecked then emits DeleteMemo`() =
    habitsReducer.test(HabitsState()) {
      send(open(dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n")))
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", false))
      send(HabitsAction.Editor.RequestDelete)
      send(HabitsAction.Editor.ConfirmDelete)

      assertState { isLoading }
      assertCommands(HabitsEffect.DeleteMemo(Memo("memos/1", "#habits/daily 2024-01-15\n\n#habits/exercise\n")))
    }

  @Test
  fun `when ConfirmDelete while marks are left then emits DeleteMemo`() =
    habitsReducer.test(HabitsState()) {
      send(open(dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n")))
      send(HabitsAction.Editor.RequestDelete)
      send(HabitsAction.Editor.ConfirmDelete)

      assertCommands(HabitsEffect.DeleteMemo(Memo("memos/1", "#habits/daily 2024-01-15\n\n#habits/exercise\n")))
    }

  @Test
  fun `when ConfirmDelete while text is left then emits DeleteMemo`() =
    habitsReducer.test(HabitsState()) {
      val day = dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\nknee hurts\n")
      send(open(day))
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", false))
      send(HabitsAction.Editor.RequestDelete)
      send(HabitsAction.Editor.ConfirmDelete)

      assertCommands(HabitsEffect.DeleteMemo(Memo("memos/1", "#habits/daily 2024-01-15\n\n#habits/exercise\nknee hurts\n")))
    }

  @Test
  fun `when ConfirmDelete on memo with only a header then emits DeleteMemo`() =
    habitsReducer.test(HabitsState()) {
      val day = emptyDay.copy(dailyMemos = listOf(Memo("memos/1", "#habits/daily 2024-01-15\n\n")))
      send(open(day))
      send(HabitsAction.Editor.RequestDelete)
      send(HabitsAction.Editor.ConfirmDelete)

      assertCommands(HabitsEffect.DeleteMemo(Memo("memos/1", "#habits/daily 2024-01-15\n\n")))
    }

  @Test
  fun `when ConfirmDelete with null memoToDelete then does nothing`() =
    habitsReducer.test(HabitsState(editorDay = testDay, deleteConfirmation = DeleteConfirmation.DELETE_REQUESTED)) {
      send(HabitsAction.Editor.ConfirmDelete)

      assertState { !isLoading }
      assertNoEffects()
    }

  @Test
  fun `when CancelDelete then hides delete confirm`() =
    habitsReducer.test(HabitsState(deleteConfirmation = DeleteConfirmation.NOTHING_LEFT)) {
      send(HabitsAction.Editor.CancelDelete)

      assertState { deleteConfirmation == null }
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
  fun `when MemoCreated then clears editor and emits refresh`() =
    habitsReducer.test(
      HabitsState(
        isLoading = true,
        editorDay = testDay,
        editorConfig = testConfig,
      ),
    ) {
      send(HabitsAction.Response.MemoCreated(Memo(name = "memos/1")))

      assertState { !isLoading && editorDay == null && editorConfig.isEmpty() }
      assertCommands(HabitsEffect.RefreshMemos)
    }

  @Test
  fun `when MemoUpdated then clears editor and emits refresh`() =
    habitsReducer.test(HabitsState(isLoading = true, editorDay = testDay)) {
      send(HabitsAction.Response.MemoUpdated(Memo(name = "memos/1")))

      assertState { !isLoading && editorDay == null }
      assertCommands(HabitsEffect.RefreshMemos)
    }

  @Test
  fun `when the day is saved partly then the editor stays open with the error and Save sends the same marks again`() =
    habitsReducer.test(HabitsState()) {
      send(open(dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n")))
      send(HabitsAction.Editor.ToggleHabit("#habits/exercise", false))
      send(HabitsAction.Editor.ConfirmEditor)
      send(HabitsAction.Response.DayPartlySaved)

      assertState { isEditorOpen }
      assertCommands(HabitsEffect.RefreshMemos)

      send(HabitsAction.Response.MemoOperationFailed("Disk full"))

      assertState { !isLoading && isEditorOpen && editorError == EditorError.OperationFailed("Disk full") }

      send(HabitsAction.Editor.ConfirmEditor)

      assertCommands(HabitsEffect.SaveDailyMarks(LocalDate(2024, 1, 15), mapOf("#habits/exercise" to false), isDeleteConfirmed = false))
    }

  @Test
  fun `when a day is saved partly from the matrix then refreshes without an open editor`() =
    habitsReducer.test(HabitsState(isLoading = true, singleToggleDay = testDay, singleToggleHabitTag = "#habits/exercise")) {
      send(HabitsAction.Response.DayPartlySaved)

      assertState { !isEditorOpen }
      assertCommands(HabitsEffect.RefreshMemos)
    }

  @Test
  fun `when MemoUnchanged then closes dialogs and refreshes the outdated day`() =
    habitsReducer.test(
      HabitsState(
        isLoading = true,
        editorDay = testDay,
        memoToDelete = Memo("memos/1"),
        singleToggleDay = testDay,
        singleToggleHabitTag = "#habits/exercise",
      ),
    ) {
      send(HabitsAction.Response.MemoUnchanged)

      assertState { !isLoading && !isEditorOpen && !showSingleToggleConfirm }
      assertCommands(HabitsEffect.RefreshMemos)
    }

  @Test
  fun `when MemoUnchanged answers the matrix then closes its dialog without a message`() =
    habitsReducer.test(HabitsState(isLoading = true, singleToggleDay = testDay, singleToggleHabitTag = "#habits/exercise")) {
      send(HabitsAction.Response.MemoUnchanged)

      assertState { !isLoading && !showSingleToggleConfirm && editorError == null }
      assertCommands(HabitsEffect.RefreshMemos)
    }

  @Test
  fun `when confirmed delete ends without a deletion then hides delete confirm`() {
    val memo = Memo(name = "memos/1")
    val asked =
      HabitsState(isLoading = true, editorDay = testDay, memoToDelete = memo, deleteConfirmation = DeleteConfirmation.NOTHING_LEFT)
    listOf(HabitsAction.Response.MemoUpdated(memo), HabitsAction.Response.MemoUnchanged).forEach { response ->
      habitsReducer.test(asked) {
        send(response)

        assertState { deleteConfirmation == null && !isEditorOpen && !isLoading }
      }
    }
  }

  @Test
  fun `when MemoDeleted then clears editor and emits refresh`() =
    habitsReducer.test(
      HabitsState(
        isLoading = true,
        editorDay = testDay,
        deleteConfirmation = DeleteConfirmation.NOTHING_LEFT,
      ),
    ) {
      send(HabitsAction.Response.MemoDeleted("memos/1"))

      assertState { !isLoading && editorDay == null && deleteConfirmation == null }
      assertCommands(HabitsEffect.RefreshMemos)
    }

  @Test
  fun `when a write is answered then the state asks for no run of its own and the memos are loaded again`() {
    val idle = HabitsState(lastStartedPrewarm = inputsA, lastFinishedPrewarm = PrewarmOutcome(inputsA, failed = false))
    listOf(
      HabitsAction.Response.MemoCreated(Memo("memos/1")),
      HabitsAction.Response.MemoUpdated(Memo("memos/1")),
      HabitsAction.Response.MemoUnchanged,
      HabitsAction.Response.MemoDeleted("memos/1"),
      HabitsAction.Response.DayPartlySaved,
    ).forEach { response ->
      habitsReducer.test(idle) {
        send(response)

        assertState("$response") { !shouldStartPrewarm(inputsA, hasMemos = true) }
        assertCommands(HabitsEffect.RefreshMemos)
      }
    }
  }

  @Test
  fun `when MemoOperationFailed then sets error and stops loading`() =
    habitsReducer.test(HabitsState(isLoading = true)) {
      send(HabitsAction.Response.MemoOperationFailed("Network error"))

      assertState { !isLoading && editorError == EditorError.OperationFailed("Network error") }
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
        editingHabits = listOf(EditableHabit("1", "#habits/test", "Test", HabitColor(0xFF0000L))),
      ),
    ) {
      send(HabitsAction.Config.CloseConfigDialog)

      assertState { !showConfigDialog && editingHabits.isEmpty() }
      assertNoEffects()
    }

  @Test
  fun `when AddHabit then adds new empty habit`() =
    habitsReducer.test(HabitsState(editingHabits = emptyList())) {
      send(HabitsAction.Config.AddHabit)

      assertState { editingHabits.size == 1 && editingHabits.first().label == "" }
      assertNoEffects()
    }

  @Test
  fun `when UpdateHabitLabel then updates label only`() =
    habitsReducer.test(
      HabitsState(editingHabits = listOf(EditableHabit("habit_1", "", "", HabitColor(0xFF0000L)))),
    ) {
      send(HabitsAction.Config.UpdateHabitLabel("habit_1", "Morning Run"))

      assertState {
        editingHabits.first().label == "Morning Run" &&
          editingHabits.first().tag == ""
      }
      assertNoEffects()
    }

  @Test
  fun `when toHabitConfig with empty tag then generates tag from label`() {
    val editable = EditableHabit("habit_1", "", "Morning Run", HabitColor(0xFF0000L))
    val config = editable.toHabitConfig()

    assertEquals("#habits/Morning_Run", config.tag)
    assertEquals("Morning Run", config.label)
  }

  @Test
  fun `when toHabitConfig with existing tag then keeps the tag`() {
    val editable = EditableHabit("habit_1", "#habits/custom", "Morning Run", HabitColor(0xFF0000L))
    val config = editable.toHabitConfig()

    assertEquals("#habits/custom", config.tag)
    assertEquals("Morning Run", config.label)
  }

  @Test
  fun `when toHabitConfig with cyrillic label then generates correct tag`() {
    val editable = EditableHabit("habit_1", "", "фывфывфывфыв", HabitColor(0xFF0000L))
    val config = editable.toHabitConfig()

    assertEquals("#habits/фывфывфывфыв", config.tag)
    assertEquals("фывфывфывфыв", config.label)
  }

  @Test
  fun `when UpdateHabitLabel for non-matching id then keeps other habits unchanged`() =
    habitsReducer.test(
      HabitsState(
        editingHabits =
          listOf(
            EditableHabit("habit_1", "#habits/a", "A", HabitColor(0xFF0000L)),
            EditableHabit("habit_2", "#habits/b", "B", HabitColor(0x00FF00L)),
          ),
      ),
    ) {
      send(HabitsAction.Config.UpdateHabitLabel("habit_1", "Updated A"))

      assertState {
        editingHabits[0].label == "Updated A" &&
          editingHabits[1].label == "B" &&
          editingHabits[1].tag == "#habits/b"
      }
    }

  @Test
  fun `when UpdateHabitColor then updates color`() =
    habitsReducer.test(
      HabitsState(editingHabits = listOf(EditableHabit("habit_1", "#habits/test", "Test", HabitColor(0xFF0000L)))),
    ) {
      send(HabitsAction.Config.UpdateHabitColor("habit_1", HabitColor(0x00FF00L)))

      assertState { editingHabits.first().color == HabitColor(0x00FF00L) }
      assertNoEffects()
    }

  @Test
  fun `when UpdateHabitColor for non-matching id then keeps other habits unchanged`() =
    habitsReducer.test(
      HabitsState(
        editingHabits =
          listOf(
            EditableHabit("habit_1", "#habits/a", "A", HabitColor(0xFF0000L)),
            EditableHabit("habit_2", "#habits/b", "B", HabitColor(0x00FF00L)),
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
        editingHabits =
          listOf(
            EditableHabit("habit_1", "#habits/a", "A", HabitColor(0xFF0000L)),
            EditableHabit("habit_2", "#habits/b", "B", HabitColor(0x00FF00L)),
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
        editingHabits = listOf(EditableHabit("habit_1", "#habits/exercise", "Exercise", HabitColor(0xFF0000L))),
      ),
    ) {
      send(HabitsAction.Config.SaveConfigDialog)

      assertState { isLoading }
      assertHasCommand<HabitsEffect.SaveConfig>()
    }

  @Test
  fun `when the settings opened with a memo of today then every save carries it until one succeeds`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.Config.OpenConfigDialog(testConfig, todayConfigMemo = testConfigMemo))
      assertState { showConfigDialog && editingConfigMemo == null }

      send(HabitsAction.Config.SaveConfigDialog)
      assertEquals(testConfigMemo, assertHasCommand<HabitsEffect.SaveConfig>().openedMemo)

      send(HabitsAction.Response.MemoOperationFailed("disk I/O error"))
      send(HabitsAction.Config.SaveConfigDialog)
      assertEquals(testConfigMemo, assertHasCommand<HabitsEffect.SaveConfig>().openedMemo)

      send(HabitsAction.Response.MemoUpdated(testConfigMemo))
      assertState { !showConfigDialog && todayConfigMemo == null }
    }

  @Test
  fun `when the settings opened without a memo of today then the save carries none`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.Config.OpenConfigDialog(testConfig, todayConfigMemo = testConfigMemo))
      send(HabitsAction.Config.CloseConfigDialog)
      assertState(HabitsState())

      send(HabitsAction.Config.OpenConfigDialog(testConfig, todayConfigMemo = null))
      send(HabitsAction.Config.SaveConfigDialog)

      assertEquals(null, assertHasCommand<HabitsEffect.SaveConfig>().openedMemo)
    }

  @Test
  fun `when SaveConfigDialog with blank habits then filters them out`() =
    habitsReducer.test(
      HabitsState(
        editingHabits =
          listOf(
            EditableHabit("habit_1", "#habits/exercise", "Exercise", HabitColor(0xFF0000L)),
            EditableHabit("habit_2", "", "", HabitColor(0x00FF00L)),
            EditableHabit("habit_3", "#habits/reading", "Reading", HabitColor(0x0000FFL)),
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
      send(HabitsAction.SingleToggle.RequestSingleHabitToggle(testDay, "#habits/exercise", "Exercise", testConfig))

      assertState {
        singleToggleDay == testDay &&
          singleToggleHabitTag == "#habits/exercise" &&
          singleToggleHabitLabel == "Exercise" &&
          singleToggleConfig == testConfig
      }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmSingleHabitToggle on a done habit then sends not done`() =
    habitsReducer.test(HabitsState()) {
      val day = dayWithContent("#habits/daily 2024-01-15\n\n#habits/exercise\n")
      send(HabitsAction.SingleToggle.RequestSingleHabitToggle(day, "#habits/exercise", "Exercise", testConfig))
      send(HabitsAction.SingleToggle.ConfirmSingleHabitToggle)

      assertState { isLoading }
      assertCommands(HabitsEffect.SaveDailyMarks(LocalDate(2024, 1, 15), mapOf("#habits/exercise" to false), isDeleteConfirmed = true))
    }

  @Test
  fun `when ConfirmSingleHabitToggle on a habit that is not done then sends done`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.SingleToggle.RequestSingleHabitToggle(emptyDay, "#habits/reading", "Reading", testConfig))
      send(HabitsAction.SingleToggle.ConfirmSingleHabitToggle)

      assertState { isLoading }
      assertCommands(HabitsEffect.SaveDailyMarks(LocalDate(2024, 1, 15), mapOf("#habits/reading" to true), isDeleteConfirmed = true))
    }

  @Test
  fun `when ConfirmSingleHabitToggle with null day then does nothing`() =
    habitsReducer.test(
      HabitsState(
        singleToggleDay = null,
        singleToggleHabitTag = "#habits/ex",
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
        singleToggleHabitTag = "#habits/exercise",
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
            EditableHabit("1", "#habits/exercise", "Exercise", HabitColor(0xFF4CAF50L)),
            EditableHabit("2", "#habits/reading", "Reading", HabitColor(0xFF2196F3L)),
          ),
        editingConfigMemo = testConfigMemo,
      ),
    ) {
      send(HabitsAction.Config.SaveConfigDialog)

      assertState {
        showEditConfigWarning &&
          !showConfigDialog &&
          pendingConfigEdit.size == 2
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
            EditableHabit("1", "#habits/exercise", "Exercise", HabitColor(0xFF4CAF50L)),
          ),
        editingConfigMemo = null,
      ),
    ) {
      send(HabitsAction.Config.SaveConfigDialog)

      assertState { isLoading }
      assertHasCommand<HabitsEffect.SaveConfig>()
    }

  @Test
  fun `when DismissEditConfigWarning then closes everything`() =
    habitsReducer.test(
      HabitsState(
        showEditConfigWarning = true,
        pendingConfigEdit = testConfig,
        editingConfigMemo = testConfigMemo,
      ),
    ) {
      send(HabitsAction.ConfigWarning.DismissEditConfigWarning)

      assertState {
        !showEditConfigWarning &&
          !showConfigDialog &&
          pendingConfigEdit.isEmpty() &&
          editingHabits.isEmpty() &&
          editingConfigMemo == null
      }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmEditExistingConfig then updates existing config`() =
    habitsReducer.test(
      HabitsState(
        showEditConfigWarning = true,
        pendingConfigEdit = testConfig,
        editingConfigMemo = testConfigMemo,
      ),
    ) {
      send(HabitsAction.ConfigWarning.ConfirmEditExistingConfig)

      assertState {
        !showEditConfigWarning &&
          isLoading &&
          pendingConfigEdit.isEmpty()
      }
      val effect = assertHasCommand<HabitsEffect.UpdateMemo>()
      assertEquals(testConfigMemo, effect.openedMemo)
    }

  @Test
  fun `when CreateNewConfigInstead then creates new config`() =
    habitsReducer.test(
      HabitsState(
        showEditConfigWarning = true,
        pendingConfigEdit = testConfig,
        editingConfigMemo = testConfigMemo,
      ),
    ) {
      send(HabitsAction.ConfigWarning.CreateNewConfigInstead)

      assertState {
        !showEditConfigWarning &&
          isLoading &&
          pendingConfigEdit.isEmpty()
      }
      assertHasCommand<HabitsEffect.CreateMemo>()
    }

  @Test
  fun `when RequestDeleteConfig then shows delete confirm`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.ConfigDelete.RequestDeleteConfig)

      assertState { showDeleteConfigConfirm }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmDeleteConfig then emits DeleteMemo effect`() =
    habitsReducer.test(
      HabitsState(
        editingConfigMemo = testConfigMemo,
        showDeleteConfigConfirm = true,
      ),
    ) {
      send(HabitsAction.ConfigDelete.ConfirmDeleteConfig)

      assertState {
        !showDeleteConfigConfirm &&
          !showConfigDialog &&
          editingHabits.isEmpty() &&
          editingConfigMemo == null &&
          isLoading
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

      assertState { !isLoading }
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
      send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmMemos, inputsA))

      assertState { lastStartedPrewarm == inputsA && isInitialLoading }
      assertCommands(HabitsEffect.RunPrewarmAllRanges(prewarmMemos, inputsA))
    }

  @Test
  fun `when a prewarm starts then the previous outcome is cleared`() =
    listOf(true, false).forEach { failed ->
      habitsReducer.test(HabitsState(lastStartedPrewarm = inputsA, lastFinishedPrewarm = PrewarmOutcome(inputsA, failed))) {
        send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmMemos, inputsB))

        assertState { lastFinishedPrewarm == null && isInitialLoading }
        assertCommands(HabitsEffect.RunPrewarmAllRanges(prewarmMemos, inputsB))
      }
    }

  @Test
  fun `when a request arrives during a prewarm then it is dropped`() {
    val running = HabitsState(isInitialLoading = true, lastStartedPrewarm = inputsA)
    habitsReducer.test(running) {
      send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmMemos, inputsB))

      assertState(running)
      assertNoEffects()
    }
  }

  @Test
  fun `when a late duplicate arrives in idle then it is dropped`() =
    listOf(true, false).forEach { failed ->
      val finished = HabitsState(lastStartedPrewarm = inputsA, lastFinishedPrewarm = PrewarmOutcome(inputsA, failed))
      habitsReducer.test(finished) {
        send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmMemos, inputsA))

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
      send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmMemos, inputsA))

      assertState { lastStartedPrewarm == inputsA && isInitialLoading }
      assertCommands(HabitsEffect.RunPrewarmAllRanges(prewarmMemos, inputsA))
    }

  @Test
  fun `when the cache is invalidated during a prewarm then the same inputs run again after it`() =
    habitsReducer.test(HabitsState(isInitialLoading = true, lastStartedPrewarm = inputsA)) {
      send(HabitsAction.Cache.InvalidateAllCache)
      send(HabitsAction.Cache.PrewarmSucceeded(inputsA, emptyList()))
      send(HabitsAction.Cache.RequestPrewarmAllRanges(prewarmMemos, inputsA))

      assertCommands(HabitsEffect.RunPrewarmAllRanges(prewarmMemos, inputsA))
    }
}
