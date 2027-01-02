package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.feature.habits.di.createHabitsFeature
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.action.openDayAction
import space.be1ski.vibits.feature.homescreen.di.habitsOver
import space.be1ski.vibits.feature.homescreen.di.storedJournal
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The editor of a day over a journal whose first write takes its time. */
@OptIn(ExperimentalCoroutinesApi::class)
class DayEditorSavesTest {
  private val date = LocalDate(2026, 12, 30)
  private val lists = listOf(habitList("2026-12-30T08:00:00Z", "gym" to "gym", "read" to "read"))

  @Test
  fun `when a mark is set again during the write that clears it then the clicks are ignored and it can be set after the answer`() =
    editorTest("gym", "read") {
      clickAndSave(isSelected = false)
      clickAndSave(isSelected = true)
      assertEquals(listOf(day("2026-12-30", "gym", "read")), journal.stored.days)
      firstWrite.complete(Unit)
      runCurrent()

      assertEquals(listOf(day("2026-12-30", "read")), journal.stored.days)
      assertNull(editor.state.value.editorDay)

      open()
      clickAndSave(isSelected = true)

      assertEquals(listOf(day("2026-12-30", "read", "gym")), journal.stored.days)
      assertEquals(
        listOf(false, true).mapIndexed { index, done -> SetMarks("id ${index + 1}", date, listOf(Mark("gym", done))) to "offline" },
        journal.sent.toList(),
      )
      assertNull(editor.state.value.editorDay)
    }

  @Test
  fun `when the only mark is cleared and saved then the day goes without a question`() =
    editorTest("gym") {
      clickAndSave(isSelected = false)
      firstWrite.complete(Unit)
      runCurrent()

      assertEquals(emptyList(), journal.stored.days)
      assertNull(editor.state.value.editorDay)
    }

  private fun editorTest(
    vararg done: String,
    block: EditorScope.() -> Unit,
  ) = runTest { EditorScope(this, done).block() }

  private inner class EditorScope(
    private val scope: TestScope,
    done: Array<out String>,
  ) {
    val firstWrite = CompletableDeferred<Unit>()
    val journal = storedJournal(journal(lists, days = listOf(day("2026-12-30", *done))), owner = "offline")
    val editor = createHabitsFeature(habitsOver(journal)).also { it.launchIn(scope.backgroundScope) }

    init {
      journal.documents.beforeWrite = { firstWrite.await() }
      open()
    }

    fun open() = editor.send(assertNotNull(openDayAction(journal.stored, "offline", date, TimeZone.UTC)))

    fun clickAndSave(isSelected: Boolean) {
      editor.send(HabitsAction.Editor.ToggleHabit("gym", isSelected))
      editor.send(HabitsAction.Editor.ConfirmEditor)
      runCurrent()
    }

    fun runCurrent() = scope.runCurrent()
  }
}
