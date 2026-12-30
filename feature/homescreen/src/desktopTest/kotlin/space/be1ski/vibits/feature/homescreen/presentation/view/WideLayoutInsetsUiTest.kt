package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import space.be1ski.vibits.feature.settings.presentation.view.SettingsTestTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** The window is 900 x 700 with density 1, so a dp is a pixel. */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class WideLayoutInsetsUiTest {
  private val noInsets = object : PlatformWindowInsets {}
  private val phoneInLandscape =
    object : PlatformWindowInsets {
      override val displayCutout = PlatformInsets(left = 40, top = 0, right = 0, bottom = 0)
      override val systemBars = PlatformInsets(left = 0, top = 30, right = 50, bottom = 20)
    }
  private val phoneWithKeyboard =
    object : PlatformWindowInsets by phoneInLandscape {
      override val ime = PlatformInsets(left = 0, top = 0, right = 0, bottom = 300)
    }

  @Test
  fun `when system bars cover the edges then the sidebar items move in and keep their size`() {
    val title = moved { onNodeWithText("Vibits") }
    val settingsItem = moved { onNodeWithTag(AppShellTestTags.SIDEBAR_SETTINGS) }

    assertEquals(Shift(left = 40f, top = 30f, right = 40f, bottom = 30f), title)
    assertEquals(Shift(left = 40f, top = -20f, right = 40f, bottom = -20f), settingsItem)
  }

  @Test
  fun `when system bars cover the edges then the screen moves in from them`() =
    assertEquals(
      Shift(left = 40f, top = 30f, right = -50f, bottom = -20f),
      moved { onNodeWithTag(AppShellTestTags.PERIOD_PAGER) },
    )

  @Test
  fun `when system bars cover the edges then the Settings page moves in from them once`() =
    assertEquals(
      Shift(left = 40f, top = 30f, right = -50f, bottom = -20f),
      moved(SettingsState(isOpen = true)) { onNodeWithTag(SettingsTestTags.SETTINGS_PAGE) },
    )

  @Test
  fun `when the Settings page moves in then its dialog does not move with it`() =
    assertEquals(
      Shift(left = 0f, top = 0f, right = 0f, bottom = 0f),
      moved(SettingsState(isOpen = true, showLogsDialog = true)) { onNode(isDialog()) },
    )

  @Test
  fun `when system bars cover the edges then the backgrounds still reach them`() =
    shellTest(phoneInLandscape, SettingsState()) {
      val pixels = onRoot().captureToImage().toPixelMap()
      val sidebar = pixels[200, 400]
      val content = pixels[600, 400]

      assertNotEquals(sidebar, content)
      assertEquals(listOf(sidebar, sidebar), listOf(pixels[0, 0], pixels[0, 699]))
      assertEquals(listOf(content, content), listOf(pixels[899, 0], pixels[899, 699]))
    }

  @Test
  fun `when system bars cover the edges then the sidebar scrolls between them`() =
    assertEquals(
      Shift(left = 40f, top = 30f, right = 40f, bottom = -20f),
      moved { onNode(hasScrollAction() and hasAnyDescendant(hasTestTag(AppShellTestTags.SIDEBAR_SETTINGS))) },
    )

  @Test
  fun `when the keyboard opens then neither the Settings page nor the sidebar moves`() {
    val settingsOpen = SettingsState(isOpen = true)
    val page = moved(settingsOpen, phoneInLandscape, phoneWithKeyboard) { onNodeWithTag(SettingsTestTags.SETTINGS_PAGE) }
    val settingsItem = moved(settingsOpen, phoneInLandscape, phoneWithKeyboard) { onNodeWithTag(AppShellTestTags.SIDEBAR_SETTINGS) }

    assertEquals(Shift(left = 0f, top = 0f, right = 0f, bottom = 0f), page)
    assertEquals(Shift(left = 0f, top = 0f, right = 0f, bottom = 0f), settingsItem)
  }

  private data class Shift(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
  )

  /** How far the edges of [node] move when the insets of the window change. */
  private fun moved(
    settingsState: SettingsState = SettingsState(),
    from: PlatformWindowInsets = noInsets,
    to: PlatformWindowInsets = phoneInLandscape,
    node: ComposeUiTest.() -> SemanticsNodeInteraction,
  ): Shift {
    val (before, after) =
      listOf(from, to).map { insets ->
        var bounds = Rect.Zero
        shellTest(insets, settingsState) { bounds = node().fetchSemanticsNode().boundsInWindow }
        bounds
      }
    return Shift(after.left - before.left, after.top - before.top, after.right - before.right, after.bottom - before.bottom)
  }

  private fun shellTest(
    insets: PlatformWindowInsets,
    settingsState: SettingsState,
    block: ComposeUiTest.() -> Unit,
  ) = withEnglishLocale {
    val today = LocalDate(2026, 12, 30)
    val features =
      testFeatures(
        appState = AppState(appMode = AppMode.OFFLINE, periodStartDate = today, selectedScreen = Screen.HABITS, autoLoaded = true),
        memosState = MemosState(initialDataLoaded = true, isOfflineMode = true),
        habitsState = HabitsState(),
        settingsState = settingsState,
      )
    runWideUiTest {
      setContent {
        CompositionLocalProvider(LocalPlatformWindowInsets provides insets) {
          VibitsAppForTest(features, today, { today }, wideLayout = true)
        }
      }
      waitForIdle()
      block()
    }
  }
}
