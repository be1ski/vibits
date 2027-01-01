package space.be1ski.vibits.feature.homescreen.di

import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.FeatureImpl
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.reducer.appReducer
import space.be1ski.vibits.feature.homescreen.presentation.testOwners
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.reducer.settingsReducer
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import javax.swing.SwingUtilities
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppCoroutineScopeTest {
  private val scope = createAppCoroutineScope()

  @AfterTest
  fun cancelScope() = scope.cancel()

  @Test
  fun `when a screen is chosen right after a reset is confirmed then the app keeps the screen and Settings stay open`() {
    val features = launchFeatures(SettingsState(isOpen = true, showResetConfirmation = true, hasUnsentChanges = false))

    SwingUtilities.invokeAndWait {
      features.settings.send(SettingsAction.Reset.ConfirmReset(everything = false))
      features.selectScreen(Screen.HABITS)
    }
    handleQueuedMessages()

    assertEquals(Screen.FEED, features.app.state.value.selectedScreen)
    assertTrue(features.settings.state.value.isOpen)
  }

  @Test
  fun `when a typed address is sent then it is in the state at once`() {
    val features = launchFeatures(SettingsState(isOpen = true))
    var addressAfterSend = ""

    SwingUtilities.invokeAndWait {
      features.settings.send(SettingsAction.Input.UpdateBaseUrl("https://typed.example"))
      addressAfterSend = features.settings.state.value.editBaseUrl
    }

    assertEquals("https://typed.example", addressAfterSend)
  }

  private fun launchFeatures(settingsState: SettingsState): AppFeatures {
    val appState = AppState(appMode = AppMode.ONLINE, selectedScreen = Screen.FEED, periodStartDate = LocalDate(2026, 11, 30))
    val features =
      AppFeatures(
        app = FeatureImpl("app", appState, appReducer, { emptyFlow() }),
        memos = RecordingFeature(MemosState()),
        habits = RecordingFeature(HabitsState()),
        settings = FeatureImpl("settings", settingsState, settingsReducer, { emptyFlow() }),
        loadPreferences = LoadPreferencesUseCase(FakePreferencesRepository()),
        owners = testOwners,
      )
    SwingUtilities.invokeAndWait {
      features.app.launchIn(scope)
      features.settings.launchIn(scope)
    }
    return features
  }

  /** An action that `send` left for a later message is reduced before this returns. */
  private fun handleQueuedMessages() = SwingUtilities.invokeAndWait {}
}
