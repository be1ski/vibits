package space.be1ski.vibits.feature.feed.presentation.view

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.core.ui.date.rememberDateFormatter
import space.be1ski.vibits.core.ui.test.captureAllVariants
import space.be1ski.vibits.core.ui.test.saveScreenshot
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.feed.presentation.PostFilter
import space.be1ski.vibits.feature.feed.presentation.RESERVED_TEXT
import space.be1ski.vibits.feature.feed.presentation.THOUGHT_CHANGED
import space.be1ski.vibits.feature.feed.presentation.THOUGHT_DELETED
import space.be1ski.vibits.feature.feed.presentation.TOO_LONG
import space.be1ski.vibits.feature.feed.presentation.entry
import space.be1ski.vibits.feature.feed.presentation.heldDeletion
import space.be1ski.vibits.feature.feed.presentation.heldEdit
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.journal.domain.unreadView
import java.util.Locale
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class FeedScreenshotTest {
  private val water = Habit("water", "Water", "#2196F3")
  private val reading = Habit("reading", "Reading", "#FF9800")
  private val earlySleep = Habit("early_sleep", "Early Sleep", "#607D8B")
  private val list = HabitList("list", moment("2024-01-01T12:00:00Z"), listOf(water, reading, earlySleep))

  @Test
  fun `when the feed has a list, a day and a thought then captures the three cards`() =
    withLocale(Locale.ENGLISH) {
      captureAllVariants("feed_cards", assertions = { onNodeWithTag(FeedTestTags.FEED_SCREEN).assertIsDisplayed() }) {
        Surface(modifier = Modifier.fillMaxSize()) {
          FeedScreen(
            journal =
              journal(
                lists = listOf(list),
                days = listOf(day("2024-12-14", "water", "early_sleep")),
                thoughts = listOf(thought("Walked along the river before work.", "2024-12-15T12:00:00Z")),
              ),
            dateFormatter = rememberDateFormatter(),
            activeFilter = PostFilter.ALL,
            isRefreshing = false,
            enablePullRefresh = false,
            demoMode = false,
            callbacks =
              FeedCallbacks(
                onFilterChange = {},
                onRefresh = {},
                onThoughtClick = {},
                onListClick = {},
                onDayClick = {},
                onDeleteThought = {},
              ),
            state = rememberFeedScreenState(owner = "account"),
          )
        }
      }
    }

  @Test
  fun `when a thought was changed in two places then captures both versions with their buttons`() =
    captureHeld("feed_held_conflict", heldEdit.entry(THOUGHT_CHANGED), heldDeletion.entry(THOUGHT_CHANGED))

  @Test
  fun `when a thought was deleted elsewhere then captures its text and Discard`() =
    captureHeld("feed_held_deleted_elsewhere", heldEdit.entry(THOUGHT_DELETED))

  @Test
  fun `when a list was changed in two places then captures both lists`() {
    val mine = PutHabitList("list edit", list = "list", since = null, habits = listOf(water, reading), base = list.habits)
    val listThere =
      """{"code": "conflict", "message": "Changed", "now": {"id": "list", "since": "2024-01-01T12:00:00Z", "habits": [
        {"id": "water", "label": "Water", "color": "#2196F3"}, {"id": "walking", "label": "Walking", "color": "#00BCD4"}]}}"""
    captureHeld("feed_held_list_conflict", mine.entry(listThere))
  }

  @Test
  fun `when changes are refused then captures each reason, also in a language with long words`() {
    val note = heldEdit.copy(text = "A long line of a note that is over the limit of the server.\n".repeat(150))
    val marks = SetMarks("marks", day("2024-12-14").date, listOf(Mark("water", done = true), Mark("reading", done = false)))
    val refused =
      arrayOf(
        note.entry(TOO_LONG),
        heldEdit.copy(id = "reserved", text = "#habits/daily is how this note begins").entry(RESERVED_TEXT),
        heldDeletion.entry("""{"code": "hidden_content", "message": "Files"}"""),
        marks.entry("""{"code": "clock", "message": "Ahead", "serverTime": "2024-12-13T20:15:00Z"}"""),
        marks
          .copy(id = "unknown habit", marks = listOf(Mark("old_habit", done = true)))
          .entry("""{"code": "unknown_habit", "message": "None", "habits": ["old_habit"]}"""),
        marks.copy(id = "another code").entry("""{"code": "later_version", "message": "New"}"""),
      )
    withLocale(Locale.ENGLISH) { captureWhole("feed_held_refused", stateWith(*refused)) }
    withLocale(Locale.forLanguageTag("tg")) { captureWhole("feed_held_refused_tajik", stateWith(*refused)) }
  }

  /** As [captureAllVariants], in a window that is high enough for a dialog that would scroll in theirs. */
  private fun captureWhole(
    name: String,
    state: FeedState,
  ) = listOf(Triple("wide", 900, true), Triple("compact", 540, false)).forEach { (layout, width, isWide) ->
    runDesktopComposeUiTest(width = width, height = 1800) {
      listOf("light" to false, "dark" to true).forEach { (theme, isDark) ->
        setThemedContent(darkTheme = isDark, wideLayout = isWide) { DialogOverSurface(state) }
        saveScreenshot("${layout}_${theme}_$name")
      }
      onNodeWithTag(FeedTestTags.HELD_CHANGES_DIALOG).assertIsDisplayed()
    }
  }

  private fun captureHeld(
    name: String,
    vararg held: Unsent,
  ) = withLocale(Locale.ENGLISH) {
    val state = stateWith(*held)
    captureAllVariants(name, assertions = { onNodeWithTag(FeedTestTags.HELD_CHANGES_DIALOG).assertIsDisplayed() }) {
      DialogOverSurface(state)
    }
  }

  private fun stateWith(vararg held: Unsent): FeedState {
    val view =
      unreadView.copy(journal = journal(listOf(list)), owner = "account", unsent = held.toList(), state = SyncState.Idle, loaded = true)
    return FeedState(view = view, showHeldDialog = true)
  }

  @Composable
  private fun DialogOverSurface(state: FeedState) = Surface(modifier = Modifier.fillMaxSize()) { HeldChangesDialog(state, dispatch = {}) }

  private fun withLocale(
    locale: Locale,
    block: () -> Unit,
  ) {
    val previous = Locale.getDefault()
    Locale.setDefault(locale)
    try {
      block()
    } finally {
      Locale.setDefault(previous)
    }
  }
}
