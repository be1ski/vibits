package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.elm.FeatureImpl
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.homescreen.presentation.effect.AppEffect
import space.be1ski.vibits.feature.homescreen.presentation.reducer.appReducer
import space.be1ski.vibits.feature.homescreen.presentation.testOwners
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.reducer.settingsReducer
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import space.be1ski.vibits.feature.settings.presentation.view.SettingsTestTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

private const val RESET_SETTINGS = "Reset settings only"
private const val RESET_EVERYTHING = "Reset everything (including memos)"

@OptIn(ExperimentalTestApi::class)
class SettingsResetUiTest {
  private val resetConfirmation =
    SettingsState(isOpen = true, appMode = AppMode.ONLINE, showResetConfirmation = true, hasUnsentChanges = true)
  private val runningReset = resetConfirmation.copy(isResetting = true)
  private val appState = AppState(appMode = AppMode.ONLINE, periodStartDate = LocalDate(2026, 11, 30))

  @Test
  fun `when the unsent changes check has not answered then only Cancel is enabled`() =
    inBothLayouts { wideLayout ->
      startSettings(resetConfirmation.copy(hasUnsentChanges = null), wideLayout)

      resetDialogButton(RESET_SETTINGS).assertIsNotEnabled()
      resetDialogButton(RESET_EVERYTHING).assertIsNotEnabled()
      resetDialogButton("Cancel").assertIsEnabled()
    }

  @Test
  fun `when a reset runs then no button of the reset dialog is enabled`() =
    inBothLayouts { wideLayout ->
      startSettings(runningReset, wideLayout)

      resetDialogButton(RESET_SETTINGS).assertIsNotEnabled()
      resetDialogButton(RESET_EVERYTHING).assertIsNotEnabled()
      resetDialogButton("Cancel").assertIsNotEnabled()
    }

  @Test
  fun `when a reset button is clicked then only its confirmation is sent`() =
    inBothLayouts { wideLayout ->
      mapOf(
        RESET_SETTINGS to SettingsAction.Reset.ConfirmReset(everything = false),
        RESET_EVERYTHING to SettingsAction.Reset.ConfirmReset(everything = true),
      ).forEach { (label, confirmation) ->
        val features = startSettings(resetConfirmation, wideLayout)

        resetDialogButton(label).performClick()
        waitForIdle()

        assertEquals(listOf<SettingsAction>(confirmation), features.settingsActions())
      }
    }

  @Test
  fun `when the window is too short for the reset dialog then Reset everything can be scrolled to`() =
    withEnglishLocale {
      mapOf(540 to false, 960 to true).forEach { (width, wideLayout) ->
        runDesktopComposeUiTest(width = width, height = 300) {
          startSettings(resetConfirmation, wideLayout)

          resetDialogButton(RESET_EVERYTHING).performScrollTo().assertIsDisplayed()
        }
      }
    }

  @Test
  fun `when unsent changes are found while the reset dialog is scrolled down then the warning is displayed`() =
    withEnglishLocale {
      runDesktopComposeUiTest(width = 540, height = 260) {
        val features = startSettings(resetConfirmation.copy(hasUnsentChanges = null), wideLayout = false)
        resetDialogButton(RESET_EVERYTHING).performScrollTo()

        (features.settings as RecordingFeature).setState(resetConfirmation)
        waitForIdle()

        onNodeWithText("Changes that haven't been sent to the server yet will be lost.").assertIsDisplayed()
      }
    }

  @Test
  fun `when a reset runs while the feed is selected then the wide layout shows the reset dialog`() =
    withEnglishLocale {
      runWideUiTest {
        startSettings(runningReset, mutableStateOf(true), Screen.FEED)

        onNodeWithTag(SettingsTestTags.RESET_OPTIONS_DIALOG).assertIsDisplayed()
      }
    }

