package space.be1ski.vibits.feature.homescreen.presentation.view

import space.be1ski.vibits.feature.homescreen.domain.model.Screen

@Suppress("LongParameterList")
internal class SidebarCallbacks(
  val onClearSelection: () -> Unit,
  val onFeedScrollToTop: () -> Unit,
  val onOpenTodayEditor: () -> Unit,
  val onOpenConfigDialog: () -> Unit,
  val onShowCreateMemoDialog: () -> Unit,
  val onSelectScreen: (Screen) -> Unit,
  val onSettingsClick: () -> Unit,
  val onUpgrade: () -> Unit,
  val onRestart: () -> Unit,
)
