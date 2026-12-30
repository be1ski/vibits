package space.be1ski.vibits.feature.habits.presentation.effect

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atStartOfDayIn
import space.be1ski.vibits.core.platform.logging.LogLevel
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import space.be1ski.vibits.feature.habits.domain.model.HabitsConfigEntry
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveHabitsConfigMemoUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.action.openDayAction
import space.be1ski.vibits.feature.habits.presentation.reducer.habitsReducer
import space.be1ski.vibits.feature.habits.presentation.state.DeleteConfirmation
import space.be1ski.vibits.feature.habits.presentation.state.HabitsDialogError
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock

class HabitsMemoEffectHandlerTest {
  private val date = LocalDate(2026, 1, 30)

  private fun createHandler(repository: MemosRepository = FakeMemosRepository()): HabitsMemoEffectHandler {
    val saveDailyUseCase = SaveDailyHabitMemoUseCase(repository) { _, _, _ -> null }
    val saveConfigUseCase = SaveHabitsConfigMemoUseCase(repository)
    return HabitsMemoEffectHandler(repository, saveDailyUseCase, saveConfigUseCase)
  }

  // ========== SaveDailyMarks Tests ==========

  @Test
  fun `when SaveDailyMarks creates new memo then emits MemoSaved`() =
    runTest {
      val repository = StatefulRepository()

      val actions = createHandler(repository)(confirmedSave("#habits/exercise" to true)).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/exercise\n", repository.memos.single().content)
    }

  @Test
  fun `when SaveDailyMarks edits a memo then emits MemoSaved`() =
    runTest {
      val repository = repositoryWithGym()

      val actions = createHandler(repository)(confirmedSave("#habits/read" to true)).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/gym\n#habits/read\n", repository.memos.single().content)
    }

  @Test
  fun `when SaveDailyMarks removes a mark from two memos then emits one MemoSaved for both`() =
    runTest {
      val repository = repositoryWithGymInTwoMemos()

      val actions = createHandler(repository)(confirmedSave("#habits/gym" to false)).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
      assertEquals("#habits/daily 2026-01-30\n\n", repository.memos[0].content)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/read\n", repository.memos[1].content)
    }

  @Test
  fun `when the second of two writes fails then the editor stays open with the error and saving again finishes the change`() =
    runTest {
      val repository = repositoryWithGymInTwoMemos().apply { failingUpdate = "memos/2" }
      val handler = createHandler(repository)
      val unchecked = handler.play(HabitsState(), openDay(repository), HabitsAction.Editor.ToggleHabit("#habits/gym", false))
      val saving = habitsReducer.invoke(HabitsAction.Editor.ConfirmEditor, unchecked)

      val actions = handler(assertIs<HabitsEffect.Memo>(saving.effects.commands.single())).toList()
      val failed = actions.fold(saving.state, ::reduce)

      assertEquals(
        listOf(HabitsAction.Response.DayPartlySaved, HabitsAction.Response.MemoOperationFailed(saveId = 1, HabitsDialogError.NOT_SAVED)),
        actions,
      )
      assertEquals("#habits/daily 2026-01-30\n\n", repository.memos[0].content)
      assertEquals(HabitsDialogError.NOT_SAVED, failed.dialogError)
      assertTrue(failed.isEditorOpen)

      repository.failingUpdate = null
      handler.play(failed, HabitsAction.Editor.ConfirmEditor)

      assertEquals("#habits/daily 2026-01-30\n\n", repository.memos[0].content)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/read\n", repository.memos[1].content)
    }

  @Test
  fun `when a day is opened from its second memo and deleted then the first memo stays`() =
    runTest {
      val repository = repositoryWithGymInTwoMemos()
      val opened = assertNotNull(openDayAction(emptyList(), date, repository.memos.toList(), clickedMemo = repository.memos[1]))

      createHandler(repository).play(HabitsState(), opened, HabitsAction.Editor.RequestDelete, HabitsAction.Editor.ConfirmDelete)

      assertEquals(listOf("memos/1"), repository.memos.map { it.name })
      assertEquals(listOf("#habits/gym" to true), openDay(repository).day.habitStatuses.map { it.tag to it.done })
    }

