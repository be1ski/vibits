package space.be1ski.vibits.feature.habits.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.di.HabitsDependencies
import space.be1ski.vibits.feature.habits.di.createHabitsFeature
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.action.openDayAction
import space.be1ski.vibits.feature.habits.presentation.reducer.habitsReducer
import space.be1ski.vibits.feature.habits.presentation.state.HabitsDialogError
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The dialogs of the habits while a save runs, after it failed and after they were closed before its answer. */
@OptIn(ExperimentalCoroutinesApi::class)
class HabitDialogSavesTest {
  private val monday = LocalDate(2026, 12, 28)
  private val tuesday = LocalDate(2026, 12, 29)
  private val habits = listOf(HabitConfig("gym", "Gym"), HabitConfig("read", "Read"))
  private val list = habitList("2026-12-20T08:00:00Z", "gym" to "Gym", "read" to "Read")
  private val stored = journal(lists = listOf(list), days = listOf(day("2026-12-28", "gym"), day("2026-12-29", "gym")))

  private val openMonday = openDay(monday)
  private val openTuesday = openDay(tuesday)
  private val clearGym = HabitsAction.Editor.ToggleHabit("gym", false)
  private val setRead = HabitsAction.Editor.ToggleHabit("read", true)
  private val clearRead = setRead.copy(checked = false)
  private val openSettings = HabitsAction.Config.OpenConfigDialog(stored, "alice", list = null)
  private val openStoredList = openSettings.copy(list = list)
  private val renameGym = HabitsAction.Config.UpdateHabitLabel("habit_0", "Weights")
  private val renameGymAgain = renameGym.copy(label = "Lifting")
  private val openMark = HabitsAction.SingleToggle.RequestSingleHabitToggle(openMonday.day, "read", "Read", habits, "alice")

  private val editorSave = listOf(openMonday, setRead, HabitsAction.Editor.ConfirmEditor)
  private val clearedDaySave = listOf(openMonday, clearGym, HabitsAction.Editor.ConfirmEditor)
  private val mark = listOf(openMark, HabitsAction.SingleToggle.ConfirmSingleHabitToggle)
  private val listSave = listOf(openSettings, renameGym, HabitsAction.Config.SaveConfigDialog)
  private val listWarned = listOf(openStoredList, renameGym, HabitsAction.Config.SaveConfigDialog)
  private val editAnyway = listWarned + HabitsAction.ConfigWarning.ConfirmEditExistingConfig
  private val createInstead = listWarned + HabitsAction.ConfigWarning.CreateNewConfigInstead
  private val listDelete =
    listOf(openStoredList, renameGym, HabitsAction.ConfigDelete.RequestDeleteConfig, HabitsAction.ConfigDelete.ConfirmDeleteConfig)
  private val listSaves = listOf(listSave, editAnyway, createInstead)
  private val allWrites = listSaves + listOf(editorSave, clearedDaySave, mark, listDelete)

  private val reducer = habitsReducer(newId = { "id" }, clock = clockAt("2027-01-05T08:00:00Z"))

  // region One save at a time

  @Test
  fun `when a button that writes is clicked twice then one save is sent`() =
    allWrites.forEach { actions ->
      reducer.test(HabitsState()) {
        (actions + actions.last()).forEach(::send)

        assertEquals(1, allEmittedCommands.size, "${actions.last()}")
      }
    }

  @Test
  fun `when a button is clicked again after the answer closed its dialog then nothing more is sent`() =
    allWrites.forEach { actions ->
      dialogTest {
        send(actions)
        journal.answer(isWritten = true)
        send(actions.takeLast(1))

        assertEquals(1, journal.sent.size, "${actions.last()}")
      }
    }

  @Test
  fun `when a question is cancelled then a click on its other button does nothing`() =
    listOf(
      editAnyway to HabitsAction.ConfigWarning.DismissEditConfigWarning,
      createInstead to HabitsAction.ConfigWarning.DismissEditConfigWarning,
      listDelete to HabitsAction.ConfigDelete.CancelDeleteConfig,
    ).forEach { (actions, cancel) ->
      dialogTest {
        send(actions.dropLast(1) + cancel)
        val cancelled = state
        send(actions.takeLast(1))

        assertEquals(cancelled, state)
        assertEquals(0, journal.sent.size, "${actions.last()}")
      }
    }

