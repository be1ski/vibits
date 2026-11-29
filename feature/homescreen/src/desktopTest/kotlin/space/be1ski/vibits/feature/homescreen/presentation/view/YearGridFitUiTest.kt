package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.width
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateActivityDataUseCase
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.habits.presentation.view.components.ContributionGridTestTags
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.noonMemo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class YearGridFitUiTest {
  private val today = LocalDate(2026, 11, 29)
  private val timeZone = TimeZone.currentSystemDefault()
  private val memos =
    listOf(noonMemo("memos/c1", "#habits/config\n\nExercise | #habits/exercise | #4CAF50", LocalDate(2011, 12, 1), timeZone))
  private val inSummary = hasAnyAncestor(hasTestTag(StatsTestTags.SUMMARY_MAP))

  @Test
  fun `when wide year 2026 then every week is whole and unclipped`() =
    assertWeeksFit(year = 2026, firstWeek = LocalDate(2025, 12, 29), lastWeek = LocalDate(2026, 12, 28))

  @Test
  fun `when wide year 2012 then every week is whole and unclipped`() =
    assertWeeksFit(year = 2012, firstWeek = LocalDate(2011, 12, 26), lastWeek = LocalDate(2012, 12, 31))

  private fun assertWeeksFit(
    year: Int,
    firstWeek: LocalDate,
    lastWeek: LocalDate,
  ) = withEnglishLocale {
    runWideUiTest {
      startApp(ActivityRange.Year(year))
      val weeks = summary(ContributionGridTestTags.WEEKS)
      weeks.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.HorizontalScrollAxisRange))

      val first = assertUnclipped(firstWeek)
      val last = assertUnclipped(lastWeek)

      assertTrue(first.width.value > 0f, "first week has no width")
      assertEquals(first.width.value, last.width.value, HALF_DP, "last week is narrower than the first")
      val weeksRight = weeks.getUnclippedBoundsInRoot().right
      assertTrue(last.right <= weeksRight, "last week ends at ${last.right}, past the grid at $weeksRight")
    }
  }

  private fun ComposeUiTest.startApp(range: ActivityRange.Year) {
    val features =
      testFeatures(
        appState =
          AppState(
            appMode = AppMode.DEMO,
            selectedScreen = Screen.HABITS,
            habitsTimeRangeTab = TimeRangeTab.YEARS,
            periodStartDate = LocalDate(range.year, 1, 1),
          ),
        memosState = MemosState(memos = memos, initialDataLoaded = true),
        habitsState = HabitsState(activityDataCache = mapOf(yearCache(range))),
      )
    setContent { VibitsAppForTest(features, today = today, clock = { today }, wideLayout = true) }
    waitForIdle()
  }

  private fun yearCache(range: ActivityRange.Year) =
    ActivityCacheKey(range, ActivityMode.HABITS, AppMode.DEMO) to
      CalculateActivityDataUseCase(BuildActivityDataUseCase(BuildDayDataUseCase()))(range, ActivityMode.HABITS, memos, today)

  private fun ComposeUiTest.summary(tag: String): SemanticsNodeInteraction = onNode(hasTestTag(tag) and inSummary)

  private fun ComposeUiTest.assertUnclipped(weekStart: LocalDate) =
    summary(ContributionGridTestTags.week(weekStart)).performScrollTo().let { week ->
      val unclipped = week.getUnclippedBoundsInRoot()
      val clipped = week.getBoundsInRoot()
      assertEquals(unclipped.left.value, clipped.left.value, HALF_DP, "week $weekStart is clipped on the left")
      assertEquals(unclipped.right.value, clipped.right.value, HALF_DP, "week $weekStart is clipped on the right")
      unclipped
    }

  private companion object {
    const val HALF_DP = 0.5f
  }
}
