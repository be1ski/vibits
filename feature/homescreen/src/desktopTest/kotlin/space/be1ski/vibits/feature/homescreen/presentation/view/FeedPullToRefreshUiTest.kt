package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.memos.domain.model.PostFilter
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.view.FeedTestTags
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class FeedPullToRefreshUiTest {
  private val today = LocalDate(2026, 12, 30)
  private val notes = journal(thoughts = listOf(thought("note", "2026-12-30T12:00:00Z", id = "1")))

  @Test
  fun `when a feed is pulled down below its only card then the memos are loaded once`() = assertPullLoadsOnce(notes, PostFilter.ALL)

  @Test
  fun `when an empty feed is pulled down then the memos are loaded once`() =
    assertPullLoadsOnce(journal(), PostFilter.ALL) { onNodeWithTag(FeedTestTags.FEED_EMPTY_STATE).assertIsDisplayed() }

  @Test
  fun `when a filter without memos is pulled down then the memos are loaded once`() =
    assertPullLoadsOnce(notes, PostFilter.CONFIG) { onNodeWithTag(FeedTestTags.FEED_EMPTY_STATE).assertIsDisplayed() }

  private fun assertPullLoadsOnce(
    records: Journal,
    filter: PostFilter,
    assertBefore: ComposeUiTest.() -> Unit = {},
  ) = withEnglishLocale {
    runCompactUiTest {
      val memosState =
        loadedFeed(records, AppMode.ONLINE).copy(activePostFilter = filter, baseUrl = "https://memos.example", token = "token")
      val features =
        testFeatures(AppState(appMode = AppMode.ONLINE, periodStartDate = today, selectedScreen = Screen.FEED), memosState, HabitsState())
      setVibitsAppForTest(features, { today }, { today }, wideLayout = false)
      assertBefore()
      val memosFeature = features.memos as RecordingFeature
      val actionsBefore = memosFeature.actions.size

      onNodeWithTag(FeedTestTags.FEED_SCREEN).performTouchInput { swipe(Offset(centerX, height * 0.5f), Offset(centerX, height * 0.95f)) }
      waitForIdle()

      assertEquals(listOf<MemosAction>(MemosAction.Loading.LoadMemos), memosFeature.actions.drop(actionsBefore))
    }
  }
}