  @Test
  fun `when the window widens during a reset then the reset dialog stays`() =
    withEnglishLocale {
      runWideUiTest {
        val wideLayout = mutableStateOf(false)
        startSettings(runningReset, wideLayout, Screen.FEED)
        onNodeWithTag(SettingsTestTags.RESET_OPTIONS_DIALOG).assertIsDisplayed()

        wideLayout.value = true
        waitForIdle()

        onNodeWithTag(SettingsTestTags.RESET_OPTIONS_DIALOG).assertIsDisplayed()
      }
    }

  @Test
  fun `when the window narrows during a reset then the settings dialog stays under the reset dialog`() =
    withEnglishLocale {
      runWideUiTest {
        val wideLayout = mutableStateOf(true)
        val features = startSettings(runningReset, wideLayout, Screen.HABITS)

        wideLayout.value = false
        waitForIdle()
        onNodeWithText("Save").performClick()
        waitForIdle()

        onNodeWithTag(SettingsTestTags.RESET_OPTIONS_DIALOG).assertIsDisplayed()
        assertFalse(SettingsAction.SaveAndLogs.Save in features.settingsActions())
      }
    }

  @Test
  fun `when a screen is chosen during a reset then the app keeps the screen and does not dismiss Settings`() =
    withEnglishLocale {
      runWideUiTest {
        val features = startSettings(runningReset, mutableStateOf(true), Screen.FEED)

        features.selectScreen(Screen.HABITS)
        waitForIdle()

        assertEquals(emptyList(), (features.app as RecordingFeature).actions)
        assertEquals(emptyList(), features.settingsActions())
      }
    }

  @Test
  fun `when the window widens during a reset that then fails then the failure is displayed`() =
    withEnglishLocale {
      val scope = CoroutineScope(Dispatchers.Unconfined)
      try {
        runWideUiTest {
          val app = FeatureImpl("app", appState.copy(selectedScreen = Screen.FEED), appReducer, { emptyFlow() })
          val settings = FeatureImpl("settings", runningReset, settingsReducer, { emptyFlow() })
          app.launchIn(scope)
          settings.launchIn(scope)
          val wideLayout = mutableStateOf(false)
          startApp(app, settings, wideLayout)

          wideLayout.value = true
          waitForIdle()
          settings.send(SettingsAction.Reset.ResetFailed)
          waitForIdle()

          onNodeWithText("Couldn't reset. Try again.").assertIsDisplayed()
        }
      } finally {
        scope.cancel()
      }
    }

  private fun ComposeUiTest.startSettings(
    settingsState: SettingsState,
    wideLayout: Boolean,
  ): AppFeatures = startSettings(settingsState, mutableStateOf(wideLayout), Screen.HABITS)

  private fun ComposeUiTest.startSettings(
    settingsState: SettingsState,
    wideLayout: State<Boolean>,
    selectedScreen: Screen,
  ): AppFeatures = startApp(RecordingFeature(appState.copy(selectedScreen = selectedScreen)), RecordingFeature(settingsState), wideLayout)

  private fun ComposeUiTest.startApp(
    app: Feature<AppAction, AppState, AppEffect, Nothing>,
    settings: Feature<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification>,
    wideLayout: State<Boolean>,
  ): AppFeatures {
    val features =
      AppFeatures(
        app = app,
        memos = RecordingFeature(MemosState(baseUrl = "https://memos.example", token = "token-1", initialDataLoaded = true)),
        habits = RecordingFeature(HabitsState()),
        settings = settings,
        loadPreferences = LoadPreferencesUseCase(FakePreferencesRepository()),
        owners = testOwners,
      )
    setContent { VibitsTheme(wideLayout = wideLayout.value) { AppContentForTest(AppMode.ONLINE, features) } }
    waitForIdle()
    return features
  }

  private fun ComposeUiTest.resetDialogButton(label: String): SemanticsNodeInteraction =
    onNode(hasText(label) and hasAnyAncestor(hasTestTag(SettingsTestTags.RESET_OPTIONS_DIALOG)))

  private fun AppFeatures.settingsActions(): List<SettingsAction> = (settings as RecordingFeature).actions
}
