package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToIndex
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.noonUtcMemo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class FeedScrollUiTest {
  private val today = LocalDate(2026, 11, 30)
  private val memos = List(60) { noonUtcMemo("memos/$it", "Memo $it", today) }

  @Test
  fun `when the window narrows then the first visible memo of the feed stays`() = assertFirstMemoStays(startWide = true)

  @Test
  fun `when the window widens then the first visible memo of the feed stays`() = assertFirstMemoStays(startWide = false)

  private fun assertFirstMemoStays(startWide: Boolean) =
    withEnglishLocale {
      runWideUiTest {
        val features =
          testFeatures(
            AppState(appMode = AppMode.OFFLINE, selectedScreen = Screen.FEED, periodStartDate = today),
            MemosState(memos = memos, initialDataLoaded = true),
            HabitsState(),
          )
        var wideLayout by mutableStateOf(startWide)
        setContent { VibitsAppForTest(features, today, { today }, wideLayout) }
        onNode(hasScrollToIndexAction()).performScrollToIndex(20)
        assertEquals(20, firstVisibleMemo())

        wideLayout = !startWide
        waitForIdle()

        assertEquals(20, firstVisibleMemo())
      }
    }

  private fun ComposeUiTest.firstVisibleMemo(): Int =
    memos.indices.first { index ->
      onAllNodesWithText("Memo $index").fetchSemanticsNodes().isNotEmpty()
    }
}
