package space.be1ski.vibits.feature.feed.presentation.view

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.core.utils.logging.Log
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SyncLogDialogUiTest {
  private val systemLocale = Locale.getDefault()

  @BeforeTest
  fun useEnglishAndAnEmptyLog() {
    Locale.setDefault(Locale.ENGLISH)
    Log.clear()
  }

  @AfterTest
  fun restoreLocaleAndLog() {
    Locale.setDefault(systemLocale)
    Log.clear()
  }

  @Test
  fun `when the log is shown then it has the lines of the journal and of its requests, and no others`() =
    runCompactUiTest {
      Log.i("Journal", "The pass has ended")
      Log.w("VibitsApi", "put_thought 422")
      Log.i("Habits", "Calculated a week")

      setThemedContent { SyncLogDialog(onDismiss = {}) }

      onNodeWithTag(FeedTestTags.SYNC_LOG_DIALOG).assertIsDisplayed()
      onNodeWithText("Sync logs (2)").assertIsDisplayed()
      onNodeWithText("The pass has ended").assertIsDisplayed()
      onNodeWithText("put_thought 422").assertIsDisplayed()
      onNodeWithText("Calculated a week").assertDoesNotExist()
    }

  @Test
  fun `when Clear is clicked then the log is empty, and Close closes it`() =
    runCompactUiTest {
      var closed = 0
      Log.i("Journal", "The pass has ended")
      setThemedContent { SyncLogDialog(onDismiss = { closed++ }) }

      onNodeWithText("Clear").performClick()

      onNodeWithText("Sync logs (0)").assertIsDisplayed()
      onNodeWithText("No logs yet").assertIsDisplayed()
      assertEquals(emptyList(), Log.logs)
      assertEquals(0, closed)
      onNodeWithText("Close").performClick()
      assertEquals(1, closed)
    }
}
