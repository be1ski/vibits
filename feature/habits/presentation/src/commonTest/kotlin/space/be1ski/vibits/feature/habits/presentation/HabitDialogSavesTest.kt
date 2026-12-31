package space.be1ski.vibits.feature.habits.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.feature.habits.di.HabitsDependencies
import space.be1ski.vibits.feature.habits.di.createHabitsFeature
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitsConfigEntry
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveHabitsConfigMemoUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.action.openDayAction
import space.be1ski.vibits.feature.habits.presentation.reducer.habitsReducer
import space.be1ski.vibits.feature.habits.presentation.state.HabitsDialogError
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

/** The dialogs of the habits while a save runs, after it failed and after they were closed before its answer. */
@OptIn(ExperimentalCoroutinesApi::class)
class HabitDialogSavesTest {
  private val monday = LocalDate(2026, 12, 28)
  private val tuesday = LocalDate(2026, 12, 29)
  private val habits = listOf(HabitConfig("#habits/gym", "Gym"), HabitConfig("#habits/read", "Read"))
  private val configMemo = Memo("memos/config", "#habits/config\n\nGym | #habits/gym\nRead | #habits/read\n")
  private val gymOnMonday = Memo("memos/monday", "#habits/daily 2026-12-28\n\n#habits/gym\n")
  private val gymOnTuesday = Memo("memos/tuesday", "#habits/daily 2026-12-29\n\n#habits/gym\n")
  private val stored = listOf(configMemo, gymOnMonday, gymOnTuesday)
  private val todaysConfig = configMemo.copy(name = "memos/today", createTime = Clock.System.now())

  private val openMonday = openDay(monday)
  private val openTuesday = openDay(tuesday)
  private val clearGym = HabitsAction.Editor.ToggleHabit("#habits/gym", false)
  private val setRead = HabitsAction.Editor.ToggleHabit("#habits/read", true)
  private val openTodaysList = HabitsAction.Config.OpenConfigDialog(habits, todayConfigMemo = null)
  private val openStoredList = openTodaysList.copy(existingMemo = configMemo)
  private val renameGym = HabitsAction.Config.UpdateHabitLabel("habit_0", "Weights")
  private val openMark = HabitsAction.SingleToggle.RequestSingleHabitToggle(openMonday.day, "#habits/read", "Read", habits)

  private val editorSave = listOf(openMonday, setRead, HabitsAction.Editor.ConfirmEditor)
  private val clearedDaySave = listOf(openMonday, clearGym, HabitsAction.Editor.ConfirmEditor)
  private val dayDelete = listOf(openMonday, HabitsAction.Editor.RequestDelete, HabitsAction.Editor.ConfirmDelete)
  private val mark = listOf(openMark, HabitsAction.SingleToggle.ConfirmSingleHabitToggle)
  private val newListSave = listOf(openTodaysList, renameGym, HabitsAction.Config.SaveConfigDialog)
  private val todaysListSave =
    listOf(openTodaysList.copy(todayConfigMemo = todaysConfig), renameGym, HabitsAction.Config.SaveConfigDialog)
  private val listWarned = listOf(openStoredList, renameGym, HabitsAction.Config.SaveConfigDialog)
  private val editAnyway = listWarned + HabitsAction.ConfigWarning.ConfirmEditExistingConfig
  private val createInstead = listWarned + HabitsAction.ConfigWarning.CreateNewConfigInstead
  private val listDelete =
    listOf(openStoredList, renameGym, HabitsAction.ConfigDelete.RequestDeleteConfig, HabitsAction.ConfigDelete.ConfirmDeleteConfig)
  private val listSaves = listOf(newListSave, editAnyway, createInstead)
  private val allWrites = listSaves + listOf(editorSave, dayDelete, mark, listDelete)

  private val openTodaysFromFeed = openTodaysList.copy(existingMemo = todaysConfig)
  private val renameGymAgain = renameGym.copy(label = "Lifting")
  private val weights = "Weights | #habits/gym | #4CAF50, Read | #habits/read | #4CAF50"
  private val lifting = "Lifting | #habits/gym | #4CAF50, Read | #habits/read | #4CAF50"

