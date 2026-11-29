package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import space.be1ski.vibits.feature.settings.presentation.view.SettingsTestTags
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class FirstLoadFailureUiTest {
  private val loadFailure = ServerFailure(503, ServerFailure.Retry.LOAD)
  private val notLoaded = MemosState(baseUrl = "https://memos.example", token = "token-1")
  private val failedFirstLoad = notLoaded.copy(serverFailure = loadFailure)

  @Test
  fun `when the first load failed with a status then the failure with the code replaces the spinner`() =
    inBothLayouts { wideLayout ->
      startApp(failedFirstLoad, wideLayout = wideLayout)

      onNodeWithText("Couldn't refresh data from the server (HTTP 503)").assertExists()
      onNodeWithText("Check the URL and access token, then try again.").assertExists()
      onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertDoesNotExist()
      onNodeWithText("Loading your data").assertDoesNotExist()
    }

  @Test
  fun `when the first load failed without a status then the generic failure shows`() =
    inBothLayouts { wideLayout ->
      startApp(notLoaded.copy(serverFailure = ServerFailure(null, ServerFailure.Retry.LOAD)), wideLayout = wideLayout)

      onNodeWithText("Couldn't refresh data from the server").assertExists()
      onNode(hasText("HTTP", substring = true)).assertDoesNotExist()
    }

  @Test
  fun `when Retry is clicked after the first load failed then the load is retried`() =
    inBothLayouts { wideLayout ->
      val features = startApp(failedFirstLoad, wideLayout = wideLayout)

      onNodeWithText("Retry").performClick()
      waitForIdle()

      assertEquals(listOf<MemosAction>(MemosAction.Loading.Retry), features.memosActions())
    }

  @Test
  fun `when the retried first load is in flight then the loading screen shows without Retry`() =
    inBothLayouts { wideLayout ->
      startApp(failedFirstLoad.copy(remoteLoadsInFlight = 1, isLoading = true), wideLayout = wideLayout)

      onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertExists()
      onNodeWithText("Retry").assertDoesNotExist()
      onNode(hasText("Couldn't refresh", substring = true)).assertDoesNotExist()
    }

  @Test
  fun `when the first load has not ended then the loading screen stays in every mode`() =
    inBothLayouts { wideLayout ->
      listOf(AppMode.ONLINE, AppMode.OFFLINE, AppMode.DEMO).forEach { appMode ->
        startApp(MemosState(isOfflineMode = appMode != AppMode.ONLINE), appMode, wideLayout = wideLayout)

        onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertExists()
        onNodeWithText("Loading your data").assertExists()
        onNodeWithText("Retry").assertDoesNotExist()
        onNodeWithText("Settings").assertDoesNotExist()
      }
    }

  @Test
  fun `when Settings is clicked after the first load failed then the settings dialog opens with the current values`() =
    inBothLayouts { wideLayout ->
      val features = startApp(failedFirstLoad, settingsState = SettingsState(selectedSyncDebounceSeconds = 7), wideLayout = wideLayout)

      onNodeWithText("Settings").performClick()
      waitForIdle()

      val open =
        SettingsAction.Dialog.Open(
          baseUrl = "https://memos.example",
          token = "token-1",
          appMode = AppMode.ONLINE,
          language = AppLanguage.ENGLISH,
          theme = AppTheme.SYSTEM,
          syncDebounceSeconds = 7,
        )
      assertEquals(listOf<SettingsAction>(open), (features.settings as RecordingFeature).actions)
    }

  @Test
  fun `when the settings dialog is open after the first load failed then it shows over the failure`() =
    inBothLayouts { wideLayout ->
      startApp(failedFirstLoad, settingsState = SettingsState(isOpen = true, appMode = AppMode.ONLINE), wideLayout = wideLayout)

      onNodeWithTag(SettingsTestTags.SETTINGS_DIALOG).assertExists()
    }

  @Test
  fun `when new credentials are saved after the first load failed then the memos load with them`() =
    inBothLayouts { wideLayout ->
      val features = startApp(failedFirstLoad, wideLayout = wideLayout)

      features.settingsNotification(SettingsEffect.Notification.CredentialsSaved("https://new.example", "token-2"))
      waitUntil { features.memosActions().size == 3 }

      assertEquals(
        listOf(
          MemosAction.Credentials.UpdateBaseUrl("https://new.example"),
          MemosAction.Credentials.UpdateToken("token-2"),
          MemosAction.Loading.LoadMemos,
        ),
        features.memosActions(),
      )
    }

  @Test
  fun `when the mode is switched after the first load failed then the app follows the new mode`() =
    inBothLayouts { wideLayout ->
      val features = startApp(failedFirstLoad, wideLayout = wideLayout)

      features.settingsNotification(SettingsEffect.Notification.ModeChanged(AppMode.DEMO))
      waitUntil { features.memosActions().size == 2 }

      assertEquals(listOf<AppAction>(AppAction.Mode.SetAppMode(AppMode.DEMO)), (features.app as RecordingFeature).actions)
      assertEquals(
        listOf(MemosAction.Loading.ResetForModeChange(AppMode.DEMO), MemosAction.Loading.LoadMemos),
        features.memosActions(),
      )
    }

  @Test
  fun `when a later load returns no memos then the real empty account opens`() =
    inBothLayouts { wideLayout ->
      val features = startApp(failedFirstLoad, wideLayout = wideLayout)

      (features.memos as RecordingFeature).setState(notLoaded.copy(initialDataLoaded = true, memosRevision = 1))
      waitForIdle()

      onNode(hasText("Couldn't refresh", substring = true)).assertDoesNotExist()
      onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertDoesNotExist()
      onNodeWithText("No habits configured yet.").assertExists()
    }

  private fun ComposeUiTest.startApp(
    memosState: MemosState,
    appMode: AppMode = AppMode.ONLINE,
    settingsState: SettingsState = SettingsState(),
    wideLayout: Boolean,
  ): AppFeatures {
    val features =
      AppFeatures(
        app = RecordingFeature(AppState(appMode = appMode, periodStartDate = LocalDate(2026, 11, 30))),
        memos = RecordingFeature(memosState),
        habits = RecordingFeature(HabitsState()),
        settings = RecordingFeature(settingsState),
      )
    setAppContentForTest(appMode, features, wideLayout)
    waitForIdle()
    return features
  }

  private fun AppFeatures.memosActions(): List<MemosAction> = (memos as RecordingFeature).actions

  private fun AppFeatures.settingsNotification(notification: SettingsEffect.Notification) {
    (settings as RecordingFeature).sendNotification(notification)
  }
}
