package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.platform.date.currentLocalDate
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_refresh
import space.be1ski.vibits.core.strings.generated.action_restart_to_update
import space.be1ski.vibits.core.strings.generated.action_retry
import space.be1ski.vibits.core.strings.generated.action_track_today
import space.be1ski.vibits.core.strings.generated.action_upgrade
import space.be1ski.vibits.core.strings.generated.app_name
import space.be1ski.vibits.core.strings.generated.format_habits_progress
import space.be1ski.vibits.core.strings.generated.label_habits_config
import space.be1ski.vibits.core.strings.generated.label_update_available
import space.be1ski.vibits.core.strings.generated.label_upgrade_failed
import space.be1ski.vibits.core.strings.generated.label_upgrading
import space.be1ski.vibits.core.strings.generated.nav_feed
import space.be1ski.vibits.core.strings.generated.nav_habits
import space.be1ski.vibits.core.strings.generated.nav_memos
import space.be1ski.vibits.core.strings.generated.nav_settings
import space.be1ski.vibits.core.strings.generated.title_new_memo
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.ui.icons.Icons
import space.be1ski.vibits.core.ui.platform.hoverAware
import space.be1ski.vibits.feature.changelog.domain.model.UpdateAvailability
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.TodayHabits
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.view.SyncDot

private val SIDEBAR_WIDTH = 256.dp

@Composable
internal fun DesktopSidebar(
  selectedScreen: Screen?,
  settingsOpen: Boolean,
  todayHabits: TodayHabits,
  memosState: MemosState,
  onAppAction: (AppAction) -> Unit,
  dispatchMemos: (MemosAction) -> Unit,
  callbacks: SidebarCallbacks,
  updateAvailability: UpdateAvailability? = null,
  upgradeState: UpgradeState = UpgradeState.IDLE,
) {
  Surface(
    modifier = Modifier.fillMaxHeight(),
    tonalElevation = 1.dp,
  ) {
    Column(
      modifier =
        Modifier
          .windowInsetsPadding(paneInsets.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
          .verticalScroll(rememberScrollState())
          .width(SIDEBAR_WIDTH)
          .padding(Indent.s),
    ) {
      SidebarHeader(memosState, dispatchMemos)
      SidebarNavigation(
        selectedScreen = selectedScreen,
        onAppAction = onAppAction,
        onClearSelection = callbacks.onClearSelection,
        onSelectScreen = callbacks.onSelectScreen,
        onFeedScrollToTop = callbacks.onFeedScrollToTop,
      )
      Spacer(modifier = Modifier.weight(1f))
      if (updateAvailability != null) {
        UpdatePill(
          updateAvailability = updateAvailability,
          upgradeState = upgradeState,
          onUpgrade = callbacks.onUpgrade,
          onRestart = callbacks.onRestart,
        )
      }
      SidebarActions(
        settingsOpen = settingsOpen,
        todayHabits = todayHabits,
        onOpenTodayEditor = callbacks.onOpenTodayEditor,
        onOpenConfigDialog = callbacks.onOpenConfigDialog,
        onShowCreateMemoDialog = callbacks.onShowCreateMemoDialog,
        onSettingsClick = callbacks.onSettingsClick,
      )
    }
  }
}

@Composable
private fun SidebarNavigation(
  selectedScreen: Screen?,
  onAppAction: (AppAction) -> Unit,
  onClearSelection: () -> Unit,
  onSelectScreen: (Screen) -> Unit,
  onFeedScrollToTop: () -> Unit,
) {
  val onTabClick = { screen: Screen ->
    onClearSelection()
    if (selectedScreen == screen) {
      if (screen == Screen.FEED) {
        onFeedScrollToTop()
      } else {
        onAppAction(AppAction.TimeRange.ResetToHome(currentLocalDate()))
      }
    } else {
      onSelectScreen(screen)
    }
  }

  Column(verticalArrangement = Arrangement.spacedBy(Indent.x3s)) {
    SidebarNavItem(
      icon = Icons.Filled.CheckCircle,
      label = stringResource(Res.string.nav_habits),
      selected = selectedScreen == Screen.HABITS,
      testTag = AppShellTestTags.SIDEBAR_NAV_HABITS,
      onClick = { onTabClick(Screen.HABITS) },
    )
    SidebarNavItem(
      icon = Icons.AutoMirrored.Filled.StickyNote2,
      label = stringResource(Res.string.nav_memos),
      selected = selectedScreen == Screen.STATS,
      testTag = AppShellTestTags.SIDEBAR_NAV_STATS,
      onClick = { onTabClick(Screen.STATS) },
    )
    SidebarNavItem(
      icon = Icons.AutoMirrored.Filled.List,
      label = stringResource(Res.string.nav_feed),
      selected = selectedScreen == Screen.FEED,
      testTag = AppShellTestTags.SIDEBAR_NAV_FEED,
      onClick = { onTabClick(Screen.FEED) },
    )
  }
}

@Composable
private fun SidebarActions(
  settingsOpen: Boolean,
  todayHabits: TodayHabits,
  onOpenTodayEditor: () -> Unit,
  onOpenConfigDialog: () -> Unit,
  onShowCreateMemoDialog: () -> Unit,
  onSettingsClick: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(Indent.x3s)) {
    if (todayHabits.config.isNotEmpty() && todayHabits.day != null) {
      val done = todayHabits.day.habitStatuses.count { it.done }
      val total = todayHabits.day.habitStatuses.size
      SidebarNavItem(
        icon = Icons.Filled.AddTask,
        label = stringResource(Res.string.action_track_today),
        subtitle = if (total > 0) stringResource(Res.string.format_habits_progress, done, total) else null,
        selected = null,
        accent = true,
        testTag = AppShellTestTags.SIDEBAR_TRACK_TODAY,
        onClick = onOpenTodayEditor,
        trailingIcon = {
          IconButton(
            onClick = onOpenConfigDialog,
            modifier = Modifier.size(32.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.Tune,
              contentDescription = stringResource(Res.string.label_habits_config),
              modifier = Modifier.size(18.dp),
              tint = MaterialTheme.colorScheme.primary,
            )
          }
        },
      )
    }
    SidebarNavItem(
      icon = Icons.Filled.Edit,
      label = stringResource(Res.string.title_new_memo),
      selected = null,
      testTag = AppShellTestTags.SIDEBAR_NEW_MEMO,
      onClick = onShowCreateMemoDialog,
    )
    SidebarNavItem(
      icon = Icons.Filled.Settings,
      label = stringResource(Res.string.nav_settings),
      selected = settingsOpen,
      testTag = AppShellTestTags.SIDEBAR_SETTINGS,
      onClick = onSettingsClick,
    )
  }
}