  // region One save at a time

  @Test
  fun `when a button that writes is clicked twice then one save is sent`() =
    allWrites.forEach { actions ->
      habitsReducer.test(HabitsState()) {
        (actions + actions.last()).forEach(::send)

        assertEquals(1, allEmittedCommands.size, "${actions.last()}")
      }
    }

  @Test
  fun `when a button is clicked again after the answer closed its dialog then nothing more is written`() =
    allWrites.forEach { actions ->
      dialogTest {
        send(actions)
        repository.answer()
        send(actions.takeLast(1))

        assertEquals(1, repository.writes, "${actions.last()}")
      }
    }

  @Test
  fun `when a question is cancelled then a click on its other button does nothing`() =
    listOf(
      editAnyway to HabitsAction.ConfigWarning.DismissEditConfigWarning,
      createInstead to HabitsAction.ConfigWarning.DismissEditConfigWarning,
      listDelete to HabitsAction.ConfigDelete.CancelDeleteConfig,
      dayDelete to HabitsAction.Editor.CancelDelete,
    ).forEach { (actions, cancel) ->
      dialogTest {
        send(actions.dropLast(1) + cancel)
        val cancelled = state
        send(actions.takeLast(1))

        assertEquals(cancelled, state)
        assertEquals(0, repository.writes, "${actions.last()}")
      }
    }

  @Test
  fun `when Save of the settings is clicked twice during a slow write then one memo is written`() =
    dialogTest {
      send(newListSave + HabitsAction.Config.SaveConfigDialog)
      repository.answer()

      assertEquals(1, repository.writes)
      assertEquals(listOf("#habits/config\n\nWeights | #habits/gym | #4CAF50\nRead | #habits/read | #4CAF50\n"), newConfigs())
      assertTrue(!state.showConfigDialog)
    }

  // endregion

  // region A question over the dialog

  @Test
  fun `when Update is clicked again under the question of a fast answer then nothing is sent and a cancelled question stays away`() =
    habitsReducer.test(HabitsState()) {
      (clearedDaySave + HabitsAction.Response.DeleteNotConfirmed(saveId = 1)).forEach(::send)
      val asked = state

      send(HabitsAction.Editor.ConfirmEditor)
      assertNoEffects()
      assertState(asked)

      send(HabitsAction.Editor.CancelDelete)
      send(HabitsAction.Response.DeleteNotConfirmed(saveId = 2))
      assertState(asked.copy(deleteConfirmation = null))
    }

  @Test
  fun `when a dialog is closed or saves or lies under a question then the clicks on it are ignored`() =
    listOf(
      listOf(openMonday, HabitsAction.Editor.CloseEditor) to editorClicks + listClicks,
      listOf(openStoredList, HabitsAction.Config.CloseConfigDialog) to editorClicks + listClicks,
      editorSave to editorClicks,
      newListSave to listClicks,
      editAnyway to listClicks,
      clearedDaySave + HabitsAction.Response.DeleteNotConfirmed(saveId = 1) to editorClicks,
      listOf(openMonday, HabitsAction.Editor.RequestDelete) to editorClicks,
      listWarned to listClicks,
      listOf(openStoredList, renameGym, HabitsAction.ConfigDelete.RequestDeleteConfig) to listClicks,
    ).forEach { (actions, clicks) ->
      clicks.forEach { click ->
        habitsReducer.test(HabitsState()) {
          actions.forEach(::send)
          val reached = state
          send(click)

          assertState("$click was taken after ${actions.last()}") { this == reached && commands.isEmpty() }
        }
      }
    }

