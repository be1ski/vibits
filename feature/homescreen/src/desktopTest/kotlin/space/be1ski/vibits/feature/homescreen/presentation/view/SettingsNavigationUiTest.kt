package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.FeatureImpl
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.reducer.appReducer
import space.be1ski.vibits.feature.homescreen.presentation.testOwners
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.view.FeedTestTags
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.model.UserPreferences
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import space.be1ski.vibits.feature.settings.presentation.reducer.settingsReducer
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import space.be1ski.vibits.feature.settings.presentation.view.SettingsTestTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private const val TYPED_ADDRESS = "https://typed.example"

@OptIn(ExperimentalTestApi::class)
class SettingsNavigationUiTest {
  private val periodStartDate = LocalDate(2026, 11, 2)
  private val account = MemosState(baseUrl = "https://memos.example", token = "token-1", initialDataLoaded = true)

  @Test
  fun `when the menu opens Settings on the wide layout then they stay open`() =
    appTest { features, _ ->
      features.openSettings()
      waitForIdle()

      assertTrue(features.settings.state.value.isOpen)
      onNodeWithTag(SettingsTestTags.SETTINGS_PAGE).assertIsDisplayed()
    }

  @Test
  fun `when Settings opened over the feed are closed then the feed is back`() =
    appTest { features, _ ->
      onNodeWithTag(AppShellTestTags.SIDEBAR_SETTINGS).performClick()
      waitForIdle()
      onNodeWithTag(SettingsTestTags.SETTINGS_PAGE).assertIsDisplayed()

      onNodeWithText("Cancel").performClick()
      waitForIdle()

      assertEquals(Screen.FEED, features.app.state.value.selectedScreen)
      onNodeWithTag(FeedTestTags.FEED_SCREEN).assertIsDisplayed()
    }

  @Test
  fun `when the window widens and narrows with a typed address then Settings stay open with it`() =
    appTest(wide = false) { features, wideLayout ->
      features.openSettings()
      waitForIdle()
      addressField().performTextReplacement(TYPED_ADDRESS)
      waitForIdle()

      wideLayout.value = true
      waitForIdle()
      onNodeWithTag(SettingsTestTags.SETTINGS_PAGE).assertIsDisplayed()
      addressField().assertTextContains(TYPED_ADDRESS)

      wideLayout.value = false
      waitForIdle()
      onNodeWithTag(SettingsTestTags.SETTINGS_DIALOG).assertIsDisplayed()
      addressField().assertTextContains(TYPED_ADDRESS)
    }

  @Test
  fun `when Settings opened on the wide layout are closed on the narrow one then the old screen is back`() =
    appTest { _, wideLayout ->
      onNodeWithTag(AppShellTestTags.SIDEBAR_SETTINGS).performClick()
      waitForIdle()
      wideLayout.value = false
      waitForIdle()

      onNodeWithText("Cancel").performClick()
      waitForIdle()

      onNodeWithTag(SettingsTestTags.SETTINGS_DIALOG).assertDoesNotExist()
      onNodeWithTag(FeedTestTags.FEED_SCREEN).assertIsDisplayed()
    }

  @Test
  fun `when a tab is clicked while Settings are open then they close and that tab shows`() =
    mapOf(
      AppShellTestTags.SIDEBAR_NAV_HABITS to Screen.HABITS,
      AppShellTestTags.SIDEBAR_NAV_STATS to Screen.STATS,
      AppShellTestTags.SIDEBAR_NAV_FEED to Screen.FEED,
    ).forEach { (tab, screen) ->
      appTest { features, _ ->
        features.openSettings()
        waitForIdle()
        onNodeWithTag(SettingsTestTags.SETTINGS_PAGE).assertIsDisplayed()

        onNodeWithTag(tab).performClick()
        waitForIdle()

        assertFalse(features.settings.state.value.isOpen)
        assertEquals(screen, features.app.state.value.selectedScreen)
        onNodeWithTag(if (screen == Screen.FEED) FeedTestTags.FEED_SCREEN else AppShellTestTags.PERIOD_PAGER).assertIsDisplayed()
      }
    }

