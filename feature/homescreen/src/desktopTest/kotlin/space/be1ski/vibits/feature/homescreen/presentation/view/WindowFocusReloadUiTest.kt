package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.awt.ComposePanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.presentation.noonMemo
import space.be1ski.vibits.feature.homescreen.presentation.view.ReloadOnReturnUiTest.ReturnScreen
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
  private val today = currentLocalDate()
  private val timeZone = TimeZoneContext.System.currentTimeZone()
  private val note = noonMemo("memos/1", "an old note", today, timeZone)
  private val noteFromPhone = noonMemo("memos/2", "written on the phone", today, timeZone)

  @Test
  fun `when the window gets the focus back after 60 seconds then it syncs once and has the new list`() =
    windowTest { window, screen ->
      window.moveFocus(isFocused = false)
      screen.serve(listOf(noteFromPhone, note))
      screen.fakes.clock.move(60.seconds)
      assertEquals(1, screen.syncs, "only the start")

      window.moveFocus(isFocused = true)

      assertEquals(2, screen.syncs, "the start and the return")
      assertEquals(listOf(noteFromPhone, note), screen.memosState.memos)
    }

  @Test
  fun `when the window gets the focus back after 59 seconds then it does not sync`() =
    windowTest { window, screen ->
      window.moveFocus(isFocused = false)
      screen.fakes.clock.move(59.seconds)
      window.moveFocus(isFocused = true)

      assertEquals(1, screen.syncs, "only the start")
    }

  @Test
  fun `when the window is minimized and restored with the focus after 60 seconds then it syncs once`() =
    windowTest { window, screen ->
      window.minimize()
      screen.fakes.clock.move(60.seconds)
      assertEquals(1, screen.syncs, "only the start")

      window.restore()

      assertEquals(2, screen.syncs, "the start and the return")
    }

  /** The app in a window that has the focus, after its first load. All of it runs on the event thread. */
  private fun windowTest(block: (HiddenWindow, ReturnScreen) -> Unit) =
    runBlocking(Dispatchers.Main) {
      val screen = ReturnScreen(AppMode.ONLINE)
      screen.serve(listOf(note))
      val window = HiddenWindow()
      try {
        val panel = ComposePanel()
        panel.preferredSize = Dimension(540, 1080)
        panel.setContent { VibitsTheme(wideLayout = false) { TestAppRoot(screen.graph) } }
        window.contentPane.add(panel)
        window.pack()
        withTimeout(10.seconds) {
          screen.features.memos.state
            .first { it.initialDataLoaded && !it.hasRequestInFlight }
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
