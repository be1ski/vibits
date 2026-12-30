package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.material3.Text
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import space.be1ski.vibits.core.ui.date.rememberDateFormatter
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class RangeLabelUiTest {
  private val today = LocalDate(2026, 12, 30)
  private val december = ActivityRange.Month(2026, Month.DECEMBER)
  private val lastYearsWeek = ActivityRange.Week(LocalDate(2025, 12, 22))

  @Test
  fun `when a month is shown then its label follows the order of the language`() {
    assertLabel("en", december, "Dec 2026")
    assertLabel("ja", december, "2026年12月")
    assertLabel("zh", december, "2026年12月")
  }

  @Test
  fun `when a week of last year is shown then its label follows the order of the language`() {
    assertLabel("en", lastYearsWeek, "Dec 22 - Dec 28, 2025")
    assertLabel("de", lastYearsWeek, "22. Dez - 28. Dez 2025")
    assertLabel("ja", lastYearsWeek, "2025年12月22日 - 12月28日")
  }

  @Test
  fun `when a long week label is on a phone then it stays between the arrows`() =
    withLocale("pt") {
      runDesktopComposeUiTest(width = 360, height = 800) {
        setContent {
          TimeRangeControls(
            selectedTab = TimeRangeTab.WEEKS,
            rangeLabel = formatRangeLabel(ActivityRange.Week(LocalDate(2025, 12, 29)), rememberDateFormatter(), today),
            successRate = 0.55f,
            canGoBack = true,
            canGoForward = true,
            onTabChange = {},
            onNavigateBack = {},
            onNavigateForward = {},
          )
        }

        onNodeWithText("29 de Dez de 2025 – 4 de Jan de 2026").assertExists()
        val label = onNodeWithTag(AppShellTestTags.PERIOD_LABEL).getUnclippedBoundsInRoot()
        val badge = onNodeWithText("55%").getUnclippedBoundsInRoot()
        val previous = onNodeWithContentDescription("Anterior").getUnclippedBoundsInRoot()
        val next = onNodeWithContentDescription("Próximo").getUnclippedBoundsInRoot()
        assertTrue(previous.right <= label.left, "the label starts at ${label.left}, the arrow ends at ${previous.right}")
        assertTrue(badge.right <= next.left, "the badge ends at ${badge.right}, the arrow starts at ${next.left}")
      }
    }

  private fun assertLabel(
    languageTag: String,
    range: ActivityRange,
    expected: String,
  ) = withLocale(languageTag) {
    runCompactUiTest {
      setContent { Text(formatRangeLabel(range, rememberDateFormatter(), today)) }

      onNodeWithText(expected).assertExists()
    }
  }
}
