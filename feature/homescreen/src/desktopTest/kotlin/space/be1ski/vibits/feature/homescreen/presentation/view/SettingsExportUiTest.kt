package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SettingsExportUiTest {
  private val dataFile = "vibits_2026-12-31T10-00-00.json"
  private val exported = "Exported to $dataFile"

  @Test
  fun `when the data of Offline is exported then the settings show for a while where it is`() =
    settingsTest(AppMode.OFFLINE) { fakes ->
      fakes.offlineData.onText = { "the journal as it lies" }

      choose("Export data")

      assertEquals(listOf(dataFile to "the journal as it lies"), fakes.files.exported)
      onNodeWithText(exported).performScrollTo().assertIsDisplayed()

      mainClock.advanceTimeBy(3_100)
      waitForIdle()
      onNodeWithText(exported).assertDoesNotExist()
    }

  @Test
  fun `when the data does not open then the settings say that the export failed`() =
    settingsTest(AppMode.OFFLINE) { fakes ->
      fakes.offlineData.onText = { error("It does not open") }

      choose("Export data")

      onNodeWithText("Export failed").performScrollTo().assertIsDisplayed()
      assertEquals(emptyList(), fakes.files.exported)
    }

  @Test
  fun `when the export fails again then its message has its own time`() =
    settingsTest(AppMode.OFFLINE) { fakes ->
      fakes.files.isFailing = true
      choose("Export logs")
      mainClock.advanceTimeBy(2_000)

      choose("Export logs")
      mainClock.advanceTimeBy(2_000)
      onNodeWithText("Export failed").assertExists()

      mainClock.advanceTimeBy(1_100)
      waitForIdle()
      onNodeWithText("Export failed").assertDoesNotExist()
    }

  @Test
  fun `when the app is in another mode then only the log can be exported`() {
    listOf(AppMode.ONLINE, AppMode.DEMO).forEach { mode ->
      settingsTest(mode) { fakes ->
        openMenu()
        onNodeWithText("Export data").assertDoesNotExist()

        onNodeWithText("Export logs").performClick()
        waitForIdle()

        assertEquals(listOf("logs_2026-12-31T10-00-00.txt"), fakes.files.exported.map { it.first })
      }
    }
  }

  @Test
  fun `when Offline is only chosen in the form then the data of another mode is not offered`() =
    settingsTest(AppMode.DEMO) {
      onNode(hasText("Offline") and hasClickAction()).performScrollTo().performClick()
      openMenu()

      onNodeWithText("Export logs").assertExists()
      onNodeWithText("Export data").assertDoesNotExist()
    }

  private fun ComposeUiTest.choose(item: String) {
    openMenu()
    onNodeWithText(item).performClick()
    waitForIdle()
  }

  private fun ComposeUiTest.openMenu() {
    onNodeWithText("Export").performScrollTo().performClick()
    waitForIdle()
  }

  private fun settingsTest(
    mode: AppMode,
    block: ComposeUiTest.(AppFakes) -> Unit,
  ) = withEnglishLocale {
    runWideUiTest {
      val graph = TestFeaturesGraph(AppFakes(mode))
      try {
        setContent { VibitsTheme(wideLayout = true) { TestAppRoot(graph) } }
        waitForIdle()
        runOnUiThread { graph.features.openSettings() }
        waitForIdle()
        block(graph.fakes)
      } finally {
        graph.close()
      }
    }
  }
}
