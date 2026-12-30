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

@Composable
fun FrameWindowScope.VibitsMenuBar(features: AppFeatures) {
  val menuFileLabel = stringResource(Res.string.menu_file)
  val menuViewLabel = stringResource(Res.string.menu_view)
  val newMemoLabel = stringResource(Res.string.title_new_memo)
  val settingsLabel = stringResource(Res.string.nav_settings)
  val habitsLabel = stringResource(Res.string.nav_habits)
  val memosLabel = stringResource(Res.string.nav_memos)
  val feedLabel = stringResource(Res.string.nav_feed)

  MenuBar {
    Menu(menuFileLabel) {
      Item(
        newMemoLabel,
        shortcut = KeyShortcut(Key.N, meta = true),
        onClick = { features.memos.send(MemosAction.CreateDialog.ShowCreateDialog) },
      )
      Item(
        settingsLabel,
        shortcut = KeyShortcut(Key.Comma, meta = true),
        onClick = { features.openSettings() },
      )
    }
    Menu(menuViewLabel) {
      Item(
        habitsLabel,
        shortcut = KeyShortcut(Key.One, meta = true),
        onClick = { features.selectScreen(Screen.HABITS) },
      )
      Item(
        memosLabel,
        shortcut = KeyShortcut(Key.Two, meta = true),
        onClick = { features.selectScreen(Screen.STATS) },
      )
      Item(
        feedLabel,
        shortcut = KeyShortcut(Key.Three, meta = true),
        onClick = { features.selectScreen(Screen.FEED) },
      )
    }
  }
}
