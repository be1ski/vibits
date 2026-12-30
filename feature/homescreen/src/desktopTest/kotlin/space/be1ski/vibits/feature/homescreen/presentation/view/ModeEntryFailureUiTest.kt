package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import space.be1ski.vibits.feature.mode.presentation.view.ModeSelectionTestTags
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ModeEntryFailureUiTest {
  @Test
  fun `when the chosen mode cannot be stored then the app stays on the selection until a choice is stored`() =
    inBothLayouts { wideLayout ->
      listOf(
        Triple(AppMode.OFFLINE, ModeSelectionTestTags.OFFLINE_CARD, ModeSelectionTestTags.OFFLINE_BUTTON),
        Triple(AppMode.DEMO, ModeSelectionTestTags.DEMO_CARD, ModeSelectionTestTags.DEMO_BUTTON),
      ).forEach { (mode, card, button) ->
        val choice = if (wideLayout) card else button
        val app = TestFeaturesGraph(AppFakes(AppMode.NOT_SELECTED, account = Credentials(baseUrl = "", token = "")))
        try {
          setContent { VibitsTheme(wideLayout = wideLayout) { TestAppRoot(app) } }
          app.fakes.modes.saveFailure = IllegalStateException("the storage is full")

          onNodeWithTag(choice).performClick()
          waitForIdle()

          onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertDoesNotExist()
          val message = hasText("Couldn't save. Try again.")
          onAllNodes(message, useUnmergedTree = true).assertCountEquals(1)
          onNode(message and hasAnyAncestor(hasTestTag(card)), useUnmergedTree = true).assertIsDisplayed()

          app.fakes.modes.saveFailure = null
          onNodeWithTag(choice).performClick()
          waitForIdle()

          assertEquals(mode, app.fakes.modes.storedMode)
          onNodeWithTag(choice).assertDoesNotExist()
          onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertDoesNotExist()
        } finally {
          app.close()
        }
      }
    }
}