  @Test
  fun `when a dialog is closed with its question open then both are gone`() =
    listOf(
      listOf(openMonday, HabitsAction.Editor.RequestDelete, HabitsAction.Editor.CloseEditor),
      listOf(openStoredList, HabitsAction.Config.SaveConfigDialog, HabitsAction.Config.CloseConfigDialog),
      listOf(openStoredList, HabitsAction.ConfigDelete.RequestDeleteConfig, HabitsAction.Config.CloseConfigDialog),
    ).forEach { actions ->
      habitsReducer.test(HabitsState()) {
        actions.forEach(::send)

        assertState(HabitsState())
      }
    }

  // endregion

  // region One write after another

  @Test
  fun `when the settings are deleted after their slow save was cancelled then they stay deleted`() =
    assertWrittenInOrder(
      memos = stored + todaysConfig,
      first = todaysListSave,
      cancel = HabitsAction.Config.CloseConfigDialog,
      second = listOf(openTodaysFromFeed, HabitsAction.ConfigDelete.RequestDeleteConfig, HabitsAction.ConfigDelete.ConfirmDeleteConfig),
      writes = listOf("update memos/today: $weights", "delete memos/today"),
    ) {
      assertEquals(stored, repository.memos.toList())
    }

  @Test
  fun `when the settings are edited in the feed after their slow save was cancelled then the later list stays`() =
    assertWrittenInOrder(
      memos = stored + todaysConfig,
      first = todaysListSave,
      cancel = HabitsAction.Config.CloseConfigDialog,
      second =
        listOf(
          openTodaysFromFeed,
          renameGymAgain,
          HabitsAction.Config.SaveConfigDialog,
          HabitsAction.ConfigWarning.ConfirmEditExistingConfig,
        ),
      writes = listOf("update memos/today: $weights", "update memos/today: $lifting"),
    ) {
      assertEquals("#habits/config\n\n${lifting.replace(", ", "\n")}\n", repository.memos.last().content)
    }

  @Test
  fun `when a new list is created from the feed after a slow save was cancelled then it is a memo of its own and the later one`() =
    assertWrittenInOrder(
      memos = stored,
      first = newListSave,
      cancel = HabitsAction.Config.CloseConfigDialog,
      second =
        listOf(openStoredList, renameGymAgain, HabitsAction.Config.SaveConfigDialog, HabitsAction.ConfigWarning.CreateNewConfigInstead),
      writes = listOf("create: $weights", "create: $lifting"),
    ) {
      assertEquals(2, newConfigs().size)
    }

  @Test
  fun `when a day is deleted after its slow save was cancelled then it stays deleted`() =
    assertWrittenInOrder(
      memos = stored,
      first = editorSave,
      cancel = HabitsAction.Editor.CloseEditor,
      second = dayDelete,
      writes = listOf("update memos/monday: #habits/gym, #habits/read", "delete memos/monday"),
    ) {
      assertEquals(listOf(configMemo, gymOnTuesday), repository.memos.toList())
    }

  /** The first save is still reading when the dialog of the second one sends its write. */
  private fun assertWrittenInOrder(
    memos: List<Memo>,
    first: List<HabitsAction>,
    cancel: HabitsAction,
    second: List<HabitsAction>,
    writes: List<String>,
    checkEnd: DialogScope.() -> Unit,
  ) = dialogTest(memos) {
    val firstRead = repository.holdNextRead()
    send(first)
    assertEquals(1, state.runningSaveId)
    send(listOf(cancel) + second)
    assertEquals(2, state.runningSaveId)
    val secondDialog = state

    firstRead.complete(Unit)
    runCurrent()
    assertEquals(writes.take(1), repository.log)

    repository.answer()
    assertEquals(writes, repository.log)
    assertEquals(secondDialog, state)
    assertEquals(1, refreshes)

    repository.answer()
    assertEquals(HabitsState(lastSaveId = 2), state)
    assertEquals(2, refreshes)
    checkEnd()
  }

  // endregion

  // region An unchanged list

  @Test
  fun `when the settings are saved as they were opened then they close and nothing is written`() =
    listOf(emptyList(), habits).forEach { opened ->
      listOf(emptyList(), listOf(HabitsAction.Config.AddHabit)).forEach { blankRow ->
        dialogTest {
          send(listOf(openTodaysList.copy(currentConfig = opened)) + blankRow + HabitsAction.Config.SaveConfigDialog)

          assertEquals(HabitsState(), state)
          assertEquals(emptyList(), repository.log)
        }
      }
    }

