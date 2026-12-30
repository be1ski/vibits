package space.be1ski.vibits.desktop.view

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import java.awt.event.InputEvent
import kotlin.test.Test
import kotlin.test.assertEquals

class VibitsMenuBarTest {
  @Test
  fun `when the system uses Command for menus then the shortcut takes Meta`() {
    assertEquals(KeyShortcut(Key.N, meta = true), menuShortcut(Key.N, InputEvent.META_DOWN_MASK))
  }

  @Test
  fun `when the system uses Ctrl for menus then the shortcut takes Ctrl`() {
    assertEquals(KeyShortcut(Key.N, ctrl = true), menuShortcut(Key.N, InputEvent.CTRL_DOWN_MASK))
  }
}
