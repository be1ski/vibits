package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.width
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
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
import space.be1ski.vibits.feature.homescreen.presentation.activityRangeForAppState
import space.be1ski.vibits.feature.homescreen.presentation.noonMemo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class YearGridFitUiTest {
  private val today = LocalDate(2026, 11, 29)
  private val timeZone = TimeZoneContext.System.currentTimeZone()
  private val memos =
    listOf(
      noonMemo(
        "memos/c1",
        """
        #habits/config

        h1 | #habits/h1
        Read twenty pages of a novel before bed without any screens. | #habits/h2
        h3 | #habits/h3
        h4 | #habits/h4
        h5 | #habits/h5
        h6 | #habits/h6
        """.trimIndent(),
        LocalDate(2011, 12, 1),
        timeZone,
      ),
    )
  private val habitMapTags = (1..6).map { StatsTestTags.habitMap("#habits/h$it") }
  private val firstAndLastWeek =
    mapOf(
      2012 to (LocalDate(2011, 12, 26) to LocalDate(2012, 12, 31)),
      2026 to (LocalDate(2025, 12, 29) to LocalDate(2026, 12, 28)),
    )

  @Test
  fun `when wide year 2026 then every week is whole and unclipped`() =
    assertWeeksFit(year = 2026, firstWeek = LocalDate(2025, 12, 29), lastWeek = LocalDate(2026, 12, 28))

  @Test
  fun `when wide year 2012 then every week is whole and unclipped`() =
    assertWeeksFit(year = 2012, firstWeek = LocalDate(2011, 12, 26), lastWeek = LocalDate(2012, 12, 31))

  @Test
  fun `when a phone is 448 dp wide at density 3 then every week of 2026 is whole and unclipped`() =
    assertPhoneFits(widthPx = 1344, density = 3f, Screen.HABITS, year = 2026)

  @Test
  fun `when a phone is 360 dp wide at density 3 then every week of 2026 is whole and unclipped`() =
    assertPhoneFits(widthPx = 1080, density = 3f, Screen.HABITS, year = 2026)

  @Test
  fun `when a phone is 360 dp wide at density 3 then every one of the 54 weeks of 2012 is whole and unclipped`() =
    assertPhoneFits(widthPx = 1080, density = 3f, Screen.HABITS, year = 2012)

  @Test
  fun `when a phone is 360 dp wide at density 3_5 then every week of 2026 is whole and unclipped`() =
    assertPhoneFits(widthPx = 1260, density = 3.5f, Screen.HABITS, year = 2026)

  @Test
  fun `when a phone is 320 dp wide at density 2 then every week of 2026 is whole and unclipped`() =
    assertPhoneFits(widthPx = 640, density = 2f, Screen.HABITS, year = 2026)

  @Test
  fun `when a phone is 320 dp wide at density 1_625 then every week of 2026 is whole and unclipped`() =
    assertPhoneFits(widthPx = 520, density = 1.625f, Screen.HABITS, year = 2026)

  @Test
  fun `when the 54 weeks of 2012 fill 891 px at density 2_625 exactly then a week is 12 px wide`() =
    withEnglishLocale {
      runDesktopComposeUiTest(width = 891, height = 2992) {
        startApp(TimeRangeTab.YEARS, LocalDate(2012, 1, 1), Screen.HABITS, wideLayout = false, density = Density(2.625f))

        val lastWeek = assertUnclipped(StatsTestTags.SUMMARY_MAP, LocalDate(2012, 12, 31))
        assertEquals(12f / 2.625f, lastWeek.width.value, SUB_PIXEL_DP)
      }
    }

  @Test
  fun `when the window is 150 dp wide then every day of the week matrix is whole and unclipped`() = assertDaysFit(Screen.HABITS)

  @Test
  fun `when the window is 150 dp wide then every day of the memos heat map is whole and unclipped`() = assertDaysFit(Screen.STATS)

  @Test
  fun `when a phone is 448 dp wide at density 3 then every weekly bar of 2026 is whole and unclipped`() =
    assertPhoneFits(widthPx = 1344, density = 3f, Screen.STATS, year = 2026)

  @Test
  fun `when a phone is 360 dp wide at density 3 then every weekly bar of 2026 is whole and unclipped`() =
    assertPhoneFits(widthPx = 1080, density = 3f, Screen.STATS, year = 2026)

  @Test
  fun `when a phone is 360 dp wide at density 3 then every one of the 54 weekly bars of 2012 is whole and unclipped`() =
    assertPhoneFits(widthPx = 1080, density = 3f, Screen.STATS, year = 2012)

  @Test
  fun `when a phone is 360 dp wide at density 3_5 then every weekly bar of 2026 is whole and unclipped`() =
    assertPhoneFits(widthPx = 1260, density = 3.5f, Screen.STATS, year = 2026)

  @Test
  fun `when a phone is 320 dp wide at density 2 then every weekly bar of 2026 is whole and unclipped`() =
    assertPhoneFits(widthPx = 640, density = 2f, Screen.STATS, year = 2026)

  @Test
  fun `when a quarter shows the weekday legend then its bars stand on their weeks`() =
    assertQuarterAligned { _, weekStart -> week(StatsTestTags.WEEKLY_CHART, weekStart) }

  @Test
  fun `when a quarter shows the weekday legend then its labels stand on their weeks`() =
    assertQuarterAligned { index, _ -> onNodeWithTag(ContributionGridTestTags.label(index)) }

  @Test
  fun `when wide year 2026 then a week sits on one x across the summary and all maps`() =
    assertWeeksAligned(2026, listOf(LocalDate(2025, 12, 29), LocalDate(2026, 6, 29), LocalDate(2026, 12, 28)))

  @Test
  fun `when wide year 2012 then a week sits on one x across the summary and all maps`() =
    assertWeeksAligned(2012, listOf(LocalDate(2011, 12, 26), LocalDate(2012, 7, 2), LocalDate(2012, 12, 31)))

  @Test
  fun `when a weekly bar is tapped then its week reads like the label of a week`() {
    assertBarTooltip("en", LocalDate(2026, 11, 16), "Nov 16 - Nov 22")
    assertBarTooltip("de", LocalDate(2026, 11, 16), "16. Nov - 22. Nov")
    assertBarTooltip("en", LocalDate(2025, 12, 29), "Dec 29, 2025 – Jan 4, 2026")
  }

  private fun assertBarTooltip(
    languageTag: String,
    weekStart: LocalDate,
    expected: String,
  ) = withLocale(languageTag) {
    runWideUiTest {
      startApp(TimeRangeTab.YEARS, LocalDate(2026, 1, 1), Screen.STATS, wideLayout = true, density = Density(1f))
      onNodeWithTag(StatsTestTags.WEEKLY_CHART).performScrollTo()

      week(StatsTestTags.WEEKLY_CHART, weekStart).performClick()

      onNodeWithText(expected).assertExists()
    }
  }

  private fun assertWeeksFit(
    year: Int,
    firstWeek: LocalDate,
    lastWeek: LocalDate,
  ) = withEnglishLocale {
    runWideUiTest {
      startApp(TimeRangeTab.YEARS, LocalDate(year, 1, 1), Screen.HABITS, wideLayout = true, density = Density(1f))
      assertGridFits(StatsTestTags.SUMMARY_MAP, firstWeek, lastWeek)
    }
  }

  private fun assertPhoneFits(
    widthPx: Int,
    density: Float,
    screen: Screen,
    year: Int,
  ) = withEnglishLocale {
    runDesktopComposeUiTest(width = widthPx, height = 2992) {
      startApp(TimeRangeTab.YEARS, LocalDate(year, 1, 1), screen, wideLayout = false, density = Density(density))

      val (firstWeek, lastWeek) = firstAndLastWeek.getValue(year)
      val charts = if (screen == Screen.STATS) listOf(StatsTestTags.WEEKLY_CHART) else habitMapTags
      (charts + StatsTestTags.SUMMARY_MAP).forEach { gridTag -> assertGridFits(gridTag, firstWeek, lastWeek) }
    }
  }

  /** 150 dp leave 69 dp for the days and their gaps after the label column, less than 7 columns of 10 dp. */
  private fun assertDaysFit(screen: Screen) =
    withEnglishLocale {
      runDesktopComposeUiTest(width = 150, height = 1080) {
        startApp(TimeRangeTab.WEEKS, LocalDate(2026, 11, 23), screen, wideLayout = false, density = Density(1f))

        val days =
          (23..29).map { day ->
            assertUnclipped(onNodeWithTag(StatsTestTags.dayHeading(LocalDate(2026, 11, day))), "day $day")
          }
        assertEquals(List(7) { 8f }, days.map { it.width.value })
        assertTrue(days.last().right.value <= 134f, "the last day ends at ${days.last().right}, past the padding of the screen")
      }
    }

  /** At 1336 px the 14 weeks, their gaps and the legend take the whole width, so one gap too many cuts the last column. */
  private fun assertQuarterAligned(node: ComposeUiTest.(index: Int, weekStart: LocalDate) -> SemanticsNodeInteraction) =
    withEnglishLocale {
      runDesktopComposeUiTest(width = 1336, height = 2992) {
        startApp(TimeRangeTab.QUARTERS, LocalDate(2026, 1, 1), Screen.STATS, wideLayout = false, density = Density(3f))

        listOf(0 to LocalDate(2025, 12, 29), 13 to LocalDate(2026, 3, 30)).forEach { (index, weekStart) ->
          val column = assertUnclipped(StatsTestTags.SUMMARY_MAP, weekStart)
          val bounds = node(index, weekStart).getBoundsInRoot()
          assertEquals(80f / 3f, column.width.value, SUB_PIXEL_DP, "width of week $weekStart")
          assertEquals(column.left.value, bounds.left.value, SUB_PIXEL_DP, "left edge at week $weekStart")
          assertEquals(column.right.value, bounds.right.value, SUB_PIXEL_DP, "right edge at week $weekStart")
        }
      }
    }

  private fun assertWeeksAligned(
    year: Int,
    weekStarts: List<LocalDate>,
  ) = withEnglishLocale {
    runWideUiTest {
      startApp(TimeRangeTab.YEARS, LocalDate(year, 1, 1), Screen.HABITS, wideLayout = true, density = Density(1f))

      weekStarts.forEach { weekStart ->
        val summaryLeft = week(StatsTestTags.SUMMARY_MAP, weekStart).getUnclippedBoundsInRoot().left
        habitMapTags.forEach { mapTag ->
          val left = week(mapTag, weekStart).getUnclippedBoundsInRoot().left
          assertEquals(summaryLeft.value, left.value, SUB_PIXEL_DP, "week $weekStart in $mapTag at $left, in the summary at $summaryLeft")
        }
      }
      (listOf(StatsTestTags.SUMMARY_MAP) + habitMapTags).forEach { gridTag ->
        assertGridFits(gridTag, firstWeek = weekStarts.first(), lastWeek = weekStarts.last())
      }
    }
  }

  private fun ComposeUiTest.assertGridFits(
    gridTag: String,
    firstWeek: LocalDate,
    lastWeek: LocalDate,
  ) {
    onNodeWithTag(gridTag).performScrollTo()
    val weeks = onNode(hasTestTag(ContributionGridTestTags.WEEKS) and hasAnyAncestor(hasTestTag(gridTag)))
    weeks.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.HorizontalScrollAxisRange))

    val first = assertUnclipped(gridTag, firstWeek)
    val last = assertUnclipped(gridTag, lastWeek)

    assertTrue(first.width.value > 0f, "first week in $gridTag has no width")
    assertEquals(first.width.value, last.width.value, SUB_PIXEL_DP, "last week in $gridTag is narrower than the first")
    val weeksRight = weeks.getUnclippedBoundsInRoot().right
    assertTrue(last.right <= weeksRight, "last week in $gridTag ends at ${last.right}, past the grid at $weeksRight")
  }

  private fun ComposeUiTest.startApp(
    tab: TimeRangeTab,
    periodStartDate: LocalDate,
    screen: Screen,
    wideLayout: Boolean,
    density: Density,
  ) {
    val appState =
      AppState(
        appMode = AppMode.DEMO,
        selectedScreen = screen,
        habitsTimeRangeTab = tab,
        postsTimeRangeTab = tab,
        periodStartDate = periodStartDate,
      )
    val range = activityRangeForAppState(appState, today)
    val features =
      testFeatures(
        appState = appState,
        memosState = MemosState(memos = memos, initialDataLoaded = true),
        habitsState = HabitsState(activityDataCache = ActivityMode.entries.associate { mode -> weeklyData(range, mode) }),
      )
    setContent {
      CompositionLocalProvider(LocalDensity provides density) {
        VibitsAppForTest(features, today = today, clock = { today }, wideLayout = wideLayout)
      }
    }
    waitForIdle()
  }

  private fun weeklyData(
    range: ActivityRange,
    mode: ActivityMode,
  ) = ActivityCacheKey(range, mode, AppMode.DEMO) to
    CalculateActivityDataUseCase(BuildActivityDataUseCase(BuildDayDataUseCase()))(memos, today)(range, mode)

  private fun ComposeUiTest.week(
    gridTag: String,
    weekStart: LocalDate,
  ): SemanticsNodeInteraction = onNode(hasTestTag(ContributionGridTestTags.week(weekStart)) and hasAnyAncestor(hasTestTag(gridTag)))

  private fun ComposeUiTest.assertUnclipped(
    gridTag: String,
    weekStart: LocalDate,
  ) = assertUnclipped(week(gridTag, weekStart), "week $weekStart in $gridTag")

  private fun assertUnclipped(
    column: SemanticsNodeInteraction,
    name: String,
  ): DpRect {
    val unclipped = column.getUnclippedBoundsInRoot()
    val clipped = column.getBoundsInRoot()
    assertEquals(unclipped.left.value, clipped.left.value, SUB_PIXEL_DP, "$name is clipped on the left")
    assertEquals(unclipped.right.value, clipped.right.value, SUB_PIXEL_DP, "$name is clipped on the right")
    return unclipped
  }

  private companion object {
    const val SUB_PIXEL_DP = 0.1f
  }
}
