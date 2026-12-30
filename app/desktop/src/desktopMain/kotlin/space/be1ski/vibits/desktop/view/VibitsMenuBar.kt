package space.be1ski.vibits.desktop.view

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.menu_file
import space.be1ski.vibits.core.strings.generated.menu_view
import space.be1ski.vibits.core.strings.generated.nav_feed
import space.be1ski.vibits.core.strings.generated.nav_habits
import space.be1ski.vibits.core.strings.generated.nav_memos
import space.be1ski.vibits.core.strings.generated.nav_settings
import space.be1ski.vibits.core.strings.generated.title_new_memo
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import java.awt.Toolkit
import java.awt.event.InputEvent

@Composable
fun FrameWindowScope.VibitsMenuBar(features: AppFeatures) {
  val menuFileLabel = stringResource(Res.string.menu_file)
  val menuViewLabel = stringResource(Res.string.menu_view)
  val newMemoLabel = stringResource(Res.string.title_new_memo)
  val settingsLabel = stringResource(Res.string.nav_settings)
  val habitsLabel = stringResource(Res.string.nav_habits)
  val memosLabel = stringResource(Res.string.nav_memos)
  val feedLabel = stringResource(Res.string.nav_feed)
  val shortcut = { key: Key -> menuShortcut(key, Toolkit.getDefaultToolkit().menuShortcutKeyMaskEx) }

  MenuBar {
    Menu(menuFileLabel) {
      Item(
        newMemoLabel,
        shortcut = shortcut(Key.N),
        onClick = { features.memos.send(MemosAction.CreateDialog.ShowCreateDialog) },
      )
      Item(
        settingsLabel,
        shortcut = shortcut(Key.Comma),
        onClick = { features.openSettings() },
      )
    }
    Menu(menuViewLabel) {
      Item(
        habitsLabel,
        shortcut = shortcut(Key.One),
        onClick = { features.selectScreen(Screen.HABITS) },
      )
      Item(
        memosLabel,
        shortcut = shortcut(Key.Two),
        onClick = { features.selectScreen(Screen.STATS) },
      )
      Item(
        feedLabel,
        shortcut = shortcut(Key.Three),
        onClick = { features.selectScreen(Screen.FEED) },
      )
    }
  }
}

/** [systemModifier] is the key the system itself uses for menu shortcuts: Command on macOS, Ctrl elsewhere. */
internal fun menuShortcut(
  key: Key,
  systemModifier: Int,
): KeyShortcut =
  KeyShortcut(
    key = key,
    ctrl = systemModifier == InputEvent.CTRL_DOWN_MASK,
    meta = systemModifier == InputEvent.META_DOWN_MASK,
  )
