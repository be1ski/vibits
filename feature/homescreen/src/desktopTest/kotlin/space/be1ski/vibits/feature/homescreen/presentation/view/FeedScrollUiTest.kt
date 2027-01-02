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
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class FeedScrollUiTest {
  private val today = LocalDate(2026, 11, 30)
  private val records =
    journal(thoughts = List(60) { thought("Memo $it", "${today}T12:${(59 - it).toString().padStart(2, '0')}:00Z", id = "$it") })

  @Test
  fun `when the window narrows then the first visible card of the feed stays`() = assertFirstCardStays(startWide = true)

  @Test
  fun `when the window widens then the first visible card of the feed stays`() = assertFirstCardStays(startWide = false)

  private fun assertFirstCardStays(startWide: Boolean) =
    withEnglishLocale {
      runWideUiTest {
        val features =
          testFeatures(
            AppState(appMode = AppMode.OFFLINE, selectedScreen = Screen.FEED, periodStartDate = today),
            loadedFeed(records, AppMode.OFFLINE),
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
    records.thoughts.indices.first { index ->
      onAllNodesWithText("Memo $index").fetchSemanticsNodes().isNotEmpty()
    }
}