  @Test
  fun `when all habits are taken out of the settings then the empty list is written`() =
    dialogTest {
      val takeOut = listOf("habit_0", "habit_1").map(HabitsAction.Config::DeleteHabit)
      send(listOf(openTodaysList) + takeOut + HabitsAction.Config.SaveConfigDialog)
      repository.answer()

      assertEquals(listOf("#habits/config\n\n"), newConfigs())
      assertTrue(!state.showConfigDialog)
    }

  @Test
  fun `when the settings are opened again during their slow save and saved without a change then the new list stays`() =
    listOf(emptyList(), habits).forEach { opened ->
      dialogTest {
        val open = openTodaysList.copy(currentConfig = opened)
        val firstRead = repository.holdNextRead()
        send(listOf(open, HabitsAction.Config.AddHabit))
        val added = state.editingHabits.last()
        send(
          listOf(
            HabitsAction.Config.UpdateHabitLabel(added.id, "Water"),
            HabitsAction.Config.SaveConfigDialog,
            HabitsAction.Config.CloseConfigDialog,
            open,
            HabitsAction.Config.SaveConfigDialog,
          ),
        )
        firstRead.complete(Unit)
        runCurrent()
        repository.answer()

        assertEquals(1, newConfigs().size)
        assertTrue(newConfigs().single().endsWith("Water | #habits/Water | #4CAF50\n"), newConfigs().single())
        assertEquals(1, repository.log.size)
      }
    }

  @Test
  fun `when the settings get their old names back after a failed save then they are written because that save can have been stored`() =
    dialogTest {
      send(newListSave)
      repository.fail()
      send(listOf(renameGym.copy(label = "Gym"), HabitsAction.Config.SaveConfigDialog))
      repository.answer()

      assertEquals(listOf("#habits/config\n\nGym | #habits/gym | #4CAF50\nRead | #habits/read | #4CAF50\n"), newConfigs())
    }

  @Test
  fun `when an older list from the feed is saved as it was opened then the warning still asks`() =
    dialogTest {
      send(listOf(openStoredList, HabitsAction.Config.SaveConfigDialog))
      assertTrue(state.showEditConfigWarning)

      send(listOf(HabitsAction.ConfigWarning.CreateNewConfigInstead))
      repository.answer()

      assertEquals(1, newConfigs().size)
    }

  // endregion

  // region The answer of a closed dialog

  @Test
  fun `when a dialog was closed before its save succeeds then the dialog opened after it stays and the memos are refreshed`() {
    val cases =
      listOf(
        listOf(HabitsAction.Editor.CloseEditor, openTuesday, setRead),
        listOf(HabitsAction.Editor.CloseEditor, openTodaysList, renameGym),
        listOf(openTuesday, setRead),
      ).map { editorSave to it } +
        listOf(
          newListSave to listOf(HabitsAction.Config.CloseConfigDialog, openTodaysList, renameGym),
          mark to listOf(HabitsAction.SingleToggle.CancelSingleHabitToggle, openMark),
        )
    cases.forEach { (save, next) ->
      dialogTest {
        send(save + next)
        val opened = state
        repository.answer()

        assertEquals(opened, state)
        assertEquals(1, refreshes)
      }
    }
  }

  @Test
  fun `when a dialog was closed before its save fails then the dialog opened after it shows no error`() =
    listOf(
      editorSave to listOf(HabitsAction.Editor.CloseEditor, openTuesday),
      newListSave to listOf(HabitsAction.Config.CloseConfigDialog, openMonday),
      mark to listOf(HabitsAction.SingleToggle.CancelSingleHabitToggle, openMonday),
    ).forEach { (save, next) ->
      dialogTest {
        send(save + next)
        val opened = state
        repository.fail()

        assertEquals(opened, state)
        assertEquals(0, refreshes)
      }
    }

