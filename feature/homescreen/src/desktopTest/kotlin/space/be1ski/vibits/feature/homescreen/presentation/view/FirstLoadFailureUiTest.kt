package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.homescreen.presentation.testOwners
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosRepository
import space.be1ski.vibits.feature.memos.data.platform.createOfflineMemoStorage
import space.be1ski.vibits.feature.memos.di.MemosDependencies
import space.be1ski.vibits.feature.memos.di.createMemosFeature
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.memos.domain.usecase.CreateMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.DeleteMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.LoadCachedMemosUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.LoadMemosUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.UpdateMemoUseCase
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.model.UserPreferences
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.LoadSyncDebounceDurationUseCase
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import space.be1ski.vibits.feature.settings.presentation.view.SettingsTestTags
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncEngine
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class FirstLoadFailureUiTest {
  private val loadFailure = ServerFailure(503, ServerFailure.Retry.LOAD)
  private val notLoaded = MemosState(baseUrl = "https://memos.example", token = "token-1")
  private val failedFirstLoad = notLoaded.copy(serverFailure = loadFailure)
  private val retryingFirstLoad = failedFirstLoad.copy(remoteLoadsInFlight = 1)
  private val credentialsHint = "Check the address and the key, then try again."
  private val spinner = SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate)

  @Test
  fun `when the first load failed with a server error then the failure with the code replaces the spinner without the credentials hint`() =
    inBothLayouts { wideLayout ->
      startApp(failedFirstLoad, wideLayout = wideLayout)

      onNodeWithText("Couldn't refresh data from the server (HTTP 503)").assertExists()
      onNodeWithText(credentialsHint).assertDoesNotExist()
      onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertDoesNotExist()
      onNodeWithText("Loading your data").assertDoesNotExist()
    }

  @Test
  fun `when the first load was refused then the failure with the code and the credentials hint show`() =
    inBothLayouts { wideLayout ->
      startApp(notLoaded.copy(serverFailure = ServerFailure(401, ServerFailure.Retry.LOAD)), wideLayout = wideLayout)

      onNodeWithText("Couldn't refresh data from the server (HTTP 401)").assertExists()
      onNodeWithText(credentialsHint).assertExists()
    }

  @Test
  fun `when the first load failed without a status then the generic failure and the credentials hint show`() =
    inBothLayouts { wideLayout ->
      startApp(notLoaded.copy(serverFailure = ServerFailure(null, ServerFailure.Retry.LOAD)), wideLayout = wideLayout)

      onNodeWithText("Couldn't refresh data from the server").assertExists()
      onNode(hasText("HTTP", substring = true)).assertDoesNotExist()
      onNodeWithText(credentialsHint).assertExists()
    }

  @Test
  fun `when the first load failed offline then the failure does not mention the server`() =
    inBothLayouts { wideLayout ->
      val offlineFailure = MemosState(isOfflineMode = true, serverFailure = ServerFailure(null, ServerFailure.Retry.LOAD))
      startApp(offlineFailure, AppMode.OFFLINE, wideLayout = wideLayout)

      onNodeWithText("Couldn't load your data").assertExists()
      onNode(hasText("server", substring = true, ignoreCase = true)).assertDoesNotExist()
      onNodeWithText(credentialsHint).assertDoesNotExist()
      onNodeWithText("Retry").assertExists()
    }

  @Test
  fun `when the offline memos cannot be read at startup then the failure with Retry and Settings replaces the spinner`() =
    inBothLayouts { wideLayout ->
      val unreadable = IllegalStateException("memos.json cannot be read")
      val repository =
        FakeMemosRepository().apply {
          cachedMemosError = unreadable
          listMemosResult = Result.failure(unreadable)
        }
      withFailedOfflineStart(repository, wideLayout) { memos ->
        onNodeWithText("Couldn't load your data").assertExists()
        onNodeWithText("Settings").assertHasClickAction()
        onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertDoesNotExist()

        onNodeWithText("Retry").performClick()
        waitUntil(timeoutMillis = 5_000) { repository.listMemosCalls == 1 && !memos.state.value.hasRequestInFlight }
        waitForIdle()
        onNodeWithText("Couldn't load your data").assertExists()
        onNodeWithText("Retry").assertHasClickAction()
      }
    }

  @Test
  fun `when memos json is an object of another shape at startup then the failure shows and not an empty app`() =
    inBothLayouts { wideLayout ->
      withMemosJson("""{"version":2,"items":[{"text":"two years of notes"}]}""") {
        withFailedOfflineStart(OfflineMemosRepository(createOfflineMemoStorage()), wideLayout) {
          onNodeWithText("Couldn't load your data").assertExists()
          onNodeWithText("No habits configured yet.").assertDoesNotExist()
        }
      }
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
  fun `when the retried first load is in flight then the failure and Settings stay and Retry gives way to a progress indicator`() =
    inBothLayouts { wideLayout ->
      startApp(retryingFirstLoad, wideLayout = wideLayout)

      onNodeWithText("Couldn't refresh data from the server (HTTP 503)").assertExists()
      onNodeWithText("Settings").assertHasClickAction()
      onNodeWithText("Retry").assertDoesNotExist()
      onNode(spinner and hasAnyAncestor(hasTestTag(AppShellTestTags.FIRST_LOAD_FAILURE))).assertExists()
      onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertDoesNotExist()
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
  fun `when Settings is clicked after the first load failed then the settings dialog opens with the saved values`() =
    inBothLayouts { wideLayout ->
      val saved = UserPreferences(TimeRangeTab.WEEKS, AppLanguage.RUSSIAN, AppTheme.DARK, 25.seconds)
      val features = startApp(failedFirstLoad, preferences = saved, wideLayout = wideLayout)

      onNodeWithText("Settings").performClick()
      waitForIdle()

      val open =
        SettingsAction.Dialog.Open(
          baseUrl = "https://memos.example",
          token = "token-1",
          appMode = AppMode.ONLINE,
          language = AppLanguage.RUSSIAN,
          theme = AppTheme.DARK,
          syncDebounceSeconds = 25,
          meta = null,
          isOtherData = false,
        )
      assertEquals(listOf<SettingsAction>(open), (features.settings as RecordingFeature).actions)
    }

  @Test
  fun `when the settings dialog is open after the first load failed then it is displayed over the failure`() =
    inBothLayouts { wideLayout ->
      startApp(failedFirstLoad, settingsState = SettingsState(isOpen = true, appMode = AppMode.ONLINE), wideLayout = wideLayout)

      onNodeWithTag(SettingsTestTags.SETTINGS_DIALOG).assertIsDisplayed()
    }

  @Test
  fun `when a reset is requested after the first load failed then the reset dialog is displayed over the settings`() =
    inBothLayouts { wideLayout ->
      val settingsState = SettingsState(isOpen = true, appMode = AppMode.ONLINE, showResetConfirmation = true)
      startApp(failedFirstLoad, settingsState = settingsState, wideLayout = wideLayout)

      onNodeWithTag(SettingsTestTags.RESET_OPTIONS_DIALOG).assertIsDisplayed()
    }

  @Test
  fun `when the settings dialog is open in a short wide window then the token field can be scrolled to`() =
    withEnglishLocale {
      runDesktopComposeUiTest(width = 960, height = 480) {
        startApp(failedFirstLoad, settingsState = SettingsState(isOpen = true, appMode = AppMode.ONLINE), wideLayout = true)

        onNode(hasSetTextAction() and hasText("Key")).performScrollTo().assertIsDisplayed()
      }
    }

  @Test
  fun `when a token is typed in the settings dialog then only the typed token is sent to settings`() =
    withEnglishLocale {
      runDesktopComposeUiTest(width = 960, height = 960) {
        val settingsState = SettingsState(isOpen = true, appMode = AppMode.ONLINE, editToken = "token-1")
        val features = startApp(failedFirstLoad, settingsState = settingsState, wideLayout = true)

        onNode(hasSetTextAction() and hasText("Key")).performScrollTo().performTextReplacement("token-2")
        waitForIdle()

        assertEquals(listOf<SettingsAction>(SettingsAction.Input.UpdateToken("token-2")), features.settingsActions())
      }
    }

  @Test
  fun `when the sync delay slider is moved in the settings dialog then the new seconds are sent to settings`() =
    withEnglishLocale {
      runDesktopComposeUiTest(width = 960, height = 960) {
        val settingsState = SettingsState(isOpen = true, appMode = AppMode.ONLINE, selectedSyncDebounceSeconds = 5)
        val features = startApp(failedFirstLoad, settingsState = settingsState, wideLayout = true)

        onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
          .performScrollTo()
          .performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(12f)) }
        waitForIdle()

        assertEquals(listOf<SettingsAction>(SettingsAction.Input.SelectSyncDebounce(12)), features.settingsActions())
      }
    }

  @Test
  fun `when new credentials are saved then the memos load with them on the loading, retrying and home screens`() =
    inBothLayouts { wideLayout ->
      listOf(notLoaded, retryingFirstLoad, notLoaded.copy(initialDataLoaded = true)).forEach { memosState ->
        val features = startApp(memosState, wideLayout = wideLayout)

        val credentials = Credentials("https://new.example", "token-2")
        features.settingsNotification(SettingsEffect.Notification.OnlineConnected(credentials, accountChanged = false))
        waitUntil { MemosAction.Credentials.UpdateToken("token-2") in features.memosActions() }
        waitForIdle()

        assertEquals(
          listOf(
            MemosAction.Credentials.UpdateBaseUrl("https://new.example"),
            MemosAction.Credentials.UpdateToken("token-2"),
            MemosAction.Loading.LoadMemos,
          ),
          features.memosActions().takeLast(3),
          "memos state: $memosState",
        )
      }
    }

  @Test
  fun `when the mode is switched while the retried first load runs then the app follows the new mode`() =
    inBothLayouts { wideLayout ->
      val features = startApp(retryingFirstLoad, wideLayout = wideLayout)

      features.settingsNotification(SettingsEffect.Notification.ModeChanged(AppMode.DEMO))
      waitUntil { features.memosActions().isNotEmpty() }
      waitForIdle()

      assertEquals(listOf<AppAction>(AppAction.Mode.SetAppMode(AppMode.DEMO)), (features.app as RecordingFeature).actions)
      assertEquals(listOf<MemosAction>(MemosAction.Loading.ResetForModeChange(AppMode.DEMO)), features.memosActions())
    }

  @Test
  fun `when the retried first load returns no memos then the real empty account opens`() =
    inBothLayouts { wideLayout ->
      val features = startApp(retryingFirstLoad, wideLayout = wideLayout)
      onNodeWithTag(AppShellTestTags.FIRST_LOAD_FAILURE).assertExists()

      (features.memos as RecordingFeature).setState(notLoaded.copy(initialDataLoaded = true, memosRevision = 1))
      waitForIdle()

      onNode(hasText("Couldn't refresh", substring = true)).assertDoesNotExist()
      onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertDoesNotExist()
      onNodeWithText("No habits configured yet.").assertExists()
    }

  private fun ComposeUiTest.withFailedOfflineStart(
    repository: MemosRepository,
    wideLayout: Boolean,
    block: (Feature<MemosAction, MemosState, MemosEffect, Nothing>) -> Unit,
  ) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    try {
      val memos = createMemosFeature(offlineMemosDependencies(repository), AppMode.OFFLINE).also { it.launchIn(scope) }
      val features =
        AppFeatures(
          app = RecordingFeature(AppState(appMode = AppMode.OFFLINE, periodStartDate = LocalDate(2026, 11, 30))),
          memos = memos,
          habits = RecordingFeature(HabitsState()),
          settings = RecordingFeature(SettingsState()),
          loadPreferences = LoadPreferencesUseCase(FakePreferencesRepository()),
          owners = testOwners,
        )
      setAppContentForTest(AppMode.OFFLINE, features, wideLayout)
      waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag(AppShellTestTags.FIRST_LOAD_FAILURE).fetchSemanticsNodes().isNotEmpty() }
      block(memos)
    } finally {
      scope.cancel()
    }
  }

  private fun ComposeUiTest.startApp(
    memosState: MemosState,
    appMode: AppMode = AppMode.ONLINE,
    settingsState: SettingsState = SettingsState(),
    preferences: UserPreferences = UserPreferences(TimeRangeTab.WEEKS),
    wideLayout: Boolean,
  ): AppFeatures {
    val features =
      AppFeatures(
        app = RecordingFeature(AppState(appMode = appMode, periodStartDate = LocalDate(2026, 11, 30))),
        memos = RecordingFeature(memosState),
        habits = RecordingFeature(HabitsState()),
        settings = RecordingFeature(settingsState),
        loadPreferences = LoadPreferencesUseCase(FakePreferencesRepository(preferences)),
        owners = testOwners,
      )
    setAppContentForTest(appMode, features, wideLayout)
    waitForIdle()
    return features
  }

  private fun AppFeatures.memosActions(): List<MemosAction> = (memos as RecordingFeature).actions

  private fun AppFeatures.settingsActions(): List<SettingsAction> = (settings as RecordingFeature).actions

  private fun AppFeatures.settingsNotification(notification: SettingsEffect.Notification) {
    (settings as RecordingFeature).sendNotification(notification)
  }
}

