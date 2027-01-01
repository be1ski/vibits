package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.changelog.domain.model.UpdateAvailability
import space.be1ski.vibits.feature.feed.di.FeedDependencies
import space.be1ski.vibits.feature.feed.di.createFeedFeature
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.buildTodayHabits
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@OptIn(ExperimentalTestApi::class)
class DesktopSidebarUiTest {
  private val choices =
    listOf(
      AppShellTestTags.SIDEBAR_NAV_HABITS,
      AppShellTestTags.SIDEBAR_NAV_STATS,
      AppShellTestTags.SIDEBAR_NAV_FEED,
      AppShellTestTags.SIDEBAR_SETTINGS,
    )

  @Test
  fun `when a screen is open then only its item is selected`() =
    mapOf(
      Screen.HABITS to AppShellTestTags.SIDEBAR_NAV_HABITS,
      Screen.STATS to AppShellTestTags.SIDEBAR_NAV_STATS,
      Screen.FEED to AppShellTestTags.SIDEBAR_NAV_FEED,
    ).forEach { (screen, item) ->
      sidebarTest(selectedScreen = screen) { assertOnlySelected(item) }
    }

  @Test
  fun `when Settings are open then only their item is selected`() =
    sidebarTest(selectedScreen = null) { assertOnlySelected(AppShellTestTags.SIDEBAR_SETTINGS) }

  @Test
  fun `when an item chooses a screen or Settings then it is a tab`() =
    sidebarTest { choices.forEach { onNodeWithTag(it).assertRole(Role.Tab) } }

  @Test
  fun `when an item starts an action then it is a button without a selected state`() =
    sidebarTest {
      listOf(AppShellTestTags.SIDEBAR_TRACK_TODAY, AppShellTestTags.SIDEBAR_NEW_MEMO).forEach {
        onNodeWithTag(it).assertRole(Role.Button).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
      }
    }

  @Test
  fun `when the update pill offers an action then it is a button`() =
    mapOf(
      UpgradeState.IDLE to "Upgrade",
      UpgradeState.DONE to "Restart to update",
      UpgradeState.FAILED to "Retry",
    ).forEach { (upgradeState, action) ->
      sidebarTest(upgradeState = upgradeState) { onNodeWithText(action).assertRole(Role.Button) }
    }

  @Test
  fun `when the window is too low for the items then they keep their heights`() =
    assertEquals(itemHeights(windowHeight = 700.dp), itemHeights(windowHeight = 300.dp))

  @Test
  fun `when the window is too low for the items then Settings can be scrolled to and clicked`() {
    var clicks = 0
    sidebarTest(windowHeight = 300.dp, onSettingsClick = { clicks++ }) {
      onNodeWithTag(AppShellTestTags.SIDEBAR_SETTINGS).performScrollTo().assertIsDisplayed().performClick()
    }
    assertEquals(1, clicks)
  }

  @Test
  fun `when a memo is saved during a load then Refresh stays disabled until the load ends`() {
    val loaded = loadedView(journal(), AppMode.ONLINE)
    val repository = FakeJournalRepository(loaded.copy(state = SyncState.Running))
    val dependencies = FeedDependencies(FakeJournals(of = { repository }), { "id" }, FakeClock())
    val feature = createFeedFeature(dependencies, savedDrafts = null)
    val scope = CoroutineScope(Dispatchers.Unconfined)
    try {
      feature.launchIn(scope)
      feature.send(FeedAction.CreateDialog.ShowCreateDialog)
      feature.send(FeedAction.CreateDialog.UpdateCreateContent("Buy milk"))
      feature.send(FeedAction.CreateDialog.ConfirmCreateDialog)
      assertEquals(1, repository.sent.size)
      assertFalse(feature.state.value.showCreateDialog)
      sidebarTest(feedState = feature.state.value) { onNodeWithContentDescription("Refresh").assertIsNotEnabled() }

      repository.view.value = loaded
      sidebarTest(feedState = feature.state.value) { onNodeWithContentDescription("Refresh").assertIsEnabled() }
    } finally {
      scope.cancel()
    }
  }

  private fun itemHeights(windowHeight: Dp): Map<String, Int> {
    val items =
      choices + listOf(AppShellTestTags.SIDEBAR_UPDATE_PILL, AppShellTestTags.SIDEBAR_TRACK_TODAY, AppShellTestTags.SIDEBAR_NEW_MEMO)
    var heights = emptyMap<String, Int>()
    sidebarTest(windowHeight = windowHeight) {
      heights = items.associateWith { onNodeWithTag(it).fetchSemanticsNode().size.height }
    }
    return heights
  }

  private fun ComposeUiTest.assertOnlySelected(item: String) =
    assertEquals(
      choices.associateWith { it == item },
      choices.associateWith { onNodeWithTag(it).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) },
    )

  private fun SemanticsNodeInteraction.assertRole(role: Role) = assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, role))

  private fun sidebarTest(
    selectedScreen: Screen? = Screen.HABITS,
    feedState: FeedState = loadedFeed(journal(), AppMode.ONLINE),
    upgradeState: UpgradeState = UpgradeState.IDLE,
    windowHeight: Dp = 700.dp,
    onSettingsClick: () -> Unit = {},
    block: ComposeUiTest.() -> Unit,
  ) = withEnglishLocale {
    runWideUiTest {
      setThemedContent {
        Box(modifier = Modifier.height(windowHeight)) {
          DesktopSidebar(
            selectedScreen = selectedScreen,
            settingsOpen = selectedScreen == null,
            isOnline = true,
            todayHabits = todayHabits,
            feedState = feedState,
            onAppAction = {},
            dispatchFeed = {},
            callbacks = SidebarCallbacks({}, {}, {}, {}, {}, {}, onSettingsClick, {}, {}),
            updateAvailability = UpdateAvailability(latestVersion = "2.0.0", currentVersion = "1.0.0", isHomebrewInstallation = true),
            upgradeState = upgradeState,
          )
        }
      }
      block()
    }
  }

  private val monday = LocalDate(2026, 12, 28)
  private val journal =
    journal(lists = listOf(habitList("2026-12-28T12:00:00Z", "gym" to "Gym")), days = listOf(day("2026-12-28", "gym")))
  private val todayHabits = buildTodayHabits(journal, monday, TimeZone.UTC)
}
