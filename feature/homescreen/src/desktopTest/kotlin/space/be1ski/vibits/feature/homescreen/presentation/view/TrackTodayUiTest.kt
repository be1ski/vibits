package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.ClickDateFixture
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TrackTodayUiTest {
  private val sunday = LocalDate(2026, 11, 29)
  private val monday = LocalDate(2026, 11, 30)
  private val week = ActivityRange.Week(LocalDate(2026, 11, 23))
  private val timeZone = TimeZone.currentSystemDefault()
  private val fixture = ClickDateFixture(timeZone)

  @Test
  fun `when the FAB is tapped after midnight then the editor opens on the new date`() =
    withEnglishLocale {
      runCompactUiTest {
        val features = startApp(wideLayout = false)

        onNodeWithContentDescription("Track today").performClick()

        assertEditorOpensOnMonday(features)
      }
    }

  @Test
  fun `when the card Track button is tapped after midnight then the editor opens on the new date`() =
    withEnglishLocale {
      runCompactUiTest {
        val features = startApp(wideLayout = false)

        onNodeWithText("Track").performClick()

        assertEditorOpensOnMonday(features)
      }
    }

  @Test
  fun `when the sidebar Track today is tapped after midnight then the editor opens on the new date`() =
    withEnglishLocale {
      runWideUiTest {
        val features = startApp(wideLayout = true)

        onNodeWithTag(AppShellTestTags.SIDEBAR_TRACK_TODAY).performClick()

        assertEditorOpensOnMonday(features)
      }
    }

  private fun ComposeUiTest.startApp(wideLayout: Boolean): AppFeatures {
    val features =
      testFeatures(
        appState =
          AppState(
            appMode = AppMode.DEMO,
            selectedScreen = Screen.HABITS,
            habitsTimeRangeTab = TimeRangeTab.WEEKS,
            periodStartDate = week.startDate,
          ),
        memosState = MemosState(memos = fixture.memos, initialDataLoaded = true),
        habitsState = HabitsState(activityDataCache = mapOf(weekCache())),
      )
    setVibitsAppForTest(features, today = { sunday }, clock = { monday }, wideLayout = wideLayout)
    waitForIdle()
    return features
  }

  private fun weekCache(): Pair<ActivityCacheKey, CachedActivity> {
    val memos = fixture.memos
    val configTimeline = fixture.timeline
    val weekData =
      BuildActivityDataUseCase(BuildDayDataUseCase()).buildWeekData(
        configTimeline = configTimeline,
        dailyMemos = ExtractDailyMemosUseCase(memos, timeZone),
        timeZone = timeZone,
        memos = memos,
        range = week,
        mode = ActivityMode.HABITS,
        today = sunday,
      )
    val successRate = CalculateSuccessRateUseCase(weekData, week, sunday, configTimeline.firstOrNull()?.date)
    return ActivityCacheKey(week, ActivityMode.HABITS, AppMode.DEMO) to CachedActivity(weekData, configTimeline, successRate)
  }

  private fun assertEditorOpensOnMonday(features: AppFeatures) {
    val editor = (features.habits as RecordingFeature).actions.filterIsInstance<HabitsAction.Editor.OpenEditor>().last()
    assertEquals(monday, editor.day?.date)
    assertEquals(listOf("#habits/exercise", "#habits/water"), editor.config.map { it.tag })
    assertEquals("memos/d30", editor.day?.dailyMemo?.name)
  }
}
