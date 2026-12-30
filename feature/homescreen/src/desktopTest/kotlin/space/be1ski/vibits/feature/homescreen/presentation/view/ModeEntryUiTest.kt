package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.app.AppDetails
import space.be1ski.vibits.core.platform.locale.LocaleProvider
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadKeychainCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadStoredOrConfiguredCredentialsUseCase
import space.be1ski.vibits.feature.habits.di.HabitsDependencies
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveHabitsConfigMemoUseCase
import space.be1ski.vibits.feature.homescreen.di.AppFeaturesFactory
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.memos.di.MemosDependencies
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.domain.repository.ConnectionTester
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoStorageManager
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.memos.domain.usecase.CreateMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.DeleteMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.LoadCachedMemosUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.LoadMemosUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.UpdateMemoUseCase
import space.be1ski.vibits.feature.memos.presentation.view.FeedTestTags
import space.be1ski.vibits.feature.mode.di.ModeSelectionDependencies
import space.be1ski.vibits.feature.mode.di.createModeSelectionFeature
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.CheckConnectionUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectOnlineUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.LearnOnlineAccountUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.LoadAppModeUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ResetAppUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ResetAppWithMemosUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.SaveAppModeUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.SwitchAppModeUseCase
import space.be1ski.vibits.feature.onboarding.domain.test.FakeOnboardingStore
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingEffect
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingState
import space.be1ski.vibits.feature.settings.di.SettingsDependencies
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.LoadSyncDebounceDurationUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveLanguageUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SavePostsTimeRangeTabUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveSyncDebounceUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveThemeUseCase
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.model.ConflictType
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import space.be1ski.vibits.feature.sync.domain.test.FakeOfflineFirstMemoOperations
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncEngine
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ModeEntryUiTest {
  private val note = Memo(name = "memos/1", content = "a note to see")

  @Test
  fun `when credentials are stored but no mode is chosen then a sync runs only after the choice of Online`() =
    liveAppTest(AppMode.NOT_SELECTED) { app ->
      assertEquals(emptyList(), app.calls)

      onNodeWithText("Use saved").performClick()
      waitForIdle()

      assertEquals(listOf("read", "sync token-1"), app.calls)
    }

  @Test
  fun `when the first load finds a conflict then the conflict dialog opens over its memos`() {
    val conflict =
      SyncConflict(
        operation = SyncOperation(id = "op-1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "local"),
        localMemo = null,
        serverMemo = null,
        conflictType = ConflictType.SERVER_NEWER,
      )
    liveAppTest(AppMode.ONLINE, prepare = { engine.performSyncResult = SyncResult.Conflict(listOf(conflict), listOf(note)) }) { app ->
      app.features.app.send(AppAction.Navigation.SelectScreen(Screen.FEED))
      waitForIdle()

      onNodeWithTag(FeedTestTags.SYNC_CONFLICT_DIALOG).assertIsDisplayed()
      onNodeWithText("a note to see").assertExists()
    }
  }

  @Test
  fun `when Offline is switched to Online with the same credentials then one sync runs after the read`() =
    liveAppTest(AppMode.OFFLINE) { app ->
      assertEquals(listOf("read"), app.calls)

      app.saveSettings(AppMode.ONLINE, token = "token-1")
      waitForIdle()

      assertEquals(listOf("read", "read", "sync token-1"), app.calls)
    }

  @Test
  fun `when Offline is switched to Online with new credentials then one sync runs with them`() =
    liveAppTest(AppMode.OFFLINE) { app ->
      app.saveSettings(AppMode.ONLINE, token = "token-2")
      waitForIdle()

      assertEquals(listOf("read", "read", "sync token-2"), app.calls)
    }

  @Test
  fun `when the same account takes a new token in Online then its memos stay on the screen during the one sync`() =
    liveAppTest(AppMode.ONLINE, prepare = { engine.performSyncResult = SyncResult.Success(listOf(note)) }) { app ->
      app.features.app.send(AppAction.Navigation.SelectScreen(Screen.FEED))
      val sync = app.fakes.holdSyncs()

      app.saveSettings(AppMode.ONLINE, token = "token-2")
      waitForIdle()

      assertEquals(listOf("read", "sync token-1", "sync token-2"), app.calls)
      onNodeWithText("a note to see").assertExists()

      sync.complete(Unit)
      waitForIdle()

      assertEquals(listOf("read", "sync token-1", "sync token-2"), app.calls)
      onNodeWithText("a note to see").assertExists()
    }

  @Test
  fun `when another account connects in Online then the old memos leave the screen before its one sync ends`() =
    liveAppTest(AppMode.ONLINE, prepare = { engine.performSyncResult = SyncResult.Success(listOf(note)) }) { app ->
      app.features.app.send(AppAction.Navigation.SelectScreen(Screen.FEED))
      waitForIdle()
      onNodeWithText("a note to see").assertExists()
      app.fakes.user = ServerUser("users/bob", createTime = null)
      app.fakes.engine.performSyncResult = SyncResult.Success(listOf(Memo(name = "memos/2", content = "a note of the new account")))
      val sync = app.fakes.holdSyncs()

      app.saveSettings(AppMode.ONLINE, token = "token-2")
      waitForIdle()

      assertEquals(listOf("read", "sync token-1", "read", "sync token-2"), app.calls)
      onNodeWithText("a note to see").assertDoesNotExist()

      sync.complete(Unit)
      waitForIdle()

      assertEquals(listOf("read", "sync token-1", "read", "sync token-2"), app.calls)
      onNodeWithText("a note to see").assertDoesNotExist()
      onNodeWithText("a note of the new account").assertExists()
    }

  @Test
  fun `when the app starts in Online with data of an unknown account then it asks the server whose they are`() =
    liveAppTest(AppMode.ONLINE, prepare = { accounts.clear() }) { app ->
      assertEquals(OnlineAccount("https://memos.example", app.fakes.user), app.fakes.accounts.stored)
      assertEquals(listOf("read", "sync token-1"), app.calls)
    }

  @Test
  fun `when the app starts in another mode then it does not ask the server about the account`() =
    listOf(AppMode.OFFLINE, AppMode.DEMO, AppMode.NOT_SELECTED).forEach { mode ->
      liveAppTest(mode, prepare = { accounts.clear() }) { app ->
        assertEquals(0, app.connectionChecks, "$mode")
        assertEquals(null, app.fakes.accounts.stored, "$mode")
      }
    }

  @Test
  fun `when Online is switched to Offline with edited credentials then no sync runs`() =
    liveAppTest(AppMode.ONLINE) { app ->
      app.saveSettings(AppMode.OFFLINE, token = "token-2")
      waitForIdle()

      assertEquals(AppMode.OFFLINE, app.fakes.modes.storedMode)
      assertEquals(listOf("read", "sync token-1", "read"), app.calls)
    }

  @Test
  fun `when Offline is switched to Online with operations in the queue then the dot shows them without a new write`() =
    liveAppTest(AppMode.OFFLINE, prepare = { queue.syncStatus = SyncStatus(pendingCount = 1) }) { app ->
      assertFalse(isPendingDotShown())

      app.saveSettings(AppMode.ONLINE, token = "token-1")
      waitForIdle()

      assertTrue(isPendingDotShown())
    }

  private fun ComposeUiTest.isPendingDotShown(): Boolean {
    val pixels = onRoot().captureToImage().toPixelMap()
    val pendingColor = Color(0xFFFF9800)
    return (0 until pixels.width).any { x -> (0 until pixels.height).any { y -> pixels[x, y] == pendingColor } }
  }

  @Test
  fun `when the onboarding is completed or skipped then the memos it wrote are loaded once and shown`() =
    listOf(OnboardingEffect.Notification.Completed, OnboardingEffect.Notification.Skipped).forEach { end ->
      liveAppTest(AppMode.OFFLINE, showOnboarding = true) { app ->
        assertEquals(listOf("read"), app.calls)
        app.fakes.repository.listMemosResult = Result.success(listOf(note))

        app.onboarding.sendNotification(end)
        app.features.app.send(AppAction.Navigation.SelectScreen(Screen.FEED))
        waitForIdle()

        assertEquals(1, app.fakes.repository.listMemosCalls, "$end")
        onNodeWithText("a note to see").assertExists()
      }
    }

  @Test
  fun `when the stored memos cannot be read in Online then the load runs and its failure offers Retry`() =
    liveAppTest(
      AppMode.ONLINE,
      prepare = {
        repository.cachedMemosError = IllegalStateException("the database cannot be read")
        engine.performSyncResult = SyncResult.Error("HTTP 503", MemosHttpException(503), memos = null)
      },
    ) { app ->
      assertEquals(listOf("read", "sync token-1"), app.calls)
      onNodeWithTag(AppShellTestTags.FIRST_LOAD_FAILURE).assertExists()

      app.fakes.engine.performSyncResult = SyncResult.Success(listOf(note))
      onNodeWithText("Retry").performClick()
      app.features.app.send(AppAction.Navigation.SelectScreen(Screen.FEED))
      waitForIdle()

      assertEquals(listOf("read", "sync token-1", "sync token-1"), app.calls)
      onNodeWithText("a note to see").assertExists()
    }

  private fun liveAppTest(
    mode: AppMode,
    showOnboarding: Boolean = false,
    prepare: AppFakes.() -> Unit = {},
    block: ComposeUiTest.(LiveApp) -> Unit,
  ) = inBothLayouts { wideLayout ->
    val app = LiveApp(AppFakes(mode).apply(prepare))
    try {
      setContent {
        val features = app.rememberFeatures()
        val appState by features.app.state.collectAsState()
        VibitsTheme(wideLayout = wideLayout) {
          AppContentForTest(appState.appMode, features, app.onboarding, showOnboarding, app.modeSelection)
        }
      }
      waitForIdle()
      block(app)
    } finally {
      app.close()
    }
  }
}

private class AppFakes(
  mode: AppMode,
) {
  val modes = FakeAppModeRepository(mode)
  val credentials = FakeCredentialsRepository(Credentials(baseUrl = "https://memos.example", token = "token-1"))
  val repository = FakeMemosRepository()
  val engine = FakeSyncEngine()
  val queue = FakeSyncQueueRepository()
  val offlineFirst = FakeOfflineFirstMemoOperations()

  /** Whom the server names for every token. */
  var user = ServerUser("users/alice", createTime = null)
  val accounts = FakeOnlineAccountStore(OnlineAccount("https://memos.example", user))
  var syncGate = CompletableDeferred(Unit)
    private set

  fun holdSyncs(): CompletableDeferred<Unit> = CompletableDeferred<Unit>().also { syncGate = it }
}

/** The real features over fakes. They run unconfined, so an action has done its work when `send` returns. */
private class LiveApp(
  val fakes: AppFakes,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
  private val connectionTester =
    ConnectionTester { _, _ ->
      connectionChecks++
      Result.success(fakes.user)
    }
  private val learnOnlineAccount = LearnOnlineAccountUseCase(connectionTester, fakes.credentials, fakes.accounts)
  private val checkConnection = CheckConnectionUseCase(connectionTester, fakes.credentials, learnOnlineAccount)
  private val connectOnline = ConnectOnlineUseCase(fakes.credentials, fakes.accounts, fakes.modes, fakes.offlineFirst)
  private val preferences = FakePreferencesRepository()
  val calls = mutableListOf<String>()
  var connectionChecks = 0
    private set
  val onboarding =
    RecordingFeature<OnboardingAction, OnboardingState, OnboardingEffect.Command, OnboardingEffect.Notification>(OnboardingState())
  private val recordingRepository =
    object : MemosRepository by fakes.repository {
      override suspend fun cachedMemos(): List<Memo> {
        calls += "read"
        return fakes.repository.cachedMemos()
      }
    }
  private val recordingEngine =
    object : SyncEngine by fakes.engine {
      override suspend fun performSync(): SyncResult {
        calls += "sync ${fakes.credentials.stored.token}"
        fakes.syncGate.await()
        return fakes.engine.performSync()
      }
    }

  private val factory =
    AppFeaturesFactory(
      loadPreferences = LoadPreferencesUseCase(preferences),
      loadAppMode = LoadAppModeUseCase(fakes.modes),
      savePostsTimeRangeTab = SavePostsTimeRangeTabUseCase(preferences),
      memosDependencies = memosDependencies(),
      habitsDependencies =
        HabitsDependencies(
          memosRepository = recordingRepository,
          buildActivityDataUseCase = BuildActivityDataUseCase(BuildDayDataUseCase()),
          saveDailyHabitMemo = SaveDailyHabitMemoUseCase(recordingRepository),
          saveHabitsConfigMemo = SaveHabitsConfigMemoUseCase(recordingRepository),
        ),
      settingsDependencies = settingsDependencies(),
      learnOnlineAccount = learnOnlineAccount,
    )
  val modeSelection = createModeSelectionFeature(modeSelectionDependencies())
  lateinit var features: AppFeatures
    private set

  /** Repeats what `AppRoot` and `rememberFeaturesState` do: they take the factory from the real graph. */
  @Composable
  fun rememberFeatures(): AppFeatures {
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
      modeSelection.launchIn(this)
      modeSelection.notifications.collect { version++ }
    }
    return remember(version) { factory.create(scope, AppDetails("dev", "", "", "", "")).also { features = it } }
  }

  fun saveSettings(
    mode: AppMode,
    token: String,
  ) {
    features.openSettings()
    listOf(
      SettingsAction.Input.UpdateToken(token),
      SettingsAction.Input.SelectMode(mode),
      SettingsAction.SaveAndLogs.Save,
    ).forEach(features.settings::send)
  }

  fun close() = scope.cancel()

  private fun memosDependencies() =
    MemosDependencies(
      loadMemos = LoadMemosUseCase(recordingRepository),
      loadCachedMemos = LoadCachedMemosUseCase(recordingRepository),
      loadCredentials = LoadCredentialsUseCase(fakes.credentials),
      createMemo = CreateMemoUseCase(recordingRepository),
      updateMemo = UpdateMemoUseCase(recordingRepository),
      deleteMemo = DeleteMemoUseCase(recordingRepository),
      loadSyncDebounceDuration = LoadSyncDebounceDurationUseCase(preferences),
      syncEngine = recordingEngine,
      syncQueueRepository = fakes.queue,
    )

  private fun modeSelectionDependencies() =
    ModeSelectionDependencies(
      checkConnection = checkConnection,
      connectOnline = connectOnline,
      loadStoredOrConfiguredCredentials =
        LoadStoredOrConfiguredCredentialsUseCase(LoadCredentialsUseCase(fakes.credentials), localConfigProvider = { null }),
      loadCredentials = LoadCredentialsUseCase(fakes.credentials),
      loadKeychainCredentials = LoadKeychainCredentialsUseCase(fakes.credentials),
      saveAppMode = SaveAppModeUseCase(fakes.modes),
    )

  private fun settingsDependencies(): SettingsDependencies {
    val resetApp =
      ResetAppUseCase(fakes.modes, fakes.credentials, preferences, FakeOnboardingStore(), fakes.offlineFirst, fakes.accounts)
    return SettingsDependencies(
      checkConnection = checkConnection,
      connectOnline = connectOnline,
      switchAppMode = SwitchAppModeUseCase(fakes.modes),
      resetApp = resetApp,
      resetAppWithMemos = ResetAppWithMemosUseCase(resetApp, FakeMemoStorageManager()),
      offlineFirstMemoOperations = fakes.offlineFirst,
      saveLanguage = SaveLanguageUseCase(preferences, LocaleProvider()),
      saveTheme = SaveThemeUseCase(preferences),
      saveSyncDebounce = SaveSyncDebounceUseCase(preferences),
      exportService = testConfig().exportService,
    )
  }
}