  @Test
  fun `when SaveDailyMarks removes the last mark then emits MemoSaved`() =
    runTest {
      val repository =
        StatefulRepository().apply {
          memos.add(Memo(name = "memos/1", content = "#habits/daily 2026-01-30\n\n#habits/exercise\n"))
        }

      val actions = createHandler(repository)(confirmedSave("#habits/exercise" to false)).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
    }

  @Test
  fun `when SaveDailyMarks fails with an exception without a message then emits one MemoOperationFailed`() =
    runTest {
      val repository = FakeMemosRepository().apply { createMemoResult = Result.failure(Exception()) }

      val actions = createHandler(repository)(confirmedSave("#habits/exercise" to true)).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoOperationFailed(saveId = 7, HabitsDialogError.NOT_SAVED)), actions)
    }

  @Test
  fun `when SaveDailyMarks fails then emits MemoOperationFailed`() =
    runTest {
      val repository = FakeMemosRepository().apply { createMemoResult = Result.failure(Exception("Network error")) }

      val actions = createHandler(repository)(confirmedSave("#habits/exercise" to true)).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoOperationFailed(saveId = 7, HabitsDialogError.NOT_SAVED)), actions)
    }

  @Test
  fun `when marks are saved then the log has their number and no habit`() =
    runTest {
      Log.clear()
      val marks = mapOf("#habits/exercise" to true, "#habits/reading" to true)

      createHandler(StatefulRepository())(HabitsEffect.SaveDailyMarks(date, marks, isDeleteConfirmed = true, saveId = 7)).toList()

      val log = Log.export()
      assertTrue("Saving marks for 2026-01-30: 2" in log, log)
      assertFalse("exercise" in log || "reading" in log, log)
    }

  @Test
  fun `when marks and a config cannot be saved then the log has the class of the failure and not its message`() =
    runTest {
      Log.clear()
      val repository = FakeMemosRepository().apply { createMemoResult = Result.failure(Exception("quoted #habits/exercise")) }
      val handler = createHandler(repository)

      handler(confirmedSave("#habits/exercise" to true)).toList()
      handler(HabitsEffect.SaveConfig("#habits/config\nExercise | #habits/exercise", openedMemo = null, saveId = 7)).toList()

      assertEquals(
        listOf("Failed to save config memo: Exception", "Failed to save marks: Exception"),
        Log.logs.filter { it.level == LogLevel.ERROR && it.tag == "HabitsMemoEffect" }.map { it.message },
      )
      assertFalse("exercise" in Log.export(), Log.export())
    }

  @Test
  fun `when single toggle is confirmed twice then the mark stays set`() =
    runTest {
      val repository = StatefulRepository()
      val handler = createHandler(repository)
      val day =
        ContributionDay(
          date = date,
          count = 0,
          totalHabits = 1,
          completionRatio = 0f,
          habitStatuses = listOf(HabitStatus("#habits/exercise", "Exercise", done = false)),
          dailyMemos = emptyList(),
          inRange = true,
        )
      val state = HabitsState(singleToggleDay = day, singleToggleHabitTag = "#habits/exercise")

      val actions =
        List(2) { habitsReducer.invoke(HabitsAction.SingleToggle.ConfirmSingleHabitToggle, state).effects.commands }
          .flatten()
          .filterIsInstance<HabitsEffect.Memo>()
          .flatMap { handler(it).toList() }

      assertEquals("#habits/daily 2026-01-30\n\n#habits/exercise\n", repository.memos.single().content)
      assertEquals(
        listOf(HabitsAction.Response.MemoSaved(saveId = 1), HabitsAction.Response.MemoUnchanged(saveId = 1)),
        actions,
      )
    }

  @Test
  fun `when the other memo of the day is gone at Save then the last mark is not deleted without a question`() =
    runTest {
      val repository = repositoryWithGymAndRead()
      val handler = createHandler(repository)
      val unchecked = handler.play(HabitsState(), openDay(repository), HabitsAction.Editor.ToggleHabit("#habits/gym", false))
      repository.memos.removeAt(1)

      val asked = handler.play(unchecked, HabitsAction.Editor.ConfirmEditor)

      assertEquals("#habits/daily 2026-01-30\n\n#habits/gym\n", repository.memos.single().content)
      assertEquals(DeleteConfirmation.NOTHING_LEFT, asked.deleteConfirmation)
      assertTrue(asked.isEditorOpen && !asked.isSaving)

      val confirmed = handler.play(asked, HabitsAction.Editor.ConfirmDelete)

      assertEquals(emptyList(), repository.memos.toList())
      assertFalse(confirmed.isEditorOpen)
    }

  @Test
  fun `when Save would remove the last mark then it asks and Cancel leaves the memo as it was`() =
    runTest {
      val repository = repositoryWithGym()
      val handler = createHandler(repository)

      val asked = handler.play(HabitsState(), *uncheckGymAndSave(repository))
      val cancelled = handler.play(asked, HabitsAction.Editor.CancelDelete)

      assertEquals(DeleteConfirmation.NOTHING_LEFT, asked.deleteConfirmation)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/gym\n", repository.memos.single().content)
      assertEquals(null, cancelled.deleteConfirmation)
      assertEquals(mapOf("#habits/gym" to false), cancelled.editorSelections)
    }

  @Test
  fun `when a mark arrives between the question and the answer then the memo stays with that mark`() =
    runTest {
      val repository = repositoryWithGym()
      val handler = createHandler(repository)
      val asked = handler.play(HabitsState(), *uncheckGymAndSave(repository))
      repository.updateMemo(repository.memos.single(), "#habits/daily 2026-01-30\n\n#habits/gym\n#habits/read\n")

      val confirmed = handler.play(asked, HabitsAction.Editor.ConfirmDelete)

      assertEquals("#habits/daily 2026-01-30\n\n#habits/read\n", repository.memos.single().content)
      assertFalse(confirmed.isEditorOpen)
    }

  @Test
  fun `when Delete is requested and another mark arrived meanwhile then confirmed delete removes the memo`() =
    runTest {
      val repository = repositoryWithGym()
      val handler = createHandler(repository)
      val asked = handler.play(HabitsState(), openDay(repository), HabitsAction.Editor.RequestDelete)
      repository.updateMemo(repository.memos.single(), "#habits/daily 2026-01-30\n\n#habits/gym\n#habits/read\n")

      handler.play(asked, HabitsAction.Editor.ConfirmDelete)

      assertEquals(emptyList(), repository.memos.toList())
    }

  @Test
  fun `when the delete fails after the answer then the editor shows the error without the question`() =
    runTest {
      mapOf(
        HabitsAction.Editor.ConfirmEditor to HabitsDialogError.NOT_SAVED,
        HabitsAction.Editor.RequestDelete to HabitsDialogError.NOT_DELETED,
      ).forEach { (origin, error) ->
        val repository = repositoryWithGym().apply { failingDelete = "memos/1" }

        val failed =
          createHandler(repository).play(
            HabitsState(),
            openDay(repository),
            HabitsAction.Editor.ToggleHabit("#habits/gym", false),
            origin,
            HabitsAction.Editor.ConfirmDelete,
          )

        assertEquals(error, failed.dialogError)
        assertTrue(failed.isEditorOpen && !failed.isSaving)
        assertEquals(null, failed.deleteConfirmation)
      }
    }

  @Test
  fun `when a mark removed by a partly failed save is set again then the next save stores it`() =
    runTest {
      val repository = repositoryWithGymAndRead().apply { failingUpdate = "memos/2" }
      val handler = createHandler(repository)
      val failed =
        handler.play(
          HabitsState(),
          openDay(repository),
          HabitsAction.Editor.ToggleHabit("#habits/gym", false),
          HabitsAction.Editor.ToggleHabit("#habits/read", false),
          HabitsAction.Editor.ConfirmEditor,
        )
      assertEquals(mapOf("#habits/gym" to false, "#habits/read" to false), failed.editorSelections)

      repository.failingUpdate = null
      val saved = handler.play(failed, HabitsAction.Editor.ToggleHabit("#habits/gym", true), HabitsAction.Editor.ConfirmEditor)

      assertEquals("#habits/daily 2026-01-30\n\n#habits/gym\n", repository.memos[0].content)
      assertEquals("#habits/daily 2026-01-30\n\n", repository.memos[1].content)
      assertFalse(saved.isEditorOpen)
    }

  @Test
  fun `when a partly failed save is repeated then a mark that a sync brought stays`() =
    runTest {
      val repository = repositoryWithGymAndRead().apply { failingUpdate = "memos/2" }
      val handler = createHandler(repository)
      val opened = assertNotNull(openDayAction(gymReadAndWater, date, repository.memos.toList(), clickedMemo = null))
      val unchecked =
        handler.play(
          HabitsState(),
          opened,
          HabitsAction.Editor.ToggleHabit("#habits/gym", false),
          HabitsAction.Editor.ToggleHabit("#habits/read", false),
        )
      repository.updateMemo(repository.memos[0], "#habits/daily 2026-01-30\n\n#habits/gym\n#habits/water\n")
      val failed = handler.play(unchecked, HabitsAction.Editor.ConfirmEditor)
      assertEquals(HabitsDialogError.NOT_SAVED, failed.dialogError)

      repository.failingUpdate = null
      val saved = handler.play(failed, HabitsAction.Editor.ConfirmEditor)

      assertEquals("#habits/daily 2026-01-30\n\n#habits/water\n", repository.memos[0].content)
      assertEquals("#habits/daily 2026-01-30\n\n", repository.memos[1].content)
      assertFalse(saved.isEditorOpen)
    }

  @Test
  fun `when the mark reached the other memo after the opening then a repeated save removes it there too`() =
    runTest {
      val repository = repositoryWithGymAndRead()
      val handler = createHandler(repository)
      val unchecked = handler.play(HabitsState(), openDay(repository), HabitsAction.Editor.ToggleHabit("#habits/gym", false))
      repository.updateMemo(repository.memos[1], "#habits/daily 2026-01-30\n\n#habits/gym\n#habits/read\n")
      repository.failingUpdate = "memos/2"
      val failed = handler.play(unchecked, HabitsAction.Editor.ConfirmEditor)
      assertEquals(HabitsDialogError.NOT_SAVED, failed.dialogError)

      repository.failingUpdate = null
      val saved = handler.play(failed, HabitsAction.Editor.ConfirmEditor)

      assertEquals("#habits/daily 2026-01-30\n\n", repository.memos[0].content)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/read\n", repository.memos[1].content)
      assertFalse(saved.isEditorOpen)
    }

  @Test
  fun `when a habit is clicked twice then Save writes nothing and closes the editor`() =
    runTest {
      val repository =
        repositoryWithGym().apply {
          failingUpdate = "memos/1"
          failingDelete = "memos/1"
        }

      val saved =
        createHandler(repository).play(
          HabitsState(),
          openDay(repository),
          HabitsAction.Editor.ToggleHabit("#habits/gym", false),
          HabitsAction.Editor.ToggleHabit("#habits/gym", true),
          HabitsAction.Editor.ConfirmEditor,
        )

      assertFalse(saved.isEditorOpen || saved.isSaving)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/gym\n", repository.memos.single().content)
    }

  @Test
  fun `when the answer for a closed day arrives after Delete of another day then that memo is deleted`() =
    runTest {
      val repository =
        repositoryWithGym().apply { memos.add(Memo(name = "memos/2", content = "#habits/daily 2026-01-31\n\n#habits/read\n")) }
      val handler = createHandler(repository)
      val nextDay = assertNotNull(openDayAction(emptyList(), LocalDate(2026, 1, 31), repository.memos.toList(), clickedMemo = null))
      val unchecked = handler.play(HabitsState(), openDay(repository), HabitsAction.Editor.ToggleHabit("#habits/gym", false))
      val saving = habitsReducer.invoke(HabitsAction.Editor.ConfirmEditor, unchecked)
      val asked = handler.play(saving.state, HabitsAction.Editor.CloseEditor, nextDay, HabitsAction.Editor.RequestDelete)

      val lateAnswer = handler(assertIs<HabitsEffect.Memo>(saving.effects.commands.single())).toList()
      val confirmed = handler.play(lateAnswer.fold(asked, ::reduce), HabitsAction.Editor.ConfirmDelete)

      assertEquals(listOf("memos/1"), repository.memos.map { it.name })
      assertFalse(confirmed.isEditorOpen)
    }

  @Test
  fun `when a memo with a habit clicked on and off arrives under the editor then the habit stays marked in it`() =
    runTest {
      listOf("#habits/daily 2026-01-30\n\n#habits/gym\n#habits/read\n", "#habits/daily 2026-01-30\n\n#habits/gym\n").forEach { arrived ->
        val repository = StatefulRepository()
        val handler = createHandler(repository)
        val clicked = handler.play(HabitsState(), openDayWithoutMemo(), toggleGym(true), toggleGym(false))
        repository.memos.add(Memo(name = "memos/1", content = arrived))

        val saved = handler.play(clicked, HabitsAction.Editor.ConfirmEditor)

        assertEquals(HabitsDialogError.NOTHING_SELECTED, saved.dialogError)
        assertEquals(null, saved.deleteConfirmation)
        assertEquals(arrived, repository.memos.single().content)
      }
    }

  @Test
  fun `when a mark arrives under the editor of a day then a habit clicked on and off stays marked and another change is saved`() =
    runTest {
      val repository = repositoryWithGym()
      val handler = createHandler(repository)
      val opened = assertNotNull(openDayAction(gymReadAndWater, date, repository.memos.toList(), clickedMemo = null))
      val clicks = listOf(true, false).map { HabitsAction.Editor.ToggleHabit("#habits/read", it) }
      val clicked = handler.play(HabitsState(), opened, *clicks.toTypedArray())
      repository.updateMemo(repository.memos.single(), "#habits/daily 2026-01-30\n\n#habits/gym\n#habits/read\n")

      val saved = handler.play(clicked, toggleGym(false), HabitsAction.Editor.ConfirmEditor)

      assertEquals("#habits/daily 2026-01-30\n\n#habits/read\n", repository.memos.single().content)
      assertFalse(saved.isEditorOpen || saved.isSaving)
    }

  @Test
  fun `when a mark set by a partly failed save is cleared again then the next save removes it`() =
    runTest {
      val repository = StatefulRepository().apply { failingUpdate = "memos/2" }
      listOf("water", "read").forEach { repository.createMemo("#habits/daily 2026-01-30\n\n#habits/$it\n") }
      val handler = createHandler(repository)
      val opened = assertNotNull(openDayAction(gymReadAndWater, date, repository.memos.toList(), clickedMemo = null))
      val clearedRead = HabitsAction.Editor.ToggleHabit("#habits/read", false)
      val failed = handler.play(HabitsState(), opened, toggleGym(true), clearedRead, HabitsAction.Editor.ConfirmEditor)
      assertEquals(HabitsDialogError.NOT_SAVED, failed.dialogError)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/water\n#habits/gym\n", repository.memos[0].content)

      repository.failingUpdate = null
      val saved = handler.play(failed, toggleGym(false), HabitsAction.Editor.ConfirmEditor)

      assertEquals("#habits/daily 2026-01-30\n\n#habits/water\n", repository.memos[0].content)
      assertEquals("#habits/daily 2026-01-30\n\n", repository.memos[1].content)
      assertFalse(saved.isEditorOpen || saved.isSaving)
    }

  @Test
  fun `when a habit is clicked on and off on a day that is still empty then Save shows the message and the editor stays open`() =
    runTest {
      val repository = StatefulRepository()

      val saved =
        createHandler(repository).play(
          HabitsState(),
          openDayWithoutMemo(),
          toggleGym(true),
          toggleGym(false),
          HabitsAction.Editor.ConfirmEditor,
        )

      assertEquals(HabitsDialogError.NOTHING_SELECTED, saved.dialogError)
      assertTrue(saved.isEditorOpen && !saved.isSaving)
      assertEquals(emptyList(), repository.memos.toList())
    }

  @Test
  fun `when the clicked habit has arrived with a sync on a day opened without a memo then Save closes the editor`() =
    runTest {
      val repository = StatefulRepository()
      val handler = createHandler(repository)
      val clicked = handler.play(HabitsState(), openDayWithoutMemo(), toggleGym(true))
      repository.memos.add(Memo(name = "memos/1", content = "#habits/daily 2026-01-30\n\n#habits/gym\n"))

      val saved = handler.play(clicked, HabitsAction.Editor.ConfirmEditor)

      assertFalse(saved.isEditorOpen || saved.isSaving)
      assertEquals(null, saved.dialogError)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/gym\n", repository.memos.single().content)
    }

  private fun toggleGym(checked: Boolean) = HabitsAction.Editor.ToggleHabit("#habits/gym", checked)

  private fun confirmedSave(mark: Pair<String, Boolean>) =
    HabitsEffect.SaveDailyMarks(date, mapOf(mark), isDeleteConfirmed = true, saveId = 7)

  private fun reduce(
    state: HabitsState,
    action: HabitsAction,
  ): HabitsState = habitsReducer.invoke(action, state).state

  private fun repositoryWithGymAndRead() =
    repositoryWithGym().apply {
      memos.add(Memo(name = "memos/2", content = "#habits/daily 2026-01-30\n\n#habits/read\n"))
    }

  private fun repositoryWithGymInTwoMemos() =
    repositoryWithGym().apply {
      memos.add(Memo(name = "memos/2", content = "#habits/daily 2026-01-30\n\n#habits/gym\n#habits/read\n"))
    }

  private fun repositoryWithGym() =
    StatefulRepository().apply {
      memos.add(Memo(name = "memos/1", content = "#habits/daily 2026-01-30\n\n#habits/gym\n"))
    }

  private fun openDay(repository: StatefulRepository): HabitsAction.Editor.OpenEditor =
    assertNotNull(openDayAction(emptyList(), date, repository.memos.toList(), clickedMemo = null))

  private val gymReadAndWater =
    listOf(HabitsConfigEntry(date, listOf("gym", "read", "water").map { HabitConfig("#habits/$it", it) }, Memo(name = "memos/config")))

  private fun openDayWithoutMemo(): HabitsAction.Editor.OpenEditor =
    assertNotNull(openDayAction(gymReadAndWater, date, emptyList(), clickedMemo = null))

  private fun uncheckGymAndSave(repository: StatefulRepository): Array<HabitsAction> =
    arrayOf(openDay(repository), HabitsAction.Editor.ToggleHabit("#habits/gym", false), HabitsAction.Editor.ConfirmEditor)

  /** Sends [actions] one after another; the writes each of them asks for run and answer before the next one. */
  private suspend fun HabitsMemoEffectHandler.play(
    state: HabitsState,
    vararg actions: HabitsAction,
  ): HabitsState =
    actions.fold(state) { current, action ->
      val (next, effects) = habitsReducer.invoke(action, current)
      effects.commands
        .filterIsInstance<HabitsEffect.Memo>()
        .flatMap { this(it).toList() }
        .fold(next, ::reduce)
    }

  // ========== CreateMemo Tests ==========

  @Test
  fun `when CreateMemo with config content then creates directly`() =
    runTest {
      val expectedMemo = Memo(name = "memos/config", content = "#habits/config\ntest")
      val repository =
        FakeMemosRepository().apply {
          createMemoResult = Result.success(expectedMemo)
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.CreateMemo("#habits/config\ntest", saveId = 7)

      val actions = handler(effect).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
      assertEquals(1, repository.createMemoCalls)
    }

  @Test
  fun `when CreateMemo with config-alt content then creates directly`() =
    runTest {
      val expectedMemo = Memo(name = "memos/config", content = "#habits_config\ntest")
      val repository =
        FakeMemosRepository().apply {
          createMemoResult = Result.success(expectedMemo)
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.CreateMemo("#habits_config\ntest", saveId = 7)

      val actions = handler(effect).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
    }

  @Test
  fun `when CreateMemo with config header in other case then creates config directly`() =
    runTest {
      val content = "#Habits_Config\nExercise | #habits/exercise"
      val repository =
        FakeMemosRepository().apply {
          createMemoResult = Result.success(Memo(name = "memos/config", content = content))
        }
      val handler = createHandler(repository)

      val actions = handler(HabitsEffect.CreateMemo(content, saveId = 7)).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
      assertEquals(1, repository.createMemoCalls)
    }

  @Test
  fun `when CreateMemo config fails then emits MemoOperationFailed`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          createMemoResult = Result.failure(Exception("Failed"))
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.CreateMemo("#habits/config\ntest", saveId = 7)

      val actions = handler(effect).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoOperationFailed(saveId = 7, HabitsDialogError.NOT_SAVED)), actions)
    }

  // ========== UpdateMemo Tests ==========

  @Test
  fun `when UpdateMemo succeeds then emits MemoSaved`() =
    runTest {
      val updatedMemo = Memo(name = "memos/1", content = "updated")
      val repository =
        FakeMemosRepository().apply {
          updateMemoResult = Result.success(updatedMemo)
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.UpdateMemo(Memo("memos/1", "opened text"), "updated", saveId = 7)

      val actions = handler(effect).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
      assertEquals(1, repository.updateMemoCalls)
    }

  @Test
  fun `when UpdateMemo fails then emits MemoOperationFailed`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          updateMemoResult = Result.failure(Exception("Update failed"))
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.UpdateMemo(Memo("memos/1", "opened text"), "updated", saveId = 7)

      val actions = handler(effect).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoOperationFailed(saveId = 7, HabitsDialogError.NOT_SAVED)), actions)
    }

  @Test
  fun `when the memo has another text now than the opened one then the update starts from the present text`() =
    runTest {
      val repository = FakeMemosRepository().apply { cachedMemosResult = listOf(Memo("memos/2", "other"), Memo("memos/1", "present text")) }

      createHandler(repository)(HabitsEffect.UpdateMemo(Memo("memos/1", "opened text"), "updated", saveId = 7)).toList()

      assertEquals(Memo("memos/1", "present text") to "updated", repository.lastUpdate)
    }

  @Test
  fun `when the memo is gone then the update starts from the opened text`() =
    runTest {
      val repository = FakeMemosRepository().apply { cachedMemosResult = listOf(Memo("memos/2", "other")) }

      createHandler(repository)(HabitsEffect.UpdateMemo(Memo("memos/1", "opened text"), "updated", saveId = 7)).toList()

      assertEquals(Memo("memos/1", "opened text") to "updated", repository.lastUpdate)
    }

  @Test
  fun `when the present text cannot be read then the update fails and nothing is written`() =
    runTest {
      val repository = FakeMemosRepository().apply { cachedMemosError = IllegalStateException("disk I/O error") }

      val actions = createHandler(repository)(HabitsEffect.UpdateMemo(Memo("memos/1", "opened text"), "updated", saveId = 7)).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoOperationFailed(saveId = 7, HabitsDialogError.NOT_SAVED)), actions)
      assertEquals(0, repository.updateMemoCalls)
    }

  // ========== DeleteMemo Tests ==========

  @Test
  fun `when DeleteMemo succeeds then emits MemoSaved`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          deleteMemoResult = Result.success("memos/renamed")
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.DeleteMemo(Memo("memos/1", "opened text"), saveId = 7)

      val actions = handler(effect).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
      assertEquals(Memo("memos/1", "opened text"), repository.lastDelete)
    }

  @Test
  fun `when DeleteMemo fails then emits MemoOperationFailed`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          deleteMemoResult = Result.failure(Exception("Delete failed"))
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.DeleteMemo(Memo("memos/1", "opened text"), saveId = 7)

      val actions = handler(effect).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoOperationFailed(saveId = 7, HabitsDialogError.NOT_DELETED)), actions)
    }

  // ========== SaveConfig Tests ==========

  @Test
  fun `when SaveConfig with no existing config then emits MemoSaved`() =
    runTest {
      val expectedMemo = Memo(name = "memos/config", content = "#habits/config\nExercise | #habits/exercise")
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = emptyList()
          createMemoResult = Result.success(expectedMemo)
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.SaveConfig("#habits/config\nExercise | #habits/exercise", openedMemo = null, saveId = 7)

      val actions = handler(effect).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
      assertEquals(1, repository.createMemoCalls)
      assertEquals(0, repository.updateMemoCalls)
      assertEquals("#habits/config\nExercise | #habits/exercise", repository.lastCreatedContent)
    }

  @Test
  fun `when SaveConfig with today config existing then emits MemoSaved`() =
    runTest {
      val timeZone =
        kotlinx.datetime.TimeZoneContext.System
          .currentTimeZone()
      val todayInstant =
        space.be1ski.vibits.core.utils.date
          .currentLocalDate()
          .atStartOfDayIn(timeZone) + kotlin.time.Duration.parse("12h")
      val existingConfig =
        Memo(
          name = "memos/existing-config",
          content = "#habits/config\nExercise | #habits/exercise",
          createTime = todayInstant,
        )
      val updatedMemo =
        Memo(name = "memos/existing-config", content = "#habits/config\nExercise | #habits/exercise\nReading | #habits/reading")
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = listOf(existingConfig)
          updateMemoResult = Result.success(updatedMemo)
        }
      val handler = createHandler(repository)
      val effect =
        HabitsEffect.SaveConfig(
          "#habits/config\nExercise | #habits/exercise\nReading | #habits/reading",
          openedMemo = null,
          saveId = 7,
        )

      val actions = handler(effect).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoSaved(saveId = 7)), actions)
      assertEquals(0, repository.createMemoCalls)
      assertEquals(1, repository.updateMemoCalls)
      assertEquals(existingConfig to "#habits/config\nExercise | #habits/exercise\nReading | #habits/reading", repository.lastUpdate)
    }

  @Test
  fun `when two configs are saved at the same time then they make one memo with the later list`() =
    runTest {
      val repository = StatefulRepository()
      val handler = createHandler(repository)

      listOf("Gym | #habits/gym", "Read | #habits/read").forEachIndexed { index, habit ->
        launch { handler(HabitsEffect.SaveConfig("#habits/config\n\n$habit\n", openedMemo = null, saveId = index)).collect() }
      }
      testScheduler.advanceUntilIdle()

      assertEquals(listOf("#habits/config\n\nRead | #habits/read\n"), repository.memos.map { it.content })
    }

  @Test
  fun `when the config memo of SaveConfig is gone then the memo it was opened with is updated`() =
    runTest {
      val repository = FakeMemosRepository()
      val opened = Memo("memos/config", "#habits/config\n\nGym | #habits/gym", createTime = Clock.System.now())

      createHandler(repository)(HabitsEffect.SaveConfig("#habits/config\n\nRead | #habits/read", opened, saveId = 7)).toList()

      assertEquals(opened to "#habits/config\n\nRead | #habits/read", repository.lastUpdate)
    }

  @Test
  fun `when SaveConfig fails then emits MemoOperationFailed`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          cachedMemosResult = emptyList()
          createMemoResult = Result.failure(Exception("Save failed"))
        }
      val handler = createHandler(repository)
      val effect = HabitsEffect.SaveConfig("#habits/config\nExercise | #habits/exercise", openedMemo = null, saveId = 7)

      val actions = handler(effect).toList()

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.MemoOperationFailed(saveId = 7, HabitsDialogError.NOT_SAVED)), actions)
    }

  // ========== Cancellation Tests ==========

  @Test
  fun `when CreateMemo config cancelled then CancellationException propagates`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          createMemoResult = Result.failure(CancellationException("cancelled"))
        }
      val handler = createHandler(repository)

      assertFailsWith<CancellationException> {
        handler(HabitsEffect.CreateMemo("#habits/config\ntest", saveId = 7)).toList()
      }
    }

  @Test
  fun `when UpdateMemo cancelled then CancellationException propagates`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          updateMemoResult = Result.failure(CancellationException("cancelled"))
        }
      val handler = createHandler(repository)

      assertFailsWith<CancellationException> {
        handler(HabitsEffect.UpdateMemo(Memo("memos/1", "opened text"), "updated", saveId = 7)).toList()
      }
    }

  @Test
  fun `when DeleteMemo cancelled then CancellationException propagates`() =
    runTest {
      val repository =
        FakeMemosRepository().apply {
          deleteMemoResult = Result.failure(CancellationException("cancelled"))
        }
      val handler = createHandler(repository)

      assertFailsWith<CancellationException> {
        handler(HabitsEffect.DeleteMemo(Memo("memos/1", "opened text"), saveId = 7)).toList()
      }
    }

  // ========== Helper Classes ==========

  private class StatefulRepository : MemosRepository {
    val memos = mutableListOf<Memo>()
    var failingUpdate: String? = null
    var failingDelete: String? = null
    private var nextId = 1

    /** Suspends after the snapshot, so that writes without a lock overlap. */
    override suspend fun cachedMemos(): List<Memo> = memos.toList().also { yield() }

    override suspend fun listMemos(): List<Memo> = memos.toList()

    override suspend fun createMemo(content: String): Memo {
      val memo = Memo(name = "memos/${nextId++}", content = content, createTime = Clock.System.now())
      memos.add(memo)
      return memo
    }

    override suspend fun updateMemo(
      memo: Memo,
      content: String,
    ): Memo {
      if (memo.name == failingUpdate) error("Disk full")
      val index = memos.indexOfFirst { it.name == memo.name }
      val updated = memos[index].copy(content = content)
      memos[index] = updated
      return updated
    }

    override suspend fun deleteMemo(memo: Memo): String {
      if (memo.name == failingDelete) error("Disk full")
      memos.removeAll { it.name == memo.name }
      return memo.name
    }
  }
}
