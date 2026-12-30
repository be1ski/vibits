package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runWideUiTest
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
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class WeekOnAPhoneUiTest {
  private val today = LocalDate(2026, 11, 29)
  private val timeZone = TimeZoneContext.System.currentTimeZone()
  private val config =
    noonMemo("memos/c1", "#habits/config\n\n$LONG_NAME | #habits/read\nGym | #habits/gym", LocalDate(2026, 11, 2), timeZone)
  private val twelveNotes = (1..12).map { noonMemo("memos/n$it", "Note $it", LocalDate(2026, 11, 24), timeZone) }
  private val memos = twelveNotes + config
  private val week = (23..29).map { LocalDate(2026, 11, it) }
  private val inStats = hasAnyAncestor(hasTestTag(StatsTestTags.STATS_SCREEN))
  private val isText = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)

  @Test
  fun `when a phone is 320 dp wide then the week of the habits fits it at every density and font scale`() =
    onSmallPhones(Screen.HABITS) { density -> assertWeekFits("$density") }

  @Test
  fun `when a phone is 320 dp wide then the week of the notes fits it at every density and font scale`() =
    onSmallPhones(Screen.STATS) { density ->
      assertWeekFits("$density")
      assertFits(onNode(hasText("12") and inStats), heading(LocalDate(2026, 11, 24)), "the count of 12 notes at $density")
    }

  @Test
  fun `when a phone is 320 dp wide then a long habit name takes two lines and ends with an ellipsis`() =
    onSmallPhones(Screen.HABITS) { density ->
      val name = onNode(hasText(LONG_NAME) and inStats).textLayout()
      assertEquals(2, name.lineCount, "lines at $density")
      assertTrue(name.isLineEllipsized(1), "the name is cut without an ellipsis at $density")
    }

  @Test
  fun `when the font is twice as large then the weekdays fit a phone 320 dp wide in every language`() =
    LANGUAGES.forEach { language ->
      withLocale(language) {
        runDesktopComposeUiTest(width = 320, height = 1080) {
          startApp(Screen.HABITS, wideLayout = false, Density(1f, fontScale = 2f))
          week.forEach { date -> assertFits(weekday(date), heading(date), "$date in $language") }
        }
      }
    }

  @Test
  fun `when the window is 900 dp wide then the label column takes 200 dp and a long name still gets its second line`() =
    withEnglishLocale {
      runWideUiTest {
        startApp(Screen.HABITS, wideLayout = true, Density(1f))

        val name = onNode(hasText(LONG_NAME) and inStats)
        assertEquals(200f, name.getUnclippedBoundsInRoot().width.value)
        assertEquals(2, name.textLayout().lineCount)
        assertEquals(200f, onNode(hasText("Gym") and inStats).getUnclippedBoundsInRoot().width.value)
      }
      runWideUiTest {
        startApp(Screen.STATS, wideLayout = true, Density(1f))

        assertEquals(200f, onNode(hasText("Night") and inStats).getUnclippedBoundsInRoot().width.value)
      }
    }

  private fun onSmallPhones(
    screen: Screen,
    block: ComposeUiTest.(Density) -> Unit,
  ) = withEnglishLocale {
    listOf(Density(1f, 1f), Density(1f, 2f), Density(2.625f, 1f), Density(2.625f, 2f)).forEach { density ->
      runDesktopComposeUiTest(width = (320 * density.density).toInt(), height = (1080 * density.density).toInt()) {
        startApp(screen, wideLayout = false, density)
        block(density)
      }
    }
  }

  private fun ComposeUiTest.assertWeekFits(name: String) {
    val headings = week.map { heading(it) }
    assertTrue(headings.first().left.value >= 0f, "the first day starts at ${headings.first().left} at $name")
    assertTrue(headings.last().right.value <= 320f, "the last day ends at ${headings.last().right} at $name")
    assertTrue(headings.all { it.width.value >= 20f }, "a day is ${headings.minOf { it.width }} wide at $name")

    week.forEachIndexed { index, date ->
      assertFits(weekday(date), headings[index], "the weekday of $date at $name")
      assertFits(onNode(hasText("${date.day}") and inStats), headings[index], "the date of $date at $name")
    }
  }

  private fun ComposeUiTest.heading(date: LocalDate): DpRect = onNodeWithTag(StatsTestTags.dayHeading(date)).getUnclippedBoundsInRoot()

  private fun ComposeUiTest.weekday(date: LocalDate): SemanticsNodeInteraction =
    onNode(isText and hasAnyAncestor(hasTestTag(StatsTestTags.dayHeading(date))))

  /** The date and the counts of a day stand under its [heading] in cells of the same width and height. */
  private fun assertFits(
    text: SemanticsNodeInteraction,
    heading: DpRect,
    name: String,
  ) {
    val layout = text.textLayout()
    val lines = layout.multiParagraph
    assertEquals(1, lines.lineCount, "lines of $name")
    assertFalse(lines.didExceedMaxLines, "$name has no room for its last letters")
    val width = lines.getLineWidth(0)
    assertTrue(width <= layout.size.width + ROUNDING_PX, "$name is $width px wide and cut to ${layout.size}")
    assertTrue(lines.height <= layout.size.height + ROUNDING_PX, "$name is ${lines.height} px high and cut to ${layout.size}")
    val bounds = text.getUnclippedBoundsInRoot()
    assertTrue(bounds.left >= heading.left - SUB_PIXEL, "$name starts before its cell: $bounds in $heading")
    assertTrue(bounds.right <= heading.right + SUB_PIXEL, "$name ends after its cell: $bounds in $heading")
    assertTrue(bounds.height <= heading.height + SUB_PIXEL, "$name is higher than its cell: $bounds in $heading")
  }

  private fun ComposeUiTest.startApp(
    screen: Screen,
    wideLayout: Boolean,
    density: Density,
  ) {
    val appState =
      AppState(
        appMode = AppMode.DEMO,
        selectedScreen = screen,
        habitsTimeRangeTab = TimeRangeTab.WEEKS,
        postsTimeRangeTab = TimeRangeTab.WEEKS,
        periodStartDate = today,
      )
    val range = activityRangeForAppState(appState, today)
    val calculate = CalculateActivityDataUseCase(BuildActivityDataUseCase(BuildDayDataUseCase()))(memos, today)
    val features =
      testFeatures(
        appState = appState,
        memosState = MemosState(memos = memos, initialDataLoaded = true),
        habitsState =
          HabitsState(
            activityDataCache = ActivityMode.entries.associate { ActivityCacheKey(range, it, AppMode.DEMO) to calculate(range, it) },
          ),
      )
    setContent {
      CompositionLocalProvider(LocalDensity provides density) {
        VibitsAppForTest(features, today = today, clock = { today }, wideLayout = wideLayout)
      }
    }
    waitForIdle()
  }

  private companion object {
    const val LONG_NAME = "Read twenty pages of a novel before bed without any screens"
    const val ROUNDING_PX = 0.1f
    val SUB_PIXEL = 0.1.dp
    val LANGUAGES =
      listOf(
        "ar",
        "az",
        "be",
        "de",
        "en",
        "es",
        "fr",
        "hi",
        "ja",
        "ka",
        "kk",
        "ky",
        "pt",
        "ro",
        "ru",
        "tg",
        "tk",
        "uk",
        "uz",
        "zh",
      )
  }
}
