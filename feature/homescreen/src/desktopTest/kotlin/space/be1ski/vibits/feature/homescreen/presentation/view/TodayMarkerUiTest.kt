package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateSuccessRateUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractDailyMemosUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.noonUtcMemo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TodayMarkerUiTest {
  private val today = LocalDate(2026, 12, 2)
  private val memos =
    listOf(
      noonUtcMemo(
        "memos/c1",
        "#habits/config\n\nExercise | #habits/exercise | #4CAF50\nWater | #habits/water | #2196F3",
        LocalDate(2026, 11, 1),
      ),
    )
  private val todayMarker = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Today")

  @Test
  fun `when the week contains today then today's column is marked`() =
    inBothLayouts { wideLayout ->
      startApp(ActivityRange.Week(LocalDate(2026, 11, 30)), wideLayout) { today }

      onNodeWithTag(StatsTestTags.WEEK_MATRIX).assertExists()
      onNode(todayMarker).assertExists().assertTextEquals("We")
    }

  @Test
  fun `when the week does not contain today then no column is marked`() =
    inBothLayouts { wideLayout ->
      startApp(ActivityRange.Week(LocalDate(2026, 11, 23)), wideLayout) { today }

      onNodeWithTag(StatsTestTags.WEEK_MATRIX).assertExists()
      onNode(todayMarker).assertDoesNotExist()
    }

  @Test
  fun `when the date moves from monday to tuesday in a filled week then the marker and the tappable day move`() =
    inBothLayouts { wideLayout ->
      val week = ActivityRange.Week(LocalDate(2026, 11, 30))
      var date by mutableStateOf(LocalDate(2026, 11, 30))
      val features = startApp(week, wideLayout) { date }
      onNode(todayMarker).assertTextEquals("Mo")

      date = LocalDate(2026, 12, 1)
      waitForIdle()
      onNode(todayMarker).assertTextEquals("Tu")

      (features.habits as RecordingFeature).setState(HabitsState(activityDataCache = mapOf(weekCache(week, LocalDate(2026, 12, 1)))))
      waitForIdle()
      assertTrue(isDayClickable("Tu"), "Tuesday cell has no click action")
      assertFalse(isDayClickable("We"), "Wednesday cell has a click action")
    }

  private fun ComposeUiTest.isDayClickable(dayHeader: String): Boolean {
    val inMatrix = hasAnyAncestor(hasTestTag(StatsTestTags.WEEK_MATRIX))
    val headerX =
      onNode(hasText(dayHeader) and inMatrix)
        .fetchSemanticsNode()
        .boundsInRoot.center.x
    return onAllNodes(hasClickAction() and inMatrix).fetchSemanticsNodes().any { headerX in it.boundsInRoot.left..it.boundsInRoot.right }
  }

  private fun inBothLayouts(block: ComposeUiTest.(wideLayout: Boolean) -> Unit) {
    withEnglishLocale {
      runWideUiTest { block(true) }
      runCompactUiTest { block(false) }
    }
  }

  private fun ComposeUiTest.startApp(
    week: ActivityRange.Week,
    wideLayout: Boolean,
    today: () -> LocalDate,
  ): AppFeatures {
    val features =
      testFeatures(
        appState =
          AppState(
            appMode = AppMode.DEMO,
            selectedScreen = Screen.HABITS,
            habitsTimeRangeTab = TimeRangeTab.WEEKS,
            periodStartDate = week.startDate,
          ),
        memosState = MemosState(memos = memos, initialDataLoaded = true),
        habitsState = HabitsState(activityDataCache = mapOf(weekCache(week, today()))),
      )
    setVibitsAppForTest(features, today = today, clock = today, wideLayout = wideLayout)
    waitForIdle()
    return features
  }

  private fun weekCache(
    week: ActivityRange.Week,
    today: LocalDate,
  ): Pair<ActivityCacheKey, CachedActivity> {
    val configTimeline = ExtractHabitsConfigUseCase(memos, TimeZone.UTC)
    val weekData =
      BuildActivityDataUseCase(BuildDayDataUseCase()).buildWeekData(
        configTimeline = configTimeline,
        dailyMemos = ExtractDailyMemosUseCase(memos, TimeZone.UTC),
        timeZone = TimeZone.UTC,
        memos = memos,
        range = week,
        mode = ActivityMode.HABITS,
        today = today,
      )
    val successRate = CalculateSuccessRateUseCase(weekData, week, today, configTimeline.firstOrNull()?.date)
    return ActivityCacheKey(week, ActivityMode.HABITS, AppMode.DEMO) to CachedActivity(weekData, configTimeline, successRate)
  }
}
