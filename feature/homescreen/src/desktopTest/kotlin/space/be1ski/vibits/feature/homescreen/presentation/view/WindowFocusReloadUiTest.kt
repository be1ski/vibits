package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.awt.ComposePanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.presentation.view.ReloadOnReturnUiTest.ReturnScreen
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import java.awt.Dimension
import java.awt.event.WindowEvent
import javax.swing.JFrame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

/**
 * The window is never shown, so the test takes no focus from the computer. Compose draws no frames in it: the first
 * composition and its effects run, a recomposition does not.
 */
class WindowFocusReloadUiTest {
  @Test
  fun `when the window gets the focus back after 60 seconds then one pass starts`() =
    windowTest { window, screen ->
      window.moveFocus(isFocused = false)
      screen.fakes.clock.move(60.seconds)
      assertEquals(emptyList(), screen.online.calls)

      window.moveFocus(isFocused = true)

      assertEquals(listOf("synchronize"), screen.online.calls)
    }

  @Test
  fun `when the window gets the focus back after 59 seconds then no pass starts`() =
    windowTest { window, screen ->
      window.moveFocus(isFocused = false)
      screen.fakes.clock.move(59.seconds)
      window.moveFocus(isFocused = true)

      assertEquals(emptyList(), screen.online.calls)
    }

  @Test
  fun `when the window is minimized and restored with the focus after 60 seconds then one pass starts`() =
    windowTest { window, screen ->
      window.minimize()
      screen.fakes.clock.move(60.seconds)
      assertEquals(emptyList(), screen.online.calls)

      window.restore()

      assertEquals(listOf("synchronize"), screen.online.calls)
    }

  /** The app in a window that has the focus, after its first pass. All of it runs on the event thread. */
  private fun windowTest(block: (HiddenWindow, ReturnScreen) -> Unit) =
    runBlocking(Dispatchers.Main) {
      val screen = ReturnScreen(journal(thoughts = listOf(thought("an old note", "2026-11-30T12:00:00Z"))))
      val window = HiddenWindow()
      try {
        val panel = ComposePanel()
        panel.preferredSize = Dimension(540, 1080)
        panel.setContent { VibitsTheme(wideLayout = false) { TestAppRoot(screen.graph) } }
        window.contentPane.add(panel)
        window.pack()
        withTimeout(10.seconds) {
          screen.features.feed.state
            .first { it.initialDataLoaded }
        }
        block(window, screen)
      } finally {
        window.dispose()
        screen.graph.close()
      }
    }

  private class HiddenWindow : JFrame() {
    private var hasFocus = true

    override fun isFocused(): Boolean = hasFocus

    fun moveFocus(isFocused: Boolean) {
      hasFocus = isFocused
      if (isFocused) {
        val event = WindowEvent(this, WindowEvent.WINDOW_GAINED_FOCUS)
        windowFocusListeners.forEach { it.windowGainedFocus(event) }
      } else {
        val event = WindowEvent(this, WindowEvent.WINDOW_LOST_FOCUS)
        windowFocusListeners.forEach { it.windowLostFocus(event) }
      }
    }

    fun minimize() {
      val event = WindowEvent(this, WindowEvent.WINDOW_ICONIFIED)
      windowListeners.forEach { it.windowIconified(event) }
    }

    fun restore() {
      val event = WindowEvent(this, WindowEvent.WINDOW_DEICONIFIED)
      windowListeners.forEach { it.windowDeiconified(event) }
    }
  }
}