@Composable
private fun SidebarHeader(
  memosState: MemosState,
  dispatchMemos: (MemosAction) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(start = Indent.xs, bottom = Indent.l),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = stringResource(Res.string.app_name),
      style = MaterialTheme.typography.titleLarge,
    )
    Spacer(modifier = Modifier.weight(1f))
    if (!memosState.isOfflineMode) {
      SyncDot(
        syncStatus = memosState.syncStatus,
        isSyncing = memosState.isSyncing,
        hasError = memosState.hasSyncError,
        onClick = { dispatchMemos(MemosAction.Sync.ShowSyncLogDialog) },
      )
    }
    val isRefreshing = memosState.isLoading || memosState.isSyncing
    val rotationAngle =
      if (isRefreshing) {
        rememberInfiniteTransition().animateFloat(
          initialValue = 0f,
          targetValue = 360f,
          animationSpec =
            infiniteRepeatable(
              animation = tween(durationMillis = 1000, easing = LinearEasing),
            ),
        )
      } else {
        null
      }
    IconButton(
      onClick = { dispatchMemos(MemosAction.Loading.LoadMemos) },
      enabled = !isRefreshing,
    ) {
      Icon(
        imageVector = Icons.Filled.Refresh,
        contentDescription = stringResource(Res.string.action_refresh),
        modifier =
          Modifier
            .size(20.dp)
            .graphicsLayer { rotationZ = rotationAngle?.value ?: 0f },
      )
    }
  }
}