  @Test
  fun `when a day was closed before its save asks to delete it then the day opened after it gets no question`() =
    dialogTest {
      val firstRead = repository.holdNextRead()
      send(clearedDaySave + listOf(HabitsAction.Editor.CloseEditor, openMonday, clearGym))
      val opened = state
      firstRead.complete(Unit)
      runCurrent()

      assertNull(state.deleteConfirmation)
      assertEquals(opened, state)
    }

  // endregion

  // region Cancel and failures

  @Test
  fun `when the warning is cancelled then the list is there as typed`() =
    dialogTest {
      send(listOf(openStoredList, renameGym, HabitsAction.Config.AddHabit))
      val typed = state
      send(listOf(HabitsAction.Config.SaveConfigDialog, HabitsAction.ConfigWarning.DismissEditConfigWarning))

      assertEquals(typed, state)
    }

  @Test
  fun `when the list cannot be saved then its dialog stays with the list and the error and a second try works`() =
    listSaves.forEach { save ->
      dialogTest {
        send(save)
        repository.fail()

        assertTrue(state.showConfigDialog && !state.showEditConfigWarning, "${save.last()}: $state")
        assertEquals(listOf("Weights", "Read"), state.editingHabits.map { it.label })
        assertEquals(HabitsDialogError.NOT_SAVED, state.dialogError)

        send(save.drop(2))
        assertNull(state.dialogError)
        repository.answer()

        assertTrue(!state.showConfigDialog && state.editingHabits.isEmpty(), "${save.last()}: $state")
        assertEquals(2, repository.writes)
        assertTrue(repository.memos.any { it.content.startsWith("#habits/config\n\nWeights | #habits/gym") })
      }
    }

  @Test
  fun `when the list cannot be deleted then its dialog stays with the list and the error and a second try works`() =
    dialogTest {
      send(listDelete)
      repository.fail()

      assertTrue(state.showConfigDialog && !state.showDeleteConfigConfirm, "$state")
      assertEquals(listOf("Weights", "Read"), state.editingHabits.map { it.label })
      assertEquals(HabitsDialogError.NOT_DELETED, state.dialogError)

      send(listDelete.drop(2))
      assertNull(state.dialogError)
      repository.answer()

      assertTrue(!state.showConfigDialog && state.editingHabits.isEmpty(), "$state")
      assertTrue(configMemo !in repository.memos)
    }

  @Test
  fun `when the marks of a new day are cleared after a failed save then Save asks to select a habit`() =
    dialogTest {
      send(listOf(openDay(LocalDate(2026, 12, 30)), setRead, HabitsAction.Editor.ConfirmEditor))
      repository.fail()
      assertEquals(HabitsDialogError.NOT_SAVED, state.dialogError)

      send(listOf(HabitsAction.Editor.ToggleHabit("#habits/read", false), HabitsAction.Editor.ConfirmEditor))

      assertEquals(HabitsDialogError.NOTHING_SELECTED, state.dialogError)
      assertTrue(state.isEditorOpen && !state.isSaving, "$state")
      assertEquals(1, repository.writes)
    }

  @Test
  fun `when a mark cannot be saved then the dialog of the matrix stays with the error and a second try works`() =
    dialogTest {
      send(mark)
      repository.fail()

      assertTrue(state.showSingleToggleConfirm, "$state")
      assertEquals(HabitsDialogError.NOT_SAVED, state.dialogError)

      send(mark.drop(1))
      assertNull(state.dialogError)
      repository.answer()

      assertTrue(!state.showSingleToggleConfirm, "$state")
      assertEquals("#habits/daily 2026-12-28\n\n#habits/gym\n#habits/read\n", repository.memos.first { it.name == "memos/monday" }.content)
    }

  // endregion

