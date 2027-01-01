package space.be1ski.vibits.feature.feed.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.core.ui.date.rememberDateFormatter
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.feed.presentation.PostFilter
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

private const val QUESTION = "Delete memo?"

@OptIn(ExperimentalTestApi::class)
class FeedDeleteUiTest {
  private val systemLocale = Locale.getDefault()
  private val thoughts = List(60) { thought("Thought $it", "2026-11-30T12:00:${(59 - it).toString().padStart(2, '0')}Z") }
  private val deleted = mutableListOf<Thought>()

  private var shown by mutableStateOf(thoughts)
  private var owner by mutableStateOf<String?>("account")
  private var screen by mutableStateOf("feed")
  private var isTallLayout by mutableStateOf(false)

  @BeforeTest
  fun useEnglish() = Locale.setDefault(Locale.ENGLISH)

  @AfterTest
  fun restoreLocale() = Locale.setDefault(systemLocale)

  @Test
  fun `when the question is answered with Delete then the thought is deleted once and the question closes`() =
    runFeedTest {
      askToDeleteSecondThought()

      onNodeWithText("Delete").performClick()

      assertQuestionClosed()
      assertEquals(listOf(thoughts[1]), deleted)
    }

  @Test
  fun `when the question is cancelled then nothing is deleted`() =
    runFeedTest {
      askToDeleteSecondThought()

      onNodeWithText("Cancel").performClick()

      assertQuestionClosed()
      assertEquals(emptyList(), deleted)
    }

  @Test
  fun `when the journal gets another owner then the question is gone, also once the first one is back`() =
    runFeedTest {
      listOf("other account", null).forEach { next ->
        askToDeleteSecondThought()

        owner = next
        assertQuestionClosed()
        owner = "account"

        assertQuestionClosed()
      }
      assertEquals(emptyList(), deleted)
    }

  @Test
  fun `when another screen was shown meanwhile then the question is gone and the place in the feed is kept`() =
    runFeedTest {
      onNode(hasScrollToIndexAction()).performScrollToIndex(20)
      onAllNodesWithContentDescription("Delete")[1].performClick()
      onNodeWithText(QUESTION).assertIsDisplayed()

      screen = "statistics"
      waitForIdle()
      screen = "feed"
      waitForIdle()

      onNodeWithText(QUESTION).assertDoesNotExist()
      onNodeWithText("Thought 20").assertIsDisplayed()
      onNodeWithText("Thought 0").assertDoesNotExist()
    }

  @Test
  fun `when another layout replaces the one around the feed then the question stays open`() =
    runFeedTest {
      askToDeleteSecondThought()

      isTallLayout = true
      waitForIdle()
      onNodeWithText("Delete").performClick()

      assertEquals(listOf(thoughts[1]), deleted)
    }

  @Test
  fun `when the thought gets another text or disappears then the question closes for good`() =
    listOf(listOf(thoughts[0], thoughts[1].copy(text = "Thought 1, longer")), listOf(thoughts[0])).forEach { changed ->
      runFeedTest {
        askToDeleteSecondThought()

        shown = changed
        assertQuestionClosed()
        shown = thoughts

        assertQuestionClosed()
      }
    }

  @Test
  fun `when only the time of the thought changes then the thought with the new time is deleted`() =
    runFeedTest {
      askToDeleteSecondThought()

      val touched = thoughts[1].copy(writtenAt = moment("2026-11-30T15:00:00Z"))
      shown = listOf(thoughts[0].copy(text = "Thought 0, longer"), touched)
      waitForIdle()
      onNodeWithText("Delete").performClick()

      assertEquals(listOf(touched), deleted)
    }

  private fun runFeedTest(block: ComposeUiTest.() -> Unit) =
    runCompactUiTest {
      shown = thoughts
      setThemedContent {
        val state = rememberFeedScreenState(owner, screen)
        if (screen == "feed") {
          if (isTallLayout) Feed(state) else Feed(state)
        }
      }
      block()
    }

  @Composable
  private fun Feed(state: FeedScreenState) =
    FeedScreen(
      journal = journal(thoughts = shown),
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
          onDeleteThought = { deleted += it },
        ),
      state = state,
    )

  private fun ComposeUiTest.askToDeleteSecondThought() {
    onAllNodesWithContentDescription("Delete")[1].performClick()
    onNodeWithText(QUESTION).assertIsDisplayed()
  }

  private fun ComposeUiTest.assertQuestionClosed() {
    waitForIdle()
    onNodeWithText("Thought 0").assertExists()
    onNodeWithText(QUESTION).assertDoesNotExist()
  }
}
