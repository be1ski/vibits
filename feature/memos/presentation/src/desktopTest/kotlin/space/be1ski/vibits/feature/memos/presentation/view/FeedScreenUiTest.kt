package space.be1ski.vibits.feature.memos.presentation.view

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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import space.be1ski.vibits.core.ui.date.rememberDateFormatter
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.PostFilter
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class FeedScreenUiTest {
  private val systemLocale = Locale.getDefault()
  private val gymAndRead = memo("memos/c1", "#habits/config\n\nGym | #habits/gym\nRead | #habits/read", "2026-11-02")
  private val withWater =
    memo("memos/c2", "#habits/config\n\nGym | #habits/gym\nRead | #habits/read\nWater | #habits/water", "2026-11-16")
  private val gymOnTenth = memo("memos/d10", "#habits/daily 2026-11-10\n\n#habits/gym", "2026-11-10")
  private val gymOnSeventeenth = memo("memos/d17", "#habits/daily 2026-11-17\n\n#habits/gym", "2026-11-17")
  private val note = memo("memos/n1", "Met Ann", "2026-11-18")
  private val longFeed = List(60) { memo("memos/$it", "Memo $it", "2026-11-18") }
  private val newMemo = memo("memos/new", "Written on the phone", "2026-11-19")

  private var memos by mutableStateOf(listOf(note, gymOnSeventeenth, gymOnTenth, gymAndRead))
  private var filter by mutableStateOf(PostFilter.ALL)

  @BeforeTest
  fun useEnglish() = Locale.setDefault(Locale.ENGLISH)

  @AfterTest
  fun restoreLocale() = Locale.setDefault(systemLocale)

  @Test
  fun `when a new habit set arrives then each check-in card shows the set valid on its day`() =
    runCompactUiTest {
      filter = PostFilter.HABIT_TRACKING
      showFeed()
      assertProgress("Nov 10, 2026", "1/2")
      assertProgress("Nov 17, 2026", "1/2")

      memos = memos + withWater
      waitForIdle()

      assertProgress("Nov 10, 2026", "1/2")
      assertProgress("Nov 17, 2026", "1/3")
    }

  @Test
  fun `when the memos change then the filtered feed shows the new ones`() =
    runCompactUiTest {
      filter = PostFilter.REGULAR
      showFeed()

      memos = listOf(memo("memos/n2", "Met Bob", "2026-11-19"), gymOnSeventeenth)
      waitForIdle()

      onNodeWithText("Met Bob").assertExists()
      onNodeWithText("Met Ann").assertDoesNotExist()
      onNodeWithText("Nov 17, 2026").assertDoesNotExist()
    }

  @Test
  fun `when the filter changes then the feed shows only its memos`() =
    runCompactUiTest {
      showFeed()
      onNodeWithText("Met Ann").assertExists()
      onAllNodesWithText("1/2").assertCountEquals(2)

      filter = PostFilter.REGULAR
      waitForIdle()

      onNodeWithText("Met Ann").assertExists()
      onAllNodesWithText("1/2").assertCountEquals(0)

      filter = PostFilter.HABIT_TRACKING
      waitForIdle()

      onNodeWithText("Met Ann").assertDoesNotExist()
      onAllNodesWithText("1/2").assertCountEquals(2)
    }

  @Test
  fun `when a memo comes in above the one being read then that one stays where it is`() =
    listOf(20, 0).forEach { index ->
      runCompactUiTest {
        val listState = LazyListState()
        memos = longFeed
        showFeed(listState)
        runOnUiThread { listState.requestScrollToItem(index, scrollOffset = 15) }
        waitForIdle()
        val top = onNodeWithText("Memo $index").getUnclippedBoundsInRoot().top

        memos = listOf(newMemo) + longFeed
        waitForIdle()

        assertEquals(top, onNodeWithText("Memo $index").getUnclippedBoundsInRoot().top)
        assertEquals(15, listState.firstVisibleItemScrollOffset)
      }
    }

  @Test
  fun `when a memo comes in while the feed is at its start then it is seen`() =
    runCompactUiTest {
      memos = longFeed
      showFeed()

      memos = listOf(newMemo) + longFeed
      waitForIdle()

      onNodeWithText(newMemo.content).assertIsDisplayed()
      onNodeWithText("Memo 0").assertIsDisplayed()
    }

  @Test
  fun `when a name comes twice then the feed shows both memos`() =
    listOf("memos/n1", "").forEach { name ->
      runCompactUiTest {
        memos = listOf(note.copy(name = name), note.copy(name = name, content = "Met Bob"), gymOnTenth)

        showFeed()

        onNodeWithText("Met Ann").assertIsDisplayed()
        onNodeWithText("Met Bob").assertIsDisplayed()
        onNodeWithText("Nov 10, 2026").assertIsDisplayed()
      }
    }

  private fun ComposeUiTest.showFeed(listState: LazyListState = LazyListState()) {
    setThemedContent {
      FeedScreen(
        memos = memos,
        dateFormatter = rememberDateFormatter(),
        activeFilter = filter,
        callbacks = FeedCallbacks(onRefresh = {}),
        state = remember { FeedScreenState(listState) },
      )
    }
    waitForIdle()
  }

  private fun ComposeUiTest.assertProgress(
    date: String,
    progress: String,
  ) = onNode(hasText(date) and hasText(progress)).assertExists("$date has no $progress")

  private fun memo(
    name: String,
    content: String,
    day: String,
  ) = Memo(name = name, content = content, createTime = Instant.parse("${day}T12:00:00Z"))
}
