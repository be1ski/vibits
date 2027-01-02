package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.action.openDayAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsSendEffectHandler
import space.be1ski.vibits.feature.habits.presentation.state.HabitsDialogError
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.di.StoredJournal
import space.be1ski.vibits.feature.homescreen.di.storedJournal
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** What the clicks in the editor of a day leave in the journal, also when a write fails or another device changes the day. */
class HabitSavesTest {
  private val date = LocalDate(2026, 1, 30)
  private val lists = listOf(habitList("2026-01-30T00:00:00Z", "gym" to "gym", "read" to "read", "water" to "water"))

  @Test
  fun `when the write fails then the editor stays open with the error and saving again finishes the change`() =
    runTest {
      val journal = journalWith("gym", "read").apply { fail() }
      val unchecked = journal.play(HabitsState(), open(journal), toggle("gym", false))
      val saving = testHabitsReducer.invoke(HabitsAction.Editor.ConfirmEditor, unchecked)

      val actions = journal.handler()(assertIs<HabitsEffect.Send>(saving.effects.commands.single())).toList()
      val failed = actions.fold(saving.state, ::reduce)

      assertEquals(listOf<HabitsAction>(HabitsAction.Response.NotSaved(saveId = 1, HabitsDialogError.NOT_SAVED)), actions)
      assertEquals(listOf(day("2026-01-30", "gym", "read")), journal.stored.days)
      assertEquals(HabitsDialogError.NOT_SAVED, failed.dialogError)
      assertTrue(failed.isEditorOpen && !failed.isSaving)

      journal.recover()
      val saved = journal.play(failed, HabitsAction.Editor.ConfirmEditor)

      assertEquals(listOf(day("2026-01-30", "read")), journal.stored.days)
      assertFalse(saved.isEditorOpen)
    }

  @Test
  fun `when single toggle is confirmed twice then the mark stays set`() =
    runTest {
      val journal = journalWith()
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
      val state = HabitsState(dialogOwner = OWNER, singleToggleDay = day, singleToggleHabitId = "exercise")

      val actions =
        List(2) { testHabitsReducer.invoke(HabitsAction.SingleToggle.ConfirmSingleHabitToggle, state).effects.commands }
          .flatten()
          .filterIsInstance<HabitsEffect.Send>()
          .flatMap { journal.handler()(it).toList() }

      assertEquals(listOf(day("2026-01-30", "exercise")), journal.stored.days)
      assertEquals(List(2) { HabitsAction.Response.Saved(saveId = 1) }, actions)
    }

  @Test
  fun `when the only done habit is unchecked then Save removes the day at once and closes the editor`() =
    runTest {
      val journal = journalWith("gym")

      val saved = journal.play(HabitsState(), open(journal), toggle("gym", false), HabitsAction.Editor.ConfirmEditor)

      assertEquals(emptyList(), journal.stored.days)
      assertFalse(saved.isEditorOpen || saved.isSaving)
    }

  @Test
  fun `when a mark arrives between the opening and Save then the day stays with that mark`() =
    runTest {
      val journal = journalWith("gym")
      val unchecked = journal.play(HabitsState(), open(journal), toggle("gym", false))
      journal.receive("read")

      val saved = journal.play(unchecked, HabitsAction.Editor.ConfirmEditor)

      assertEquals(listOf(day("2026-01-30", "read")), journal.stored.days)
      assertFalse(saved.isEditorOpen)
    }

  @Test
  fun `when a mark removed by a failed save is set again then the next save stores it`() =
    runTest {
      val journal = journalWith("gym", "read").apply { fail() }
      val failed =
        journal.play(HabitsState(), open(journal), toggle("gym", false), toggle("read", false), HabitsAction.Editor.ConfirmEditor)
      assertEquals(mapOf("gym" to false, "read" to false), failed.editorSelections)

      journal.recover()
      val saved = journal.play(failed, toggle("gym", true), HabitsAction.Editor.ConfirmEditor)

      assertEquals(listOf(Mark("gym", done = true), Mark("read", done = false)), journal.lastMarks())
      assertEquals(listOf(day("2026-01-30", "gym")), journal.stored.days)
      assertFalse(saved.isEditorOpen)
    }

