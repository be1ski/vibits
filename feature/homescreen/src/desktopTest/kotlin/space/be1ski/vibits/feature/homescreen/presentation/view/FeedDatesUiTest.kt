package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.noonUtcMemo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class FeedDatesUiTest {
  private val today = LocalDate(2026, 12, 30)
  private val beforeFirstConfig =
    noonUtcMemo("memos/d2025", "#habits/daily 2025-12-30\n\n#habits/exercise", LocalDate(2025, 12, 30))
  private val config =
    noonUtcMemo("memos/c1", "#habits/config\n\nExercise | #habits/exercise | #4CAF50", LocalDate(2026, 1, 1))
  private val withConfig = noonUtcMemo("memos/d2026", "#habits/daily 2026-12-30\n\n#habits/exercise", today)

  @Test
  fun `when two habit days share the day and month then their years tell them apart`() =
    inBothLayouts { wideLayout ->
      val features =
        testFeatures(
          AppState(appMode = AppMode.OFFLINE, selectedScreen = Screen.FEED, periodStartDate = today),
          MemosState(memos = listOf(withConfig, config, beforeFirstConfig), initialDataLoaded = true),
          HabitsState(),
        )
      setVibitsAppForTest(features, today = { today }, clock = { today }, wideLayout = wideLayout)
      waitForIdle()

      onNodeWithText("Dec 30, 2026").assertExists()
      onNodeWithText("Dec 30, 2025").assertExists()
    }
}
