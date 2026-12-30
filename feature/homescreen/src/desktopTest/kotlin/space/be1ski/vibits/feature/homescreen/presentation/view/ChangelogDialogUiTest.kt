package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import space.be1ski.vibits.core.ui.date.rememberDateFormatter
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.feature.changelog.domain.model.ChangelogEntry
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class ChangelogDialogUiTest {
  @Test
  fun `when an entry has an ISO date then its title shows the date in the order of the language`() {
    assertTitle("en", date = "2026-12-01", expected = "Release (Dec 1, 2026)")
    assertTitle("de", date = "2026-12-01", expected = "Release (1. Dez 2026)")
  }

  @Test
  fun `when the date of an entry is not an ISO date then its title shows the text as it is`() =
    assertTitle("en", date = "December 2026", expected = "Release (December 2026)")

  private fun assertTitle(
    languageTag: String,
    date: String,
    expected: String,
  ) = withLocale(languageTag) {
    runCompactUiTest {
      val entry = ChangelogEntry(version = "1.0.0", title = "Release", body = "", date = date)
      setContent { ChangelogDialog(listOf(entry), rememberDateFormatter(), onDismiss = {}) }

      onNodeWithText(expected).assertExists()
    }
  }
}