  @Test
  fun `when a failed save is repeated then a mark that came in between stays`() =
    runTest {
      val journal = journalWith("gym", "read")
      val unchecked = journal.play(HabitsState(), openWithList(journal), toggle("gym", false), toggle("read", false))
      journal.receive("water")
      journal.fail()
      val failed = journal.play(unchecked, HabitsAction.Editor.ConfirmEditor)
      assertEquals(HabitsDialogError.NOT_SAVED, failed.dialogError)

      journal.recover()
      val saved = journal.play(failed, HabitsAction.Editor.ConfirmEditor)

      assertEquals(listOf(day("2026-01-30", "water")), journal.stored.days)
      assertFalse(saved.isEditorOpen)
    }

  @Test
  fun `when a mark set by a failed save is cleared again then the next save leaves it out`() =
    runTest {
      val journal = journalWith("water", "read").apply { fail() }
      val failed =
        journal.play(HabitsState(), openWithList(journal), toggle("gym", true), toggle("read", false), HabitsAction.Editor.ConfirmEditor)
      assertEquals(HabitsDialogError.NOT_SAVED, failed.dialogError)

      journal.recover()
      val saved = journal.play(failed, toggle("gym", false), HabitsAction.Editor.ConfirmEditor)

      assertEquals(listOf(Mark("gym", done = false), Mark("read", done = false)), journal.lastMarks())
      assertEquals(listOf(day("2026-01-30", "water")), journal.stored.days)
      assertFalse(saved.isEditorOpen || saved.isSaving)
    }

  @Test
  fun `when a habit is clicked twice then Save writes nothing and closes the editor`() =
    runTest {
      val journal = journalWith("gym").apply { fail() }

      val saved =
        journal.play(HabitsState(), open(journal), toggle("gym", false), toggle("gym", true), HabitsAction.Editor.ConfirmEditor)

      assertFalse(saved.isEditorOpen || saved.isSaving)
      assertEquals(emptyList(), journal.sent)
    }

  @Test
  fun `when the answer for a closed day arrives under the editor of another day then that editor still saves`() =
    runTest {
      val journal = storedJournal(journal(days = listOf(day("2026-01-30", "gym", "water"), day("2026-01-31", "read"))), OWNER)
      val nextDay = assertNotNull(openDayAction(journal.stored, OWNER, LocalDate(2026, 1, 31), TimeZone.UTC))
      val unchecked = journal.play(HabitsState(), open(journal), toggle("gym", false))
      val saving = testHabitsReducer.invoke(HabitsAction.Editor.ConfirmEditor, unchecked)
      val clicked = journal.play(saving.state, HabitsAction.Editor.CloseEditor, nextDay, toggle("read", false))

      val lateAnswer = journal.handler()(assertIs<HabitsEffect.Send>(saving.effects.commands.single())).toList()
      val saved = journal.play(lateAnswer.fold(clicked, ::reduce), HabitsAction.Editor.ConfirmEditor)

      assertEquals(listOf(day("2026-01-30", "water")), journal.stored.days)
      assertFalse(saved.isEditorOpen)
    }

  @Test
  fun `when a mark of a habit clicked on and off arrives under the editor then the habit stays marked`() =
    runTest {
      listOf(listOf("gym", "read"), listOf("gym")).forEach { arrived ->
        val journal = journalWith()
        val clicked = journal.play(HabitsState(), openWithList(journal), toggle("gym", true), toggle("gym", false))
        journal.receive(*arrived.toTypedArray())

        val saved = journal.play(clicked, HabitsAction.Editor.ConfirmEditor)

        assertEquals(HabitsDialogError.NOTHING_SELECTED, saved.dialogError)
        assertEquals(listOf(day("2026-01-30", *arrived.toTypedArray())), journal.stored.days)
      }
    }

