package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.action.openDayAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsSendEffectHandler
import space.be1ski.vibits.feature.habits.presentation.state.HabitsDialogError
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.di.bridgeTo
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeStatefulMemosRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** What the clicks in the editor of a day leave in its memos, also when one of two cannot be written. */
class HabitSavesOverMemosTest {
  private val date = LocalDate(2026, 1, 30)

  private fun createHandler(repository: MemosRepository) = HabitsSendEffectHandler(FakeJournals(of = { bridgeTo(repository) }))

  @Test
  fun `when the second of two writes fails then the editor stays open with the error and saving again finishes the change`() =
    runTest {
      val repository = repositoryWithGymInTwoMemos().apply { failingUpdate = "memos/2" }
      val handler = createHandler(repository)
      val unchecked = handler.play(HabitsState(), openDay(repository), HabitsAction.Editor.ToggleHabit("gym", false))
      val saving = testHabitsReducer.invoke(HabitsAction.Editor.ConfirmEditor, unchecked)

      val actions = handler(assertIs<HabitsEffect.Send>(saving.effects.commands.single())).toList()
      val failed = actions.fold(saving.state, ::reduce)

      assertEquals(
        listOf<HabitsAction>(HabitsAction.Response.NotSaved(saveId = 1, HabitsDialogError.NOT_SAVED)),
        actions,
      )
      assertEquals("#habits/daily 2026-01-30\n\n", repository.memo("memos/1").content)
      assertEquals(HabitsDialogError.NOT_SAVED, failed.dialogError)
      assertTrue(failed.isEditorOpen)

      repository.failingUpdate = null
      handler.play(failed, HabitsAction.Editor.ConfirmEditor)

      assertEquals("#habits/daily 2026-01-30\n\n", repository.memo("memos/1").content)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/read\n", repository.memo("memos/2").content)
    }

  @Test
  fun `when single toggle is confirmed twice then the mark stays set`() =
    runTest {
      val repository = FakeStatefulMemosRepository()
      val handler = createHandler(repository)
      val day =
        ContributionDay(
          date = date,
          count = 0,
          totalHabits = 1,
          completionRatio = 0f,
          habitStatuses = listOf(HabitStatus("exercise", "Exercise", done = false)),
          day = null,
          inRange = true,
        )
      val state = HabitsState(dialogOwner = "offline", singleToggleDay = day, singleToggleHabitTag = "exercise")

      val actions =
        List(2) { testHabitsReducer.invoke(HabitsAction.SingleToggle.ConfirmSingleHabitToggle, state).effects.commands }
          .flatten()
          .filterIsInstance<HabitsEffect.Send>()
          .flatMap { handler(it).toList() }

      assertEquals("#habits/daily 2026-01-30\n\n#habits/exercise\n", repository.memos.single().content)
      assertEquals(
        List(2) { HabitsAction.Response.Saved(saveId = 1) },
        actions,
      )
    }

  @Test
  fun `when the other memo of the day is gone at Save then the memo of the last mark is deleted`() =
    runTest {
      val repository = repositoryWithGymAndRead()
      val handler = createHandler(repository)
      val unchecked = handler.play(HabitsState(), openDay(repository), toggleGym(false))
      repository.deleteMemo(repository.memo("memos/2"))

      val saved = handler.play(unchecked, HabitsAction.Editor.ConfirmEditor)

      assertEquals(emptyList(), repository.memos)
      assertFalse(saved.isEditorOpen)
    }

  @Test
  fun `when the only done habit is unchecked then Save deletes the memo of the day at once and closes the editor`() =
    runTest {
      val repository = repositoryWithGym()

      val saved = createHandler(repository).play(HabitsState(), openDay(repository), toggleGym(false), HabitsAction.Editor.ConfirmEditor)

      assertEquals(emptyList(), repository.memos)
      assertFalse(saved.isEditorOpen || saved.isSaving)
    }

