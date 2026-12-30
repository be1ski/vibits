package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.date.DateFormatter
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateActivityDataUseCase
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.habits.presentation.view.components.ContributionGrid
import space.be1ski.vibits.feature.habits.presentation.view.components.ContributionGridState
import space.be1ski.vibits.feature.habits.presentation.view.components.ContributionGridTestTags
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.noonMemo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class YearTimelineUiTest {
  private val today = LocalDate(2026, 11, 29)
  private val year = ActivityRange.Year(2026)
  private val timeZone = TimeZoneContext.System.currentTimeZone()
  private val memos =
    listOf(noonMemo("memos/c1", "#habits/config\n\nExercise | #habits/exercise | #4CAF50", LocalDate(2025, 12, 1), timeZone))
  private val inSummary = hasAnyAncestor(hasTestTag(StatsTestTags.SUMMARY_MAP))
  private val firstWeek = LocalDate(2025, 12, 29)
  private val lastWeek = LocalDate(2026, 12, 28)
  private val anchors =
    listOf(
      0 to LocalDate(2025, 12, 29),
      4 to LocalDate(2026, 1, 26),
      8 to LocalDate(2026, 2, 23),
      13 to LocalDate(2026, 3, 30),
      17 to LocalDate(2026, 4, 27),
      22 to LocalDate(2026, 6, 1),
      26 to LocalDate(2026, 6, 29),
      30 to LocalDate(2026, 7, 27),
      35 to LocalDate(2026, 8, 31),
      39 to LocalDate(2026, 9, 28),
      43 to LocalDate(2026, 10, 26),
      48 to LocalDate(2026, 11, 30),
    )
  private val englishMonths = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

  @Test
  fun `when the year grid scrolls then every month label stays over its week`() =
    withEnglishLocale {
      runDesktopComposeUiTest(width = 360, height = 800) {
        startApp()
        val leftBefore = summary(ContributionGridTestTags.week(firstWeek)).getUnclippedBoundsInRoot().left

        summary(ContributionGridTestTags.week(lastWeek)).performScrollTo()

        val leftAfter = summary(ContributionGridTestTags.week(firstWeek)).getUnclippedBoundsInRoot().left
        assertTrue(leftAfter < leftBefore, "first week did not move left: $leftBefore -> $leftAfter")
        anchors.forEachIndexed { month, (index, _) ->
          summary(ContributionGridTestTags.label(index)).assertTextEquals(englishMonths[month])
        }
        assertLabelsOnWeeks(rtl = false, toleranceDp = 0.5f)
      }
    }

  @Test
  fun `when the locale is Arabic then labels anchor at the right edge of their weeks`() {
    val previous = Locale.getDefault()
    Locale.setDefault(Locale.forLanguageTag("ar"))
    try {
      runDesktopComposeUiTest(width = 360, height = 800) {
        startApp(LocalLayoutDirection provides LayoutDirection.Rtl)
        val firstRightBefore = summary(ContributionGridTestTags.week(firstWeek)).getUnclippedBoundsInRoot().right
        val lastRight = summary(ContributionGridTestTags.week(lastWeek)).getUnclippedBoundsInRoot().right
        assertTrue(firstRightBefore > lastRight, "weeks do not run right to left: $firstRightBefore vs $lastRight")
        summary(ContributionGridTestTags.label(0)).assertTextEquals("يناير")

        summary(ContributionGridTestTags.week(lastWeek)).performScrollTo()

        val firstRightAfter = summary(ContributionGridTestTags.week(firstWeek)).getUnclippedBoundsInRoot().right
        assertTrue(firstRightAfter > firstRightBefore, "first week did not move right: $firstRightBefore -> $firstRightAfter")
        assertLabelsOnWeeks(rtl = true, toleranceDp = 0.5f)
      }
    } finally {
      Locale.setDefault(previous)
    }
  }

  @Test
  fun `when the density is fractional then labels still sit on their weeks`() =
    withEnglishLocale {
      runDesktopComposeUiTest(width = 360, height = 800) {
        startApp(LocalDensity provides Density(FRACTIONAL_DENSITY))

        assertLabelsOnWeeks(rtl = false, toleranceDp = HALF_PX / FRACTIONAL_DENSITY)
      }
    }

  @Test
  fun `when the formatter changes then the year labels follow it`() =
    withEnglishLocale {
      runDesktopComposeUiTest(width = 360, height = 800) {
        var formatter by mutableStateOf(monthFormatter(List(englishMonths.size) { "" }))
        setYearGrid { formatter }
        onNodeWithTag(ContributionGridTestTags.label(0)).assertDoesNotExist()

        formatter = monthFormatter(englishMonths)
        waitForIdle()

        onNodeWithTag(ContributionGridTestTags.label(0)).assertTextEquals("Jan")
      }
    }

  @Test
  fun `when a month name cannot fit its span then the label is one ellipsized line`() =
    withEnglishLocale {
      runDesktopComposeUiTest(width = 360, height = 800) {
        val longFormatter = monthFormatter(englishMonths.map { "$it-month-name-that-cannot-fit-any-span" })
        setYearGrid { longFormatter }

        val layout = onNodeWithTag(ContributionGridTestTags.label(0)).textLayout()
        assertEquals(1, layout.lineCount, "line count")
        // A label cut to maxLines = 1 reports didOverflowHeight; didOverflowWidth stays false.
        assertTrue(layout.didOverflowHeight, "the label fits its span, so nothing is ellipsized")
        assertEquals(TextOverflow.Ellipsis, layout.layoutInput.overflow)
      }
    }

  private fun ComposeUiTest.setYearGrid(formatter: () -> DateFormatter) {
    val weekData = yearCache().second.weekData
    setContent {
      ContributionGrid(
        state =
          ContributionGridState(
            weekData = weekData,
            range = year,
            selectedDay = null,
            selectedWeekStart = null,
            isActiveSelection = false,
            scrollState = rememberScrollState(),
            showTimeline = true,
          ),
        dateFormatter = formatter(),
        onDaySelected = {},
        onClearSelection = {},
      )
    }
    waitForIdle()
  }

  private fun monthFormatter(names: List<String>) = DateFormatter(Month.entries.zip(names).toMap(), emptyMap())

  private fun ComposeUiTest.startApp(vararg locals: ProvidedValue<*>) {
    val features =
      testFeatures(
        appState =
          AppState(
            appMode = AppMode.DEMO,
            selectedScreen = Screen.HABITS,
            habitsTimeRangeTab = TimeRangeTab.YEARS,
            periodStartDate = LocalDate(2026, 1, 1),
          ),
        memosState = MemosState(memos = memos, initialDataLoaded = true),
        habitsState = HabitsState(activityDataCache = mapOf(yearCache())),
      )
    setContent {
      CompositionLocalProvider(*locals) {
        VibitsAppForTest(features, today = today, clock = { today }, wideLayout = false)
      }
    }
    waitForIdle()
  }

  private fun yearCache(): Pair<ActivityCacheKey, CachedActivity> =
    ActivityCacheKey(year, ActivityMode.HABITS, AppMode.DEMO) to
      CalculateActivityDataUseCase(BuildActivityDataUseCase(BuildDayDataUseCase()))(year, ActivityMode.HABITS, memos, today)

  private fun ComposeUiTest.summary(tag: String): SemanticsNodeInteraction = onNode(hasTestTag(tag) and inSummary)

  private fun ComposeUiTest.assertLabelsOnWeeks(
    rtl: Boolean,
    toleranceDp: Float,
  ) {
    val labelBounds =
      anchors.map { (index, weekStart) ->
        val label = summary(ContributionGridTestTags.label(index))
        val bounds = label.getUnclippedBoundsInRoot()
        val week = summary(ContributionGridTestTags.week(weekStart)).getUnclippedBoundsInRoot()
        val labelEdge = if (rtl) bounds.right else bounds.left
        val weekEdge = if (rtl) week.right else week.left
        assertEquals(weekEdge.value, labelEdge.value, toleranceDp, "label $index is off its week $weekStart")
        val layout = label.textLayout()
        assertEquals(1, layout.lineCount, "label $index line count")
        assertTrue(
          layout.size.height >= layout.multiParagraph.height,
          "label $index is cut vertically",
        )
        assertTrue(
          !layout.multiParagraph.didExceedMaxLines || layout.layoutInput.overflow == TextOverflow.Ellipsis,
          "label $index is cut without an ellipsis",
        )
        bounds
      }
    labelBounds.zipWithNext().forEachIndexed { k, (current, next) ->
      if (rtl) {
        assertTrue(current.left >= next.right, "labels ${anchors[k].first} and ${anchors[k + 1].first} overlap")
      } else {
        assertTrue(current.right <= next.left, "labels ${anchors[k].first} and ${anchors[k + 1].first} overlap")
      }
    }
  }

  private fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    assertEquals(true, fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results))
    return results.single()
  }

  private companion object {
    const val FRACTIONAL_DENSITY = 1.5f
    const val HALF_PX = 0.5f
  }
}