private fun withMemosJson(
  content: String,
  block: () -> Unit,
) {
  val originalHome = System.getProperty("user.home")
  val home = createTempDirectory("vibits-offline-start").toFile()
  val originalEnvironment = System.clearProperty("vibits.env")
  System.setProperty("user.home", home.path)
  try {
    File(home, "Documents/Vibits").mkdirs()
    File(home, "Documents/Vibits/memos.json").writeText(content)
    block()
  } finally {
    System.setProperty("user.home", originalHome)
    if (originalEnvironment != null) System.setProperty("vibits.env", originalEnvironment)
    home.deleteRecursively()
  }
}

private fun offlineMemosDependencies(repository: MemosRepository): MemosDependencies {
  val credentialsRepository = FakeCredentialsRepository()
  return MemosDependencies(
    loadMemos = LoadMemosUseCase(repository),
    loadCachedMemos = LoadCachedMemosUseCase(repository),
    loadCredentials = LoadCredentialsUseCase(credentialsRepository),
    onlineAccountStore = FakeOnlineAccountStore(),
    createMemo = CreateMemoUseCase(repository),
    updateMemo = UpdateMemoUseCase(repository),
    deleteMemo = DeleteMemoUseCase(repository),
    loadSyncDebounceDuration = LoadSyncDebounceDurationUseCase(FakePreferencesRepository()),
    syncEngine = FakeSyncEngine(),
    syncQueueRepository = FakeSyncQueueRepository(),
    clock = FakeClock(),
  )
}