  // endregion

  // region A question over the dialog

  @Test
  fun `when a dialog is closed or saves or lies under a question then the clicks on it are ignored`() =
    listOf(
      listOf(openMonday, HabitsAction.Editor.CloseEditor) to editorClicks + listClicks,
      listOf(openStoredList, HabitsAction.Config.CloseConfigDialog) to editorClicks + listClicks,
      editorSave to editorClicks,
      listSave to listClicks,
      editAnyway to listClicks,
      clearedDaySave to editorClicks,
      listWarned to listClicks,
      listOf(openStoredList, renameGym, HabitsAction.ConfigDelete.RequestDeleteConfig) to listClicks,
    ).forEach { (actions, clicks) ->
      clicks.forEach { click ->
        reducer.test(HabitsState()) {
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
      listOf(openStoredList, HabitsAction.Config.SaveConfigDialog, HabitsAction.Config.CloseConfigDialog),
      listOf(openStoredList, HabitsAction.ConfigDelete.RequestDeleteConfig, HabitsAction.Config.CloseConfigDialog),
    ).forEach { actions ->
      reducer.test(HabitsState()) {
        actions.forEach(::send)

        assertState(HabitsState())
      }
    }

  // endregion

  // region One write after another

  @Test
  fun `when a dialog saves while the save of a cancelled one runs then its change waits for the end of the first`() =
    listOf(
      Triple(listSave, HabitsAction.Config.CloseConfigDialog, listDelete),
      Triple(listSave, HabitsAction.Config.CloseConfigDialog, listOf(openStoredList, renameGymAgain) + editAnyway.drop(2)),
      Triple(editorSave, HabitsAction.Editor.CloseEditor, clearedDaySave),
      Triple(mark, HabitsAction.SingleToggle.CancelSingleHabitToggle, editorSave),
    ).forEach { (first, cancel, second) ->
      dialogTest {
        send(first + cancel + second)
        assertEquals(2, state.runningSaveId)
        assertEquals(1, journal.sent.size)
        val secondDialog = state

        journal.answer(isWritten = true)
        assertEquals(2, journal.sent.size)
        assertEquals(secondDialog, state)
        assertEquals(1, refreshes)

        journal.answer(isWritten = true)
        assertEquals(HabitsState(lastSaveId = 2), state)
        assertEquals(2, refreshes)
      }
    }

  // endregion

  // region Whose journal

  @Test
  fun `when the account or the mode changes under an open dialog then its change still names the journal it was opened on`() =
    allWrites.forEach { actions ->
      dialogTest {
        send(actions.dropLast(1))
        journals.enter(AppMode.OFFLINE)
        send(actions.takeLast(1))

        assertEquals(emptyList(), journal.sent)
        assertEquals("alice", offlineJournal.sent.single().second, "${actions.last()}")

        offlineJournal.answer(isWritten = false)
        val expected = if (actions == listDelete) HabitsDialogError.NOT_DELETED else HabitsDialogError.NOT_SAVED
        assertEquals(expected, state.dialogError, "${actions.last()}")
      }
    }

  @Test
  fun `when a dialog is opened after another one then its change names its own journal`() =
    dialogTest {
      send(editorSave.dropLast(1) + openSettings.copy(owner = "bob") + listSave.drop(1))

      assertEquals("bob", journal.sent.single().second)
    }

  // endregion

  // region An unchanged list

  @Test
  fun `when the settings are saved as they were opened then they close and nothing is sent`() =
    listOf(stored, emptyJournal).forEach { opened ->
      listOf(emptyList(), listOf(HabitsAction.Config.AddHabit)).forEach { blankRow ->
        dialogTest {
          send(listOf(openSettings.copy(journal = opened)) + blankRow + HabitsAction.Config.SaveConfigDialog)

          assertEquals(HabitsState(), state)
          assertEquals(emptyList(), journal.sent)
        }
      }
    }

  @Test
  fun `when all habits are taken out of the settings then the empty list is sent`() =
    dialogTest {
      val takeOut = listOf("habit_0", "habit_1").map(HabitsAction.Config::DeleteHabit)
      send(listOf(openSettings) + takeOut + HabitsAction.Config.SaveConfigDialog)
      assertEquals(emptyList(), sentList().habits)

      journal.answer(isWritten = true)
      assertTrue(!state.showConfigDialog)
    }

  @Test
  fun `when the settings get their old names back after a failed save then they are sent because that save can have been stored`() =
    dialogTest {
      send(listSave)
      journal.answer(isWritten = false)
      send(listOf(renameGym.copy(label = "Gym"), HabitsAction.Config.SaveConfigDialog))

      assertEquals(list.habits, sentList().habits)
    }

  @Test
  fun `when a list from the feed is edited anyway as it was opened then it closes and nothing is sent unless a save failed`() =
    dialogTest {
      val editUnchanged = listOf(openStoredList, HabitsAction.Config.SaveConfigDialog, HabitsAction.ConfigWarning.ConfirmEditExistingConfig)
      send(editUnchanged)
      assertEquals(HabitsState(), state)
      assertEquals(emptyList(), journal.sent)

      send(editAnyway)
      journal.answer(isWritten = false)
      send(listOf(renameGym.copy(label = "Gym")) + editUnchanged.drop(1))
      assertEquals(list.habits, sentList().habits)
    }

  @Test
  fun `when an older list from the feed is saved as it was opened then the warning still asks`() =
    dialogTest {
      send(listOf(openStoredList, HabitsAction.Config.SaveConfigDialog))
      assertTrue(state.showEditConfigWarning)

      send(listOf(HabitsAction.ConfigWarning.CreateNewConfigInstead))

      assertEquals(list.habits, sentList().habits)
    }

  // endregion

  // region The answer of a closed dialog

  @Test
  fun `when a dialog was closed before its save is answered then the dialog opened after it stays and the feed is refreshed`() {
    val cases =
      listOf(
        listOf(HabitsAction.Editor.CloseEditor, openTuesday, setRead),
        listOf(HabitsAction.Editor.CloseEditor, openSettings, renameGym),
        listOf(openTuesday, setRead),
      ).map { editorSave to it } +
        listOf(
          listSave to listOf(HabitsAction.Config.CloseConfigDialog, openSettings, renameGym),
          listSave to listOf(HabitsAction.Config.CloseConfigDialog, openMonday),
          mark to listOf(HabitsAction.SingleToggle.CancelSingleHabitToggle, openMark),
          mark to listOf(HabitsAction.SingleToggle.CancelSingleHabitToggle, openMonday),
        )
    listOf(true, false).forEach { isWritten ->
      cases.forEach { (save, next) ->
        dialogTest {
          send(save + next)
          val opened = state
          journal.answer(isWritten)

          assertEquals(opened, state)
          assertEquals(1, refreshes)
        }
      }
    }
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
        journal.answer(isWritten = false)

        assertTrue(state.showConfigDialog && !state.showEditConfigWarning, "${save.last()}: $state")
        assertEquals(listOf("Weights", "Read"), state.editingHabits.map { it.label })
        assertEquals(HabitsDialogError.NOT_SAVED, state.dialogError)

        send(save.drop(2))
        assertNull(state.dialogError)
        assertEquals(listOf("gym" to "Weights", "read" to "Read"), sentList().habits.map { it.id to it.label })
        journal.answer(isWritten = true)

        assertTrue(!state.showConfigDialog && state.editingHabits.isEmpty(), "${save.last()}: $state")
        assertEquals(2, journal.sent.size)
      }
    }

  @Test
  fun `when the list cannot be deleted then its dialog stays with the list and the error and a second try works`() =
    dialogTest {
      send(listDelete)
      journal.answer(isWritten = false)

      assertTrue(state.showConfigDialog && !state.showDeleteConfigConfirm, "$state")
      assertEquals(listOf("Weights", "Read"), state.editingHabits.map { it.label })
      assertEquals(HabitsDialogError.NOT_DELETED, state.dialogError)

      send(listDelete.drop(2))
      assertNull(state.dialogError)
      assertIs<DeleteHabitList>(journal.sent.last().first)
      journal.answer(isWritten = true)

      assertTrue(!state.showConfigDialog && state.editingHabits.isEmpty(), "$state")
    }

  @Test
  fun `when the marks of a new day are cleared after a failed save then they are sent as they stand now`() =
    dialogTest {
      send(listOf(openDay(LocalDate(2026, 12, 30)), setRead, HabitsAction.Editor.ConfirmEditor))
      journal.answer(isWritten = false)
      assertEquals(HabitsDialogError.NOT_SAVED, state.dialogError)

      send(listOf(clearRead, HabitsAction.Editor.ConfirmEditor))
      assertEquals(listOf(Mark("read", done = false)), assertIs<SetMarks>(journal.sent.last().first).marks)
      journal.answer(isWritten = true)

      assertTrue(!state.isEditorOpen, "$state")
    }

  @Test
  fun `when a mark cannot be saved then the dialog of the matrix stays with the error and a second try works`() =
    dialogTest {
      send(mark)
      journal.answer(isWritten = false)

      assertTrue(state.showSingleToggleConfirm, "$state")
      assertEquals(HabitsDialogError.NOT_SAVED, state.dialogError)

      send(mark.drop(1))
      assertNull(state.dialogError)
      journal.answer(isWritten = true)

      assertTrue(!state.showSingleToggleConfirm, "$state")
      assertEquals(List(2) { listOf(Mark("read", done = true)) }, journal.sent.map { (command, _) -> assertIs<SetMarks>(command).marks })
    }

  // endregion

  private val editorClicks = listOf(clearGym, setRead, HabitsAction.Editor.ConfirmEditor)
  private val listClicks =
    listOf(
      HabitsAction.Config.AddHabit,
      renameGymAgain,
      HabitsAction.Config.UpdateHabitColor("habit_1", HabitColor(0xFF2196F3L)),
      HabitsAction.Config.DeleteHabit("habit_1"),
      HabitsAction.Config.SaveConfigDialog,
      HabitsAction.ConfigDelete.RequestDeleteConfig,
    )

  private fun openDay(date: LocalDate): HabitsAction.Editor.OpenEditor = assertNotNull(openDayAction(stored, "alice", date, TimeZone.UTC))

  private fun dialogTest(block: DialogScope.() -> Unit) = runTest { DialogScope(this).block() }

  /** The real feature over journals whose writes wait. */
  private inner class DialogScope(
    private val scope: TestScope,
  ) {
    var refreshes = 0
    val journal = GatedJournal(::runCurrent)
    val offlineJournal = GatedJournal(::runCurrent)
    val journals = FakeJournals(of = { mode -> if (mode == AppMode.OFFLINE) offlineJournal else journal })
    private var ids = 0
    private val feature =
      createHabitsFeature(
        HabitsDependencies(
          buildActivityDataUseCase = BuildActivityDataUseCase(BuildDayDataUseCase()),
          journals = journals,
          newId = { "id ${++ids}" },
          clock = clockAt("2027-01-05T08:00:00Z"),
        ),
        onRefresh = { refreshes++ },
      ).also { it.launchIn(scope.backgroundScope) }
    val state: HabitsState get() = feature.state.value

    fun send(actions: List<HabitsAction>) {
      actions.forEach(feature::send)
      runCurrent()
    }

    fun runCurrent() = scope.runCurrent()

    fun sentList(): PutHabitList = assertIs(journal.sent.last().first)
  }

  /** Each change waits for its [answer], the oldest one first. */
  private class GatedJournal(
    private val runCurrent: () -> Unit,
  ) : JournalRepository by FakeJournalRepository() {
    /** Each change and its owner, in the order in which they came. */
    val sent = mutableListOf<Pair<Command, String?>>()
    private val waiting = ArrayDeque<CompletableDeferred<Boolean>>()

    override suspend fun send(
      command: Command,
      owner: String?,
    ): Boolean {
      sent += command to owner
      return CompletableDeferred<Boolean>().also { waiting += it }.await()
    }

    fun answer(isWritten: Boolean) {
      waiting.removeFirst().complete(isWritten)
      runCurrent()
    }
  }
}
