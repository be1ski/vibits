package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class AppLayoutUiTest {
  private var roomWidth by mutableStateOf(830.dp)

  @Test
  fun `when the room of the app changes inside a wide window then the room decides on the layout`() =
    runDesktopComposeUiTest(width = 956, height = 700) {
      val graph = TestFeaturesGraph(AppFakes(AppMode.OFFLINE))
      try {
        setContent {
          Box(Modifier.width(roomWidth)) {
            AppLayout { wideLayout -> VibitsTheme(wideLayout = wideLayout) { TestAppRoot(graph) } }
          }
        }
        assertNarrowLayout()

        roomWidth = 910.dp
        waitForIdle()
        onNodeWithTag("desktop_nav_feed").assertExists()
        onNodeWithTag("app_nav_feed").assertDoesNotExist()

        roomWidth = 830.dp
        assertNarrowLayout()
      } finally {
        graph.close()
      }
    }

  private fun ComposeUiTest.assertNarrowLayout() {
    waitForIdle()
    onNodeWithTag("app_nav_feed").assertExists()
    onNodeWithTag("desktop_nav_feed").assertDoesNotExist()
  }
}
