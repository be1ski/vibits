package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.feature.feed.di.FeedDependencies
import space.be1ski.vibits.feature.feed.di.createFeedFeature
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.habits.di.createHabitsFeature
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.homescreen.di.StoredJournal
import space.be1ski.vibits.feature.homescreen.di.habitsOver
import space.be1ski.vibits.feature.homescreen.di.storedJournal
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.testStoredSettings
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import kotlin.test.Test
import kotlin.test.assertEquals

/** What a tap on the screens leaves in the journal that the app keeps. */
@OptIn(ExperimentalTestApi::class)
class HabitWritesUiTest {
  private val today = LocalDate(2026, 11, 29)
  private val list =
    HabitList("list", moment("2026-11-02T12:00:00Z"), listOf(Habit("gym", "Gym", "#FF9800"), Habit("read", "Read", "#2196F3")))
  private val inMatrix = hasAnyAncestor(hasTestTag(StatsTestTags.WEEK_MATRIX))
  private val inEditor = hasAnyAncestor(hasTestTag(AppShellTestTags.HABIT_EDITOR_DIALOG))

  @Test
  fun `when a mark is set and another is taken away in the grid then the day has them`() =
    runApp { journal ->
      tapInMatrix("Read, Nov 29")
      assertEquals(listOf(day("2026-11-29", "gym", "read")), journal.stored.days)

      tapInMatrix("Gym, Nov 29")
      assertEquals(listOf(day("2026-11-29", "read")), journal.stored.days)
    }

  @Test
  fun `when a mark is set and another is taken away in the editor then the day has them`() =
    runApp { journal ->
      saveInEditor("Read")
      assertEquals(listOf(day("2026-11-29", "gym", "read")), journal.stored.days)

      saveInEditor("Gym")
      assertEquals(listOf(day("2026-11-29", "read")), journal.stored.days)
    }

  @Test
  fun `when a habit is renamed and saved then the new list has its old id`() =
    runApp { journal ->
      onNodeWithContentDescription("Habits config").performClick()
      waitForIdle()
      onNode(hasText("Read") and hasAnyAncestor(hasTestTag(StatsTestTags.HABITS_CONFIG_DIALOG))).performTextReplacement("Read a book")
      onNodeWithText("Save").performClick()
      waitForIdle()

      val (before, saved) = journal.stored.lists
      assertEquals(list, before)
      assertEquals(listOf(Habit("gym", "Gym", "#FF9800"), Habit("read", "Read a book", "#2196F3")), saved.habits)
    }

  private fun ComposeUiTest.tapInMatrix(cell: String) {
    onNode(hasContentDescription(cell) and inMatrix).performClick()
    onNode(hasClickAction() and hasText("Update")).performClick()
    waitForIdle()
  }

  private fun ComposeUiTest.saveInEditor(habit: String) {
    onNodeWithContentDescription("Track today").performClick()
    waitForIdle()
    onNode(hasText("Update day") and inEditor).assertExists()
    onNode(hasText("Delete") and inEditor).assertDoesNotExist()
    onNode(hasText(habit) and isToggleable() and inEditor).performClick()
    onNode(hasText("Update") and inEditor).performClick()
    waitForIdle()
  }

  private fun runApp(block: ComposeUiTest.(StoredJournal) -> Unit) =
    withEnglishLocale {
      runCompactUiTest {
        val journal = storedJournal(journal(lists = listOf(list), days = listOf(day("2026-11-29", "gym"))), owner = "offline")
        val recorded = testFeatures(appState, FeedState(), HabitsState())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val journals = FakeJournals(of = { journal })
        val feed = createFeedFeature(FeedDependencies(journals, { "id" }, FakeClock()), savedDrafts = null)
        val habits = createHabitsFeature(habitsOver(journal))
        val features =
          AppFeatures(
            app = recorded.app,
            feed = feed,
            habits = habits,
            settings = RecordingFeature(SettingsState()),
            storedSettings = testStoredSettings(),
            journals = journals,
          )
        feed.launchIn(scope)
        habits.launchIn(scope)
        try {
          setVibitsAppForTest(features, today = { today }, clock = { today }, wideLayout = false)
          waitUntil(timeoutMillis = 10_000) {
            habits.state.value.activityDataCache
              .isNotEmpty()
          }
          waitForIdle()
          block(journal)
        } finally {
          scope.cancel()
        }
      }
    }

  private val appState = AppState(appMode = AppMode.OFFLINE, selectedScreen = Screen.HABITS, periodStartDate = today)
}