  @Test
  fun `when the memo has text of its own besides the mark then Save leaves it with that text`() =
    runTest {
      val repository = FakeStatefulMemosRepository(gymMemoWithText)

      val saved = createHandler(repository).play(HabitsState(), openDay(repository), toggleGym(false), HabitsAction.Editor.ConfirmEditor)

      assertEquals("#habits/daily 2026-01-30\n\nknee hurts\n", repository.memos.single().content)
      assertFalse(saved.isEditorOpen || saved.isSaving)
    }

  @Test
  fun `when a mark arrives between the opening and Save then the memo stays with that mark`() =
    runTest {
      val repository = repositoryWithGym()
      val handler = createHandler(repository)
      val unchecked = handler.play(HabitsState(), openDay(repository), toggleGym(false))
      repository.updateMemo(repository.memos.single(), "#habits/daily 2026-01-30\n\n#habits/gym\n#habits/read\n")

      val saved = handler.play(unchecked, HabitsAction.Editor.ConfirmEditor)

      assertEquals("#habits/daily 2026-01-30\n\n#habits/read\n", repository.memos.single().content)
      assertFalse(saved.isEditorOpen)
    }

  @Test
  fun `when the delete fails then the editor stays with the error`() =
    runTest {
      val repository = repositoryWithGym().apply { failingDelete = "memos/1" }

      val failed = createHandler(repository).play(HabitsState(), openDay(repository), toggleGym(false), HabitsAction.Editor.ConfirmEditor)

      assertEquals(HabitsDialogError.NOT_SAVED, failed.dialogError)
      assertTrue(failed.isEditorOpen && !failed.isSaving)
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
          HabitsAction.Editor.ToggleHabit("gym", false),
          HabitsAction.Editor.ToggleHabit("read", false),
          HabitsAction.Editor.ConfirmEditor,
        )
      assertEquals(mapOf("gym" to false, "read" to false), failed.editorSelections)

      repository.failingUpdate = null
      val saved = handler.play(failed, HabitsAction.Editor.ToggleHabit("gym", true), HabitsAction.Editor.ConfirmEditor)