  @Test
  fun `when a mark arrives under the editor of a day then a habit clicked on and off stays marked and another change is saved`() =
    runTest {
      val journal = journalWith("gym")
      val clicked = journal.play(HabitsState(), openWithList(journal), toggle("read", true), toggle("read", false))
      journal.receive("read")

      val saved = journal.play(clicked, toggle("gym", false), HabitsAction.Editor.ConfirmEditor)

      assertEquals(listOf(day("2026-01-30", "read")), journal.stored.days)
      assertFalse(saved.isEditorOpen || saved.isSaving)
    }

  @Test
  fun `when a habit is clicked on and off on a day that is still empty then Save shows the message and the editor stays open`() =
    runTest {
      val journal = journalWith()

      val saved =
        journal.play(HabitsState(), openWithList(journal), toggle("gym", true), toggle("gym", false), HabitsAction.Editor.ConfirmEditor)

      assertEquals(HabitsDialogError.NOTHING_SELECTED, saved.dialogError)
      assertTrue(saved.isEditorOpen && !saved.isSaving)
      assertEquals(emptyList(), journal.sent)
    }

  @Test
  fun `when the clicked habit has arrived on a day opened empty then Save closes the editor`() =
    runTest {
      val journal = journalWith()
      val clicked = journal.play(HabitsState(), openWithList(journal), toggle("gym", true))
      journal.receive("gym")

      val saved = journal.play(clicked, HabitsAction.Editor.ConfirmEditor)

      assertFalse(saved.isEditorOpen || saved.isSaving)
      assertEquals(null, saved.dialogError)
      assertEquals(listOf(day("2026-01-30", "gym")), journal.stored.days)
    }

  private fun toggle(
    habit: String,
    checked: Boolean,
  ) = HabitsAction.Editor.ToggleHabit(habit, checked)

  private fun reduce(
    state: HabitsState,
    action: HabitsAction,
  ): HabitsState = testHabitsReducer.invoke(action, state).state

  /** With [done] on [date], or without that day. */
  private fun journalWith(vararg done: String): StoredJournal =
    storedJournal(journal(days = listOf(day("$date", *done)).filter { it.marks.isNotEmpty() }), OWNER)

  private fun StoredJournal.fail() {
    documents.beforeWrite = { throw IOException("No space left") }
  }

  private fun StoredJournal.recover() {
    documents.beforeWrite = {}
  }

  /** Marks that another device has set meanwhile. */
  private suspend fun StoredJournal.receive(vararg habits: String) {
    assertTrue(send(SetMarks("other", date, habits.map { Mark(it, done = true) }), OWNER))
  }

  /** The editor has the marks of the day for its habits. */
  private fun open(journal: StoredJournal): HabitsAction.Editor.OpenEditor =
    assertNotNull(openDayAction(journal.stored, OWNER, date, TimeZone.UTC))

  private fun openWithList(journal: StoredJournal): HabitsAction.Editor.OpenEditor =
    assertNotNull(openDayAction(journal.stored.copy(lists = lists), OWNER, date, TimeZone.UTC))

  private fun StoredJournal.lastMarks(): List<Mark> = assertIs<SetMarks>(sent.last().first).marks

  private fun StoredJournal.handler() = HabitsSendEffectHandler(FakeJournals(of = { this }))

  /** Sends [actions] one after another; the writes each of them asks for run and answer before the next one. */
  private suspend fun StoredJournal.play(
    state: HabitsState,
    vararg actions: HabitsAction,
  ): HabitsState =
    actions.fold(state) { current, action ->
      val (next, effects) = testHabitsReducer.invoke(action, current)
      effects.commands
        .filterIsInstance<HabitsEffect.Send>()
        .flatMap { handler()(it).toList() }
        .fold(next, ::reduce)
    }

  private companion object {
    const val OWNER = "offline"
  }
}