/** [selected] is null for an item that starts an action instead of choosing what is shown. */
@Composable
private fun SidebarNavItem(
  icon: ImageVector,
  label: String,
  selected: Boolean?,
  testTag: String,
  onClick: () -> Unit,
  accent: Boolean = false,
  subtitle: String? = null,
  trailingIcon: @Composable (() -> Unit)? = null,
) {
  var hovered by remember { mutableStateOf(false) }
  val shape = RoundedCornerShape(Indent.xs)
  val primaryColor = MaterialTheme.colorScheme.primary
  val backgroundColor =
    when {
      accent -> primaryColor.copy(alpha = 0.12f)
      selected == true -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
      hovered -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f)
      else -> Color.Transparent
    }
  val contentColor =
    when {
      accent -> primaryColor
      else -> MaterialTheme.colorScheme.onSurface
    }
  val clickModifier =
    if (selected == null) {
      Modifier.clickable(role = Role.Button, onClick = onClick)
    } else {
      Modifier.selectable(selected = selected, role = Role.Tab, onClick = onClick)
    }

  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(backgroundColor, shape)
        .hoverAware { hovered = it }
        .then(clickModifier)
        .testTag(testTag)
        .padding(horizontal = Indent.s, vertical = Indent.xs),
    horizontalArrangement = Arrangement.spacedBy(Indent.s),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = contentColor)
    SidebarNavItemLabel(label, subtitle, accent, selected == true, contentColor)
    if (trailingIcon != null) {
      trailingIcon()
    }
  }
}

@Composable
private fun RowScope.SidebarNavItemLabel(
  label: String,
  subtitle: String?,
  accent: Boolean,
  selected: Boolean,
  contentColor: Color,
) {
  Column(modifier = Modifier.weight(1f)) {
    Text(
      label,
      style = if (accent) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
      fontWeight =
        when {
          selected -> FontWeight.SemiBold
          accent -> FontWeight.Medium
          else -> FontWeight.Normal
        },
      color = contentColor,
      maxLines = if (accent) 2 else 1,
      overflow = if (accent) TextOverflow.Clip else TextOverflow.Ellipsis,
    )
    if (subtitle != null) {
      Text(
        subtitle,
        style = MaterialTheme.typography.labelSmall,
        color = contentColor.copy(alpha = 0.7f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun UpdatePill(
  updateAvailability: UpdateAvailability,
  upgradeState: UpgradeState,
  onUpgrade: () -> Unit,
  onRestart: () -> Unit,
) {
  val shape = RoundedCornerShape(Indent.xs)
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f), shape)
        .testTag(AppShellTestTags.SIDEBAR_UPDATE_PILL)
        .padding(horizontal = Indent.s, vertical = Indent.xs),
    horizontalArrangement = Arrangement.spacedBy(Indent.xs),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    UpdatePillContent(updateAvailability, upgradeState, onUpgrade, onRestart)
  }
}

@Composable
private fun RowScope.UpdatePillContent(
  updateAvailability: UpdateAvailability,
  upgradeState: UpgradeState,
  onUpgrade: () -> Unit,
  onRestart: () -> Unit,
) {
  when (upgradeState) {
    UpgradeState.IDLE -> {
      Text(
        stringResource(Res.string.label_update_available, updateAvailability.latestVersion),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.weight(1f),
      )
      if (updateAvailability.isHomebrewInstallation) {
        Text(
          stringResource(Res.string.action_upgrade),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.clickable(role = Role.Button, onClick = onUpgrade),
        )
      }
    }
    UpgradeState.UPGRADING -> {
      CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
      Text(
        stringResource(Res.string.label_upgrading),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
      )
    }
    UpgradeState.DONE ->
      Text(
        stringResource(Res.string.action_restart_to_update),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.clickable(role = Role.Button, onClick = onRestart),
      )
    UpgradeState.FAILED -> {
      Text(
        stringResource(Res.string.label_upgrade_failed),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.weight(1f),
      )
      Text(
        stringResource(Res.string.action_retry),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.clickable(role = Role.Button, onClick = onUpgrade),
      )
    }
  }
}