      assertEquals("#habits/daily 2026-01-30\n\n#habits/gym\n", repository.memo("memos/1").content)
      assertEquals("#habits/daily 2026-01-30\n\n", repository.memo("memos/2").content)
      assertFalse(saved.isEditorOpen)
    }

  @Test
  fun `when a partly failed save is repeated then a mark that a sync brought stays`() =
    runTest {
      val repository = repositoryWithGymAndRead().apply { failingUpdate = "memos/2" }
      val handler = createHandler(repository)
      val opened = assertNotNull(openDayAction(journalOf(repository.memos).copy(lists = gymReadAndWater), "offline", date, TimeZone.UTC))
      val unchecked =
        handler.play(
          HabitsState(),
          opened,
          HabitsAction.Editor.ToggleHabit("gym", false),
          HabitsAction.Editor.ToggleHabit("read", false),
        )
      repository.updateMemo(repository.memo("memos/1"), "#habits/daily 2026-01-30\n\n#habits/gym\n#habits/water\n")
      val failed = handler.play(unchecked, HabitsAction.Editor.ConfirmEditor)
      assertEquals(HabitsDialogError.NOT_SAVED, failed.dialogError)

      repository.failingUpdate = null
      val saved = handler.play(failed, HabitsAction.Editor.ConfirmEditor)

      assertEquals("#habits/daily 2026-01-30\n\n#habits/water\n", repository.memo("memos/1").content)
      assertEquals("#habits/daily 2026-01-30\n\n", repository.memo("memos/2").content)
      assertFalse(saved.isEditorOpen)
    }

  @Test
  fun `when the mark reached the other memo after the opening then a repeated save removes it there too`() =
    runTest {
      val repository = repositoryWithGymAndRead()
      val handler = createHandler(repository)
      val unchecked = handler.play(HabitsState(), openDay(repository), HabitsAction.Editor.ToggleHabit("gym", false))
      repository.updateMemo(repository.memo("memos/2"), "#habits/daily 2026-01-30\n\n#habits/gym\n#habits/read\n")
      repository.failingUpdate = "memos/2"
      val failed = handler.play(unchecked, HabitsAction.Editor.ConfirmEditor)
      assertEquals(HabitsDialogError.NOT_SAVED, failed.dialogError)

      repository.failingUpdate = null
      val saved = handler.play(failed, HabitsAction.Editor.ConfirmEditor)

      assertEquals("#habits/daily 2026-01-30\n\n", repository.memo("memos/1").content)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/read\n", repository.memo("memos/2").content)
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
          HabitsAction.Editor.ToggleHabit("gym", false),
          HabitsAction.Editor.ToggleHabit("gym", true),
          HabitsAction.Editor.ConfirmEditor,
        )

      assertFalse(saved.isEditorOpen || saved.isSaving)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/gym\n", repository.memos.single().content)
    }

  @Test
  fun `when the answer for a closed day arrives under the editor of another day then that editor still saves`() =
    runTest {
      val repository =
        FakeStatefulMemosRepository(gymMemoWithText).apply { createMemo("#habits/daily 2026-01-31\n\n#habits/read\n") }
      val handler = createHandler(repository)
      val nextDay = assertNotNull(openDayAction(journalOf(repository.memos), "offline", LocalDate(2026, 1, 31), TimeZone.UTC))
      val unchecked = handler.play(HabitsState(), openDay(repository), toggleGym(false))
      val saving = testHabitsReducer.invoke(HabitsAction.Editor.ConfirmEditor, unchecked)
      val clicked =
        handler.play(saving.state, HabitsAction.Editor.CloseEditor, nextDay, HabitsAction.Editor.ToggleHabit("read", false))

      val lateAnswer = handler(assertIs<HabitsEffect.Send>(saving.effects.commands.single())).toList()
      val saved = handler.play(lateAnswer.fold(clicked, ::reduce), HabitsAction.Editor.ConfirmEditor)

      assertEquals(listOf("memos/1"), repository.memos.map { it.name })
      assertFalse(saved.isEditorOpen)
    }

  @Test
  fun `when a memo with a habit clicked on and off arrives under the editor then the habit stays marked in it`() =
    runTest {
      listOf("#habits/daily 2026-01-30\n\n#habits/gym\n#habits/read\n", "#habits/daily 2026-01-30\n\n#habits/gym\n").forEach { arrived ->
        val repository = FakeStatefulMemosRepository()
        val handler = createHandler(repository)
        val clicked = handler.play(HabitsState(), openDayWithoutMemo(), toggleGym(true), toggleGym(false))
        repository.createMemo(arrived)

        val saved = handler.play(clicked, HabitsAction.Editor.ConfirmEditor)

        assertEquals(HabitsDialogError.NOTHING_SELECTED, saved.dialogError)
        assertEquals(arrived, repository.memos.single().content)
      }
    }

  @Test
  fun `when a mark arrives under the editor of a day then a habit clicked on and off stays marked and another change is saved`() =
    runTest {
      val repository = repositoryWithGym()
      val handler = createHandler(repository)
      val opened = assertNotNull(openDayAction(journalOf(repository.memos).copy(lists = gymReadAndWater), "offline", date, TimeZone.UTC))
      val clicks = listOf(true, false).map { HabitsAction.Editor.ToggleHabit("read", it) }
      val clicked = handler.play(HabitsState(), opened, *clicks.toTypedArray())
      repository.updateMemo(repository.memos.single(), "#habits/daily 2026-01-30\n\n#habits/gym\n#habits/read\n")

      val saved = handler.play(clicked, toggleGym(false), HabitsAction.Editor.ConfirmEditor)

      assertEquals("#habits/daily 2026-01-30\n\n#habits/read\n", repository.memos.single().content)
      assertFalse(saved.isEditorOpen || saved.isSaving)
    }

  @Test
  fun `when a mark set by a partly failed save is cleared again then the next save removes it`() =
    runTest {
      val repository = FakeStatefulMemosRepository().apply { failingUpdate = "memos/2" }
      listOf("water", "read").forEach { repository.createMemo("#habits/daily 2026-01-30\n\n#habits/$it\n") }
      val handler = createHandler(repository)
      val opened = assertNotNull(openDayAction(journalOf(repository.memos).copy(lists = gymReadAndWater), "offline", date, TimeZone.UTC))
      val clearedRead = HabitsAction.Editor.ToggleHabit("read", false)
      val failed = handler.play(HabitsState(), opened, toggleGym(true), clearedRead, HabitsAction.Editor.ConfirmEditor)
      assertEquals(HabitsDialogError.NOT_SAVED, failed.dialogError)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/water\n#habits/gym\n", repository.memo("memos/1").content)

      repository.failingUpdate = null
      val saved = handler.play(failed, toggleGym(false), HabitsAction.Editor.ConfirmEditor)

      assertEquals("#habits/daily 2026-01-30\n\n#habits/water\n", repository.memo("memos/1").content)
      assertEquals("#habits/daily 2026-01-30\n\n", repository.memo("memos/2").content)
      assertFalse(saved.isEditorOpen || saved.isSaving)
    }

  @Test
  fun `when a habit is clicked on and off on a day that is still empty then Save shows the message and the editor stays open`() =
    runTest {
      val repository = FakeStatefulMemosRepository()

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
      assertEquals(emptyList(), repository.memos)
    }

  @Test
  fun `when the clicked habit has arrived with a sync on a day opened without a memo then Save closes the editor`() =
    runTest {
      val repository = FakeStatefulMemosRepository()
      val handler = createHandler(repository)
      val clicked = handler.play(HabitsState(), openDayWithoutMemo(), toggleGym(true))
      repository.createMemo("#habits/daily 2026-01-30\n\n#habits/gym\n")

      val saved = handler.play(clicked, HabitsAction.Editor.ConfirmEditor)

      assertFalse(saved.isEditorOpen || saved.isSaving)
      assertEquals(null, saved.dialogError)
      assertEquals("#habits/daily 2026-01-30\n\n#habits/gym\n", repository.memos.single().content)
    }

  private fun toggleGym(checked: Boolean) = HabitsAction.Editor.ToggleHabit("gym", checked)

  private fun reduce(
    state: HabitsState,
    action: HabitsAction,
  ): HabitsState = testHabitsReducer.invoke(action, state).state

  private val gymMemo = Memo(name = "memos/1", content = "#habits/daily 2026-01-30\n\n#habits/gym\n")

  private val gymMemoWithText = gymMemo.copy(content = "#habits/daily 2026-01-30\n\n#habits/gym\nknee hurts\n")

  private fun repositoryWithGymAndRead() =
    FakeStatefulMemosRepository(gymMemo, Memo(name = "memos/2", content = "#habits/daily 2026-01-30\n\n#habits/read\n"))

  private fun repositoryWithGymInTwoMemos() =
    FakeStatefulMemosRepository(gymMemo, Memo(name = "memos/2", content = "#habits/daily 2026-01-30\n\n#habits/gym\n#habits/read\n"))

  private fun repositoryWithGym() = FakeStatefulMemosRepository(gymMemo)

  private fun FakeStatefulMemosRepository.memo(name: String): Memo = memos.single { it.name == name }

  private fun openDay(repository: FakeStatefulMemosRepository): HabitsAction.Editor.OpenEditor =
    assertNotNull(openDayAction(journalOf(repository.memos), "offline", date, TimeZone.UTC))

  private val gymReadAndWater =
    listOf(habitList("2026-01-30T00:00:00Z", "gym" to "gym", "read" to "read", "water" to "water"))

  private fun openDayWithoutMemo(): HabitsAction.Editor.OpenEditor =
    assertNotNull(openDayAction(journal(lists = gymReadAndWater), "offline", date, TimeZone.UTC))

  /** Sends [actions] one after another; the writes each of them asks for run and answer before the next one. */
  private suspend fun HabitsSendEffectHandler.play(
    state: HabitsState,
    vararg actions: HabitsAction,
  ): HabitsState =
    actions.fold(state) { current, action ->
      val (next, effects) = testHabitsReducer.invoke(action, current)
      effects.commands
        .filterIsInstance<HabitsEffect.Send>()
        .flatMap { this(it).toList() }
        .fold(next, ::reduce)
    }
}
