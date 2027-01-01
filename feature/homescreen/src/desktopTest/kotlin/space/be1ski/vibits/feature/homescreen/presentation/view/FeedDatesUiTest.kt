package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class FeedDatesUiTest {
  private val today = LocalDate(2026, 12, 30)
  private val records =
    journal(
      lists = listOf(habitList("2026-01-01T12:00:00Z", "exercise" to "Exercise", id = "c1")),
      days = listOf(day("2025-12-30", "exercise"), day("2026-12-30", "exercise")),
    )

  @Test
  fun `when two habit days share the day and month then their years tell them apart`() =
    inBothLayouts { wideLayout ->
      val features =
        testFeatures(
          AppState(appMode = AppMode.OFFLINE, selectedScreen = Screen.FEED, periodStartDate = today),
          loadedFeed(records, AppMode.OFFLINE),
          HabitsState(),
        )
      setVibitsAppForTest(features, today = { today }, clock = { today }, wideLayout = wideLayout)
      waitForIdle()

      onNodeWithText("Dec 30, 2026").assertExists()
      onNodeWithText("Dec 30, 2025").assertExists()
    }
}
