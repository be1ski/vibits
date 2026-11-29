package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateActivityDataUseCase
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.activityRangeForAppState
import space.be1ski.vibits.feature.homescreen.presentation.noonMemo
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class YearMapsUiTest {
  private val today = LocalDate(2026, 11, 29)
  private val timeZone = TimeZone.currentSystemDefault()
  private val habitMemos =
    listOf(
      noonMemo(
        "memos/c1",
        "#habits/config\n\nExercise | #habits/exercise | #4CAF50\nWater | #habits/water | #2196F3",
        LocalDate(2025, 12, 1),
        timeZone,
      ),
      noonMemo("memos/d20", "#habits/daily 2026-11-20\n\n#habits/exercise", LocalDate(2026, 11, 20), timeZone),
    )
  private val inStats = hasAnyAncestor(hasTestTag(StatsTestTags.STATS_SCREEN))
  private val summaryTitle = hasText("Summary") and inStats
  private val anyHabitMap =
    SemanticsMatcher("is a habit map") { node ->
      node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("stats_habit_map_") == true
    }

  @Test
  fun `when compact years with habits then summary title precedes maps with dots`() = assertSummaryThenMaps(TimeRangeTab.YEARS)

  @Test
  fun `when compact quarters with habits then summary title precedes maps with dots`() = assertSummaryThenMaps(TimeRangeTab.QUARTERS)

  @Test
  fun `when compact months with habits then summary title precedes maps with dots`() = assertSummaryThenMaps(TimeRangeTab.MONTHS)

  @Test
  fun `when compact years without habits then no summary title`() =
    withEnglishLocale {
      runCompactUiTest {
        startApp(TimeRangeTab.YEARS, listOf(noonMemo("memos/p1", "Morning walk notes", LocalDate(2026, 11, 20), timeZone)))

        onNodeWithTag(StatsTestTags.SUMMARY_MAP).assertExists()
        onNode(summaryTitle).assertDoesNotExist()
        onNode(anyHabitMap).assertDoesNotExist()
      }
    }

  private fun assertSummaryThenMaps(tab: TimeRangeTab) =
    withEnglishLocale {
      runCompactUiTest {
        startApp(tab, habitMemos)

        val summary = onNodeWithTag(StatsTestTags.SUMMARY_MAP).getUnclippedBoundsInRoot()
        val title = onNode(summaryTitle).getUnclippedBoundsInRoot()
        assertTrue(title.top < summary.top, "title at ${title.top} is not above the summary at ${summary.top}")

        val exercise = onNodeWithTag(StatsTestTags.habitMap(EXERCISE)).getUnclippedBoundsInRoot()
        val water = onNodeWithTag(StatsTestTags.habitMap(WATER)).getUnclippedBoundsInRoot()
        assertTrue(exercise.top >= summary.bottom, "Exercise map at ${exercise.top} is not below the summary at ${summary.bottom}")
        assertTrue(exercise.top < water.top, "maps are not in config order: Exercise ${exercise.top}, Water ${water.top}")

        assertHeader(EXERCISE, "Exercise")
        assertHeader(WATER, "Water")
      }
    }

  private fun ComposeUiTest.assertHeader(
    tag: String,
    name: String,
  ) {
    val inMap = hasAnyAncestor(hasTestTag(StatsTestTags.habitMap(tag)))
    onNode(hasTestTag(StatsTestTags.habitDot(tag)) and inMap).assertExists()
    onNode(hasText(name) and inMap).assertExists()
  }

  private fun ComposeUiTest.startApp(
    tab: TimeRangeTab,
    memos: List<Memo>,
  ) {
    val appState =
      AppState(
        appMode = AppMode.OFFLINE,
        selectedScreen = Screen.HABITS,
        habitsTimeRangeTab = tab,
        periodStartDate = today,
      )
    val range = activityRangeForAppState(appState, today)
    val cache =
      ActivityCacheKey(range, ActivityMode.HABITS, AppMode.OFFLINE) to
        CalculateActivityDataUseCase(BuildActivityDataUseCase(BuildDayDataUseCase()))(range, ActivityMode.HABITS, memos, today)
    val features =
      testFeatures(
        appState = appState,
        memosState = MemosState(memos = memos, initialDataLoaded = true),
        habitsState = HabitsState(activityDataCache = mapOf(cache)),
      )
    setVibitsAppForTest(features, today = { today }, clock = { today }, wideLayout = false)
    waitForIdle()
  }

  private companion object {
    const val EXERCISE = "#habits/exercise"
    const val WATER = "#habits/water"
  }
}
