package space.be1ski.vibits.feature.feed.presentation.view

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.core.ui.date.rememberDateFormatter
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.feed.presentation.PostFilter
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class FeedScreenUiTest {
  private val systemLocale = Locale.getDefault()
  private val gymAndRead = habitList("2026-11-02T12:00:00Z", "gym_id" to "Gym", "read_id" to "Read")
  private val withWater = habitList("2026-11-16T12:00:00Z", "gym_id" to "Gym", "read_id" to "Read", "water_id" to "Water")
  private val gymOnTenth = day("2026-11-10", "gym_id")
  private val gymOnSeventeenth = day("2026-11-17", "gym_id")
  private val note = thought("Met Ann", "2026-11-18T12:00:00Z")
  private val manyThoughts = List(60) { thought("Thought $it", "2026-11-18T12:00:${(59 - it).toString().padStart(2, '0')}Z") }
  private val newThought = thought("Written on the phone", "2026-11-19T12:00:00Z")
  private val clicks = mutableListOf<Any>()

  private var journal by mutableStateOf(journal(listOf(gymAndRead), listOf(gymOnTenth, gymOnSeventeenth), listOf(note)))
  private var filter by mutableStateOf(PostFilter.ALL)
  private var demoMode = false

  @BeforeTest
  fun useEnglish() = Locale.setDefault(Locale.ENGLISH)

  @AfterTest
  fun restoreLocale() = Locale.setDefault(systemLocale)

  @Test
  fun `when a new list arrives then each card of a day shows the list valid on its day`() =
    runCompactUiTest {
      filter = PostFilter.HABIT_TRACKING
      showFeed()
      assertProgress("Nov 10, 2026", "1/2")
      assertProgress("Nov 17, 2026", "1/2")

      journal = journal.copy(lists = listOf(gymAndRead, withWater))
      waitForIdle()

      assertProgress("Nov 10, 2026", "1/2")
      assertProgress("Nov 17, 2026", "1/3")
    }

  @Test
  fun `when the journal changes then the filtered feed shows the new thoughts`() =
    runCompactUiTest {
      filter = PostFilter.REGULAR
      showFeed()

      journal = journal(days = listOf(gymOnSeventeenth), thoughts = listOf(thought("Met Bob", "2026-11-19T12:00:00Z")))
      waitForIdle()

      onNodeWithText("Met Bob").assertExists()
      onNodeWithText("Met Ann").assertDoesNotExist()
      onNodeWithText("Nov 17, 2026").assertDoesNotExist()
    }

  @Test
  fun `when the filter changes then the feed shows only its cards`() =
    runCompactUiTest {
      showFeed()
      onNodeWithText("Met Ann").assertExists()
      onAllNodesWithText("1/2").assertCountEquals(2)
      onNodeWithText("Active since Nov 2, 2026").assertExists()

      onNodeWithText("Regular").performClick()
      waitForIdle()

      assertEquals(listOf<Any>(PostFilter.REGULAR), clicks)
      onNodeWithText("Met Ann").assertExists()
      onAllNodesWithText("1/2").assertCountEquals(0)
      onNodeWithText("Active since Nov 2, 2026").assertDoesNotExist()

      filter = PostFilter.HABIT_TRACKING
      waitForIdle()

      onNodeWithText("Met Ann").assertDoesNotExist()
      onAllNodesWithText("1/2").assertCountEquals(2)
    }

  @Test
  fun `when a list is shown then each habit has its id where the tag stood`() =
    runCompactUiTest {
      filter = PostFilter.CONFIG
      showFeed()

      listOf("Gym", "gym_id", "Read", "read_id").forEach { onNodeWithText(it).assertIsDisplayed() }
      onAllNodesWithText("#", substring = true).assertCountEquals(0)
    }

  @Test
  fun `when a day has no list then its card shows the done habits by their ids and counts nothing`() =
    runCompactUiTest {
      val marks = listOf(Mark("gym_id", done = true), Mark("read_id", done = false))
      journal = journal(days = listOf(gymOnTenth.copy(marks = marks)))

      showFeed()

      onNodeWithText("Nov 10, 2026").assertIsDisplayed()
      onNodeWithText("gym id").assertIsDisplayed()
      onNodeWithText("read id").assertDoesNotExist()
      onAllNodesWithText("/", substring = true).assertCountEquals(0)
    }

  @Test
  fun `when nothing of a day is done then its card says so`() =
    runCompactUiTest {
      journal = journal(listOf(gymAndRead), listOf(gymOnTenth.copy(marks = listOf(Mark("gym_id", done = false)))))

      showFeed()

      assertProgress("Nov 10, 2026", "0/2")
      onNodeWithText("No habits tracked").assertIsDisplayed()
    }

  @Test
  fun `when the mode is Demo then its habits have the names of the language`() {
    journal =
      journal(listOf(habitList("2026-11-02T12:00:00Z", "water" to "Name of the list")), listOf(day("2026-11-10", "water")))
    listOf(true to "Drink Water", false to "Name of the list").forEach { (isDemo, name) ->
      demoMode = isDemo
      runCompactUiTest {
        showFeed()

        onAllNodesWithText(name).assertCountEquals(2)
      }
    }
  }

  @Test
  fun `when a card is clicked then its own thing is handed on`() =
    runCompactUiTest {
      showFeed()

      onNodeWithText("Met Ann").performClick()
      onNodeWithText("Nov 10, 2026").performClick()
      onNodeWithText("Active since Nov 2, 2026").performClick()

      assertEquals(listOf<Any>(note, gymOnTenth, gymAndRead), clicks)
    }

  @Test
  fun `when a deletion is possible then only the card of a thought has its button`() =
    runCompactUiTest {
      showFeed()
      onNodeWithContentDescription("Delete").assertIsDisplayed()

      showFeed(canDelete = false)
      onAllNodesWithContentDescription("Delete").assertCountEquals(0)
    }

  @Test
  fun `when a thought comes in above the one being read then that one stays where it is`() =
    listOf(20, 0).forEach { index ->
      runCompactUiTest {
        val listState = LazyListState()
        journal = journal(thoughts = manyThoughts)
        showFeed(listState)
        runOnUiThread { listState.requestScrollToItem(index, scrollOffset = 15) }
        waitForIdle()
        val top = onNodeWithText("Thought $index").getUnclippedBoundsInRoot().top

        journal = journal(thoughts = manyThoughts + newThought)
        waitForIdle()

        assertEquals(top, onNodeWithText("Thought $index").getUnclippedBoundsInRoot().top)
        assertEquals(15, listState.firstVisibleItemScrollOffset)
      }
    }

  @Test
  fun `when a thought comes in while the feed is at its start then it is seen`() =
    runCompactUiTest {
      journal = journal(thoughts = manyThoughts)
      showFeed()

      journal = journal(thoughts = manyThoughts + newThought)
      waitForIdle()

      onNodeWithText(newThought.text).assertIsDisplayed()
      onNodeWithText("Thought 0").assertIsDisplayed()
    }

  @Test
  fun `when an id comes twice then the feed shows both cards`() =
    runCompactUiTest {
      journal =
        journal(
          lists = listOf(gymAndRead.copy(id = note.id)),
          days = listOf(gymOnTenth, gymOnTenth),
          thoughts = listOf(note, note.copy(text = "Met Bob")),
        )

      showFeed()

      onNodeWithText("Met Ann").assertIsDisplayed()
      onNodeWithText("Met Bob").assertIsDisplayed()
      onAllNodesWithText("Nov 10, 2026").assertCountEquals(2)
      onNodeWithText("Active since Nov 2, 2026").assertIsDisplayed()
    }

  @Test
  fun `when there is nothing to show then the feed says whether the filter is why`() =
    runCompactUiTest {
      journal = emptyJournal
      showFeed()
      onNodeWithTag(FeedTestTags.FEED_EMPTY_STATE).assertIsDisplayed()
      onNodeWithText("Your memos will appear here once created.").assertIsDisplayed()

      filter = PostFilter.CONFIG
      waitForIdle()

      onNodeWithText("No memos match this filter.").assertIsDisplayed()
    }

  private fun ComposeUiTest.showFeed(
    listState: LazyListState = LazyListState(),
    canDelete: Boolean = true,
  ) {
    setThemedContent {
      FeedScreen(
        journal = journal,
        dateFormatter = rememberDateFormatter(),
        activeFilter = filter,
        isRefreshing = false,
        enablePullRefresh = true,
        demoMode = demoMode,
        callbacks =
          FeedCallbacks(
            onFilterChange = {
              clicks += it
              filter = it
            },
            onRefresh = {},
            onThoughtClick = { clicks += it },
            onListClick = { clicks += it },
            onDayClick = { clicks += it },
            onDeleteThought = if (canDelete) ({ clicks += it }) else null,
          ),
        state = remember(listState) { FeedScreenState(listState) },
      )
    }
    waitForIdle()
  }

  private fun ComposeUiTest.assertProgress(
    date: String,
    progress: String,
  ) = onNode(hasText(date) and hasText(progress)).assertExists("$date has no $progress")
}