  @Test
  fun `when the selected tab is clicked while Settings are open then it keeps its period`() =
    appTest(selectedScreen = Screen.HABITS) { features, _ ->
      features.openSettings()
      waitForIdle()
      onNodeWithTag(SettingsTestTags.SETTINGS_PAGE).assertIsDisplayed()

      onNodeWithTag(AppShellTestTags.SIDEBAR_NAV_HABITS).performClick()
      waitForIdle()

      onNodeWithTag(AppShellTestTags.PERIOD_PAGER).assertIsDisplayed()
      assertEquals(periodStartDate, features.app.state.value.periodStartDate)
    }

  @Test
  fun `when Settings are opened again while they are open then the typed address stays`() =
    listOf(true, false).forEach { wide ->
      appTest(wide = wide) { features, _ ->
        features.openSettings()
        waitForIdle()
        addressField().performTextReplacement(TYPED_ADDRESS)
        waitForIdle()

        features.openSettings()
        waitForIdle()

        addressField().assertTextContains(TYPED_ADDRESS)
        assertEquals(TYPED_ADDRESS, features.settings.state.value.editBaseUrl)
      }
    }

  @Test
  fun `when Settings are clicked in the sidebar or the top bar then they offer the saved language, theme and sync delay`() =
    listOf(true, false).forEach { wide ->
      appTest(wide = wide) { features, _ ->
        (if (wide) onNodeWithTag(AppShellTestTags.SIDEBAR_SETTINGS) else onNodeWithText("Settings")).performClick()
        waitForIdle()

        features.assertSavedPreferencesOffered()
      }
    }

  @Test
  fun `when Online mode has no credentials then Settings open with the saved values and open again after Cancel`() =
    listOf(true, false).forEach { wide ->
      appTest(wide = wide, memosState = MemosState(credentialsMode = true, initialDataLoaded = true)) { features, _ ->
        features.assertSavedPreferencesOffered()
        val openings = features.settings.state.value.credentialsFillId

        onNodeWithText("Cancel").performClick()
        waitForIdle()

        features.assertSavedPreferencesOffered()
        assertEquals(openings + 1, features.settings.state.value.credentialsFillId)
      }
    }

  private fun AppFeatures.assertSavedPreferencesOffered() {
    val offered = settings.state.value
    assertTrue(offered.isOpen)
    assertEquals(
      Triple(AppLanguage.RUSSIAN, AppTheme.DARK, 25),
      Triple(offered.selectedLanguage, offered.selectedTheme, offered.selectedSyncDebounceSeconds),
    )
  }

  private fun ComposeUiTest.addressField() = onNode(hasSetTextAction() and hasText("Server address"))

  private fun appTest(
    wide: Boolean = true,
    selectedScreen: Screen = Screen.FEED,
    memosState: MemosState = account,
    block: ComposeUiTest.(AppFeatures, wideLayout: MutableState<Boolean>) -> Unit,
  ) = withEnglishLocale {
    val scope = CoroutineScope(Dispatchers.Unconfined)
    try {
      runWideUiTest {
        val features = liveFeatures(scope, selectedScreen, memosState)
        val wideLayout = mutableStateOf(wide)
        setContent { VibitsTheme(wideLayout = wideLayout.value) { AppContentForTest(AppMode.ONLINE, features) } }
        waitForIdle()
        block(features, wideLayout)
      }
    } finally {
      scope.cancel()
    }
  }

  private fun liveFeatures(
    scope: CoroutineScope,
    selectedScreen: Screen,
    memosState: MemosState,
  ): AppFeatures {
    val appState = AppState(appMode = AppMode.ONLINE, selectedScreen = selectedScreen, periodStartDate = periodStartDate)
    val saved = UserPreferences(TimeRangeTab.WEEKS, AppLanguage.RUSSIAN, AppTheme.DARK, 25.seconds)
    val features =
      AppFeatures(
        app = FeatureImpl("app", appState, appReducer, { emptyFlow() }),
        memos = RecordingFeature(memosState),
        habits = RecordingFeature(HabitsState()),
        settings = FeatureImpl("settings", SettingsState(), settingsReducer, { emptyFlow() }),
        loadPreferences = LoadPreferencesUseCase(FakePreferencesRepository(saved)),
        owners = testOwners,
      )
    features.app.launchIn(scope)
    features.settings.launchIn(scope)
    return features
  }
}