  private val editorClicks = listOf(clearGym, setRead, HabitsAction.Editor.ConfirmEditor, HabitsAction.Editor.RequestDelete)
  private val listClicks =
    listOf(
      HabitsAction.Config.AddHabit,
      renameGymAgain,
      HabitsAction.Config.UpdateHabitColor("habit_1", HabitColor(0xFF2196F3L)),
      HabitsAction.Config.DeleteHabit("habit_1"),
      HabitsAction.Config.SaveConfigDialog,
      HabitsAction.ConfigDelete.RequestDeleteConfig,
    )

  private fun openDay(date: LocalDate): HabitsAction.Editor.OpenEditor {
    val timeline = listOf(HabitsConfigEntry(monday, habits, configMemo))
    return assertNotNull(openDayAction(timeline, date, stored, clickedMemo = null))
  }

  private fun dialogTest(
    memos: List<Memo> = stored,
    block: DialogScope.() -> Unit,
  ) = runTest { DialogScope(this, memos).block() }

  /** The real feature over a repository whose writes wait. */
  private inner class DialogScope(
    private val scope: TestScope,
    private val memos: List<Memo>,
  ) {
    var refreshes = 0
    val repository = GatedRepository(memos, ::runCurrent)
    private val feature =
      createHabitsFeature(
        HabitsDependencies(
          memosRepository = repository,
          buildActivityDataUseCase = BuildActivityDataUseCase(BuildDayDataUseCase()),
          saveDailyHabitMemo = SaveDailyHabitMemoUseCase(repository) { _, _, _ -> null },
          saveHabitsConfigMemo = SaveHabitsConfigMemoUseCase(repository),
        ),
        onRefresh = { refreshes++ },
      ).also { it.launchIn(scope.backgroundScope) }
    val state: HabitsState get() = feature.state.value

    fun send(actions: List<HabitsAction>) {
      actions.forEach(feature::send)
      runCurrent()
    }

    fun runCurrent() = scope.runCurrent()

    fun newConfigs(): List<String> = repository.memos.filter { it !in memos }.map { it.content }
  }

  /** Each write waits for [answer] or [fail], the oldest one first. */
  private class GatedRepository(
    stored: List<Memo>,
    private val runCurrent: () -> Unit,
  ) : MemosRepository {
    val memos = stored.toMutableList()

    /** What was written, in the order in which the writes began. */
    val log = mutableListOf<String>()
    val writes: Int get() = log.size
    private val waiting = ArrayDeque<CompletableDeferred<Unit>>()
    private var readGate: CompletableDeferred<Unit>? = null

    /** The next read waits for the result, the reads after it do not. */
    fun holdNextRead() = CompletableDeferred<Unit>().also { readGate = it }

    fun answer() {
      waiting.removeFirst().complete(Unit)
      runCurrent()
    }

    fun fail() {
      waiting.removeFirst().completeExceptionally(IllegalStateException("Disk full"))
      runCurrent()
    }

    private suspend fun awaitAnswer(write: String) {
      log += write
      CompletableDeferred<Unit>().also { waiting += it }.await()
    }

    override suspend fun cachedMemos(): List<Memo> {
      val gate = readGate
      readGate = null
      gate?.await()
      return memos.toList()
    }

    override suspend fun listMemos(): List<Memo> = memos.toList()

    override suspend fun createMemo(content: String): Memo {
      awaitAnswer("create: ${linesOf(content)}")
      return Memo("memos/new${memos.size}", content, createTime = Clock.System.now()).also { memos += it }
    }

    override suspend fun updateMemo(
      memo: Memo,
      content: String,
    ): Memo {
      awaitAnswer("update ${memo.name}: ${linesOf(content)}")
      val updated = memo.copy(content = content)
      // A memo that is gone comes back, as in the local store.
      if (memos.none { it.name == memo.name }) memos += updated
      memos[memos.indexOfFirst { it.name == memo.name }] = updated
      return updated
    }

    override suspend fun deleteMemo(memo: Memo): String {
      awaitAnswer("delete ${memo.name}")
      memos.removeAll { it.name == memo.name }
      return memo.name
    }

    private fun linesOf(content: String) =
      content
        .lines()
        .drop(1)
        .filter { it.isNotBlank() }
        .joinToString()
  }
}
