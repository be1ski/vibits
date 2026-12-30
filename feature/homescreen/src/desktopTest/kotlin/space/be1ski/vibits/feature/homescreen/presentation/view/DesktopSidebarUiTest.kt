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
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.changelog.domain.model.UpdateAvailability
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.usecase.BuildHabitDayUseCase
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.TodayHabits
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.reducer.memosReducer
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import kotlin.test.Test
import kotlin.test.assertEquals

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
    val memo = Memo(name = "memos/1", content = "Buy milk")
    memosReducer.test(MemosState(baseUrl = "https://memos.example", token = "token-1")) {
      send(MemosAction.Loading.LoadMemos)
      send(MemosAction.Crud.MemoCreated(memo, attemptId = 1))
      sidebarTest(memosState = state) { onNodeWithContentDescription("Refresh").assertIsNotEnabled() }

      send(MemosAction.Loading.RemoteMemosLoaded(listOf(memo), conflicts = emptyList()))
      sidebarTest(memosState = state) { onNodeWithContentDescription("Refresh").assertIsEnabled() }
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
    memosState: MemosState = MemosState(),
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
            todayHabits = todayHabits,
            memosState = memosState,
            onAppAction = {},
            dispatchMemos = {},
            callbacks = SidebarCallbacks({}, {}, {}, {}, {}, {}, onSettingsClick, {}, {}),
            updateAvailability = UpdateAvailability(latestVersion = "2.0.0", currentVersion = "1.0.0", isHomebrewInstallation = true),
            upgradeState = upgradeState,
          )
        }
      }
      block()
    }
  }

  private val habits = listOf(HabitConfig(tag = "#habits/gym", label = "Gym"))
  private val todayHabits =
    TodayHabits(
      config = habits,
      configMemo = null,
      day =
        BuildHabitDayUseCase(
          date = LocalDate(2026, 12, 30),
          habitsConfig = habits,
          dailyMemos = listOf(Memo(name = "memos/1", content = "#habits/gym")),
        ),
    )
}
