package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import space.be1ski.vibits.core.ui.date.rememberDateFormatter
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.habits.domain.extractDateFromTrackingContent
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.isConfigPost
import kotlin.test.Test
import kotlin.test.assertEquals
import space.be1ski.vibits.feature.feed.presentation.PostFilter as JournalFilter
import space.be1ski.vibits.feature.feed.presentation.view.FeedCallbacks as JournalFeedCallbacks
import space.be1ski.vibits.feature.feed.presentation.view.FeedScreen as JournalFeed
import space.be1ski.vibits.feature.feed.presentation.view.FeedScreenState as JournalFeedState
import space.be1ski.vibits.feature.memos.domain.model.PostFilter as MemosFilter
import space.be1ski.vibits.feature.memos.presentation.view.FeedCallbacks as MemosFeedCallbacks
import space.be1ski.vibits.feature.memos.presentation.view.FeedScreen as MemosFeed
import space.be1ski.vibits.feature.memos.presentation.view.FeedScreenState as MemosFeedState

/** The feed on the journal against the one on memos, which it replaces. Only the cards of lists differ: ids where the tags stood. */
@OptIn(ExperimentalTestApi::class)
class FeedsLookAlikeTest {
  /** In the order of the app: a day stands at the start of its date, behind a list of the same moment. */
  private val memos =
    DemoYear.memos.sortedWith(
      compareByDescending<Memo> { extractDateFromTrackingContent(it.content)?.atStartOfDayIn(TimeZone.UTC) ?: it.createTime }
        .thenByDescending { it.isConfigPost },
    )
  private val journal = journalOf(memos)
  private val filtersWithList = setOf(MemosFilter.ALL, MemosFilter.CONFIG)

  @Test
  fun `when a year is shown then both feeds look the same in both layouts, with each filter and at each place`() =
    inBothLayouts { wideLayout ->
      MemosFilter.entries.forEach { filter ->
        val old = lookOf(wideLayout) { MemosFeed(filter, wideLayout, it) }
        val new = lookOf(wideLayout) { JournalFeed(JournalFilter.valueOf(filter.name), wideLayout, it) }

        assertEquals(old.map { it.cards }, new.map { it.cards }, "cards with $filter")
        assertEquals(old.map { it.listCard }, new.map { it.listCard }, "places of the list with $filter")
        assertEquals(filter in filtersWithList, old.last().listCard != null, "a list at the end with $filter")
        old.zip(new).forEachIndexed { place, (before, after) ->
          val different = before.pixels.indices.count { before.pixels[it] != after.pixels[it] }
          assertEquals(0, different, "pixels with $filter at place $place, wide: $wideLayout")
        }
        if (filter != MemosFilter.CONFIG) assertEquals(old.size, old.distinctBy { it.pixels.toList() }.size, "places with $filter")
      }
    }

  private class Look(
    val cards: Int,
    val listCard: Rect?,
    val pixels: IntArray,
  )

  /** At the start, in the middle and at the end. The card of the list is left out of the pixels. */
  private fun ComposeUiTest.lookOf(
    wideLayout: Boolean,
    feed: @Composable (LazyListState) -> Unit,
  ): List<Look> {
    val listState = LazyListState()
    setThemedContent(wideLayout = wideLayout) { Surface(modifier = Modifier.fillMaxSize()) { feed(listState) } }
    waitForIdle()
    val cards = listState.layoutInfo.totalItemsCount
    return listOf(0, cards / 2, cards - 1).map { index ->
      runOnUiThread { listState.requestScrollToItem(index) }
      waitForIdle()
      val listCard = onAllNodes(hasText("Active since", substring = true)).fetchSemanticsNodes().singleOrNull()?.boundsInRoot
      val picture = onRoot().captureToImage().toPixelMap()
      val pixels = picture.buffer
      listCard?.let { card ->
        for (y in card.top.toInt() until card.bottom.toInt()) pixels.fill(0, y * picture.width, (y + 1) * picture.width)
      }
      Look(cards, listCard, pixels)
    }
  }

  @Composable
  private fun MemosFeed(
    filter: MemosFilter,
    wideLayout: Boolean,
    listState: LazyListState,
  ) = MemosFeed(
    memos = memos,
    dateFormatter = rememberDateFormatter(),
    activeFilter = filter,
    enablePullRefresh = !wideLayout,
    demoMode = true,
    callbacks = MemosFeedCallbacks(onRefresh = {}, onDeleteMemo = {}),
    state = MemosFeedState(listState),
  )

  @Composable
  private fun JournalFeed(
    filter: JournalFilter,
    wideLayout: Boolean,
    listState: LazyListState,
  ) = JournalFeed(
    journal = journal,
    dateFormatter = rememberDateFormatter(),
    activeFilter = filter,
    isRefreshing = false,
    enablePullRefresh = !wideLayout,
    demoMode = true,
    callbacks =
      JournalFeedCallbacks(
        onFilterChange = {},
        onRefresh = {},
        onThoughtClick = {},
        onListClick = {},
        onDayClick = {},
        onDeleteThought = {},
      ),
    state = JournalFeedState(listState),
  )
}
