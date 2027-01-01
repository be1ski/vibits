package space.be1ski.vibits.feature.homescreen.di

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import space.be1ski.vibits.core.platform.app.AppDetailsProvider
import space.be1ski.vibits.core.platform.locale.LocaleProvider
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.model.isFilled
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadStoredOrConfiguredCredentialsUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.homescreen.domain.usecase.LoadAppDetailsUseCase
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.view.AppContent
import space.be1ski.vibits.feature.homescreen.presentation.view.AppContentCallbacks
import space.be1ski.vibits.feature.homescreen.presentation.view.AppRootState
import space.be1ski.vibits.feature.homescreen.presentation.view.FeaturesState
import space.be1ski.vibits.feature.homescreen.presentation.view.SyncAppMode
import space.be1ski.vibits.feature.homescreen.presentation.view.rememberFeaturesState
import space.be1ski.vibits.feature.homescreen.presentation.view.rememberOnboardingVisibility
import space.be1ski.vibits.feature.homescreen.presentation.view.testConfig
import space.be1ski.vibits.feature.memos.di.MemosDependencies
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.ConnectionTester
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoStorageManager
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.memos.domain.usecase.CreateMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.DeleteMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.LoadCachedMemosUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.LoadMemosUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.UpdateMemoUseCase
import space.be1ski.vibits.feature.mode.di.ModeSelectionDependencies
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.CheckConnectionUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectOnlineUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ForgetConnectionUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.LearnOnlineAccountUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.LoadAppModeUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ResetAppUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.SaveAppModeUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.SwitchAppModeUseCase
import space.be1ski.vibits.feature.onboarding.data.HabitPresetsDataSourceImpl
import space.be1ski.vibits.feature.onboarding.data.OnboardingRepositoryImpl
import space.be1ski.vibits.feature.onboarding.di.OnboardingDependencies
import space.be1ski.vibits.feature.onboarding.domain.test.FakeOnboardingStore
import space.be1ski.vibits.feature.onboarding.domain.usecase.CreateFirstCheckInUseCase
import space.be1ski.vibits.feature.onboarding.domain.usecase.CreateFirstHabitUseCase
import space.be1ski.vibits.feature.onboarding.domain.usecase.GetHabitPresetsUseCase
import space.be1ski.vibits.feature.onboarding.domain.usecase.MarkOnboardingCompletedUseCase
import space.be1ski.vibits.feature.onboarding.domain.usecase.ShouldShowOnboardingUseCase
import space.be1ski.vibits.feature.settings.di.SettingsDependencies
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.LoadSyncDebounceDurationUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveLanguageUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SavePostsTimeRangeTabUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveSyncDebounceUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveThemeUseCase
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeOfflineFirstMemoOperations
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncEngine
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.time.Clock

/** What outlives the process: the stores of the device and the server. */
internal class AppFakes(
  mode: AppMode,
  account: Credentials = Credentials(baseUrl = "https://memos.example", token = "token-1"),
  onboardingCompleted: Boolean = true,
) {
  val onboardingStore = FakeOnboardingStore(onboardingCompleted)
  val modes = FakeAppModeRepository(mode)
  val credentials = FakeCredentialsRepository(account)
  val preferences = FakePreferencesRepository()
  val repository = FakeMemosRepository()
  val engine = FakeSyncEngine()
  val offlineFirst = FakeOfflineFirstMemoOperations()
  val memoStorage = FakeMemoStorageManager()
  val syncStatus = MutableStateFlow(SyncStatus())
  val clock = FakeClock()

  /** Whom the server names for every token. */
  var user = ServerUser("users/alice", createTime = null)
  val accounts = FakeOnlineAccountStore(OnlineAccount(account.baseUrl, user).takeIf { account.isFilled })

  /** `createMemo` waits for it. */
  var createMemoGate = CompletableDeferred(Unit)
  var enteredCreateMemoCalls = 0
    private set

  /** The answer of the server to a check of the pair waits for it. */
  var connectionGate = CompletableDeferred(Unit)
  var connectionChecks = 0
    private set

  /** A sync waits for it. */
  var syncGate = CompletableDeferred(Unit)

  /** The switch to another account waits for it when the stores are written already. */
  var connectedGate = CompletableDeferred(Unit)

  /** A reset waits for it when the mode is gone already. */
  var resetGate = CompletableDeferred(Unit)

  /** The reads of the stored memos and the syncs in their order, without the reads of the onboarding check. */
  val calls = mutableListOf<String>()

  /** The changed memos as the caller saw them, with their new texts. */
  val updates = mutableListOf<Pair<Memo, String>>()

  /** Every running memos feature observes the queue. */
  val runningMemosFeatures: Int get() = syncStatus.subscriptionCount.value

  val recordingRepository =
    object : MemosRepository by repository {
      override suspend fun cachedMemos(): List<Memo> {
        calls += "read"
        return repository.cachedMemos()
      }

      override suspend fun createMemo(content: String): Memo {
        enteredCreateMemoCalls++
        createMemoGate.await()
        return repository.createMemo(content)
      }

      /** Like the store of Demo: a memo it does not have is added. */
      override suspend fun updateMemo(
        memo: Memo,
        content: String,
      ): Memo {
        updates += memo to content
        val updated = Memo(name = memo.name, content = content, createTime = Clock.System.now())
        repository.cachedMemosResult = repository.cachedMemosResult.filterNot { it.name == memo.name } + updated
        return updated
      }
    }
  val connectionTester =
    ConnectionTester { _, _ ->
      connectionChecks++
      connectionGate.await()
      Result.success(user)
    }
  val gatedOfflineFirst =
    object : OfflineFirstMemoOperations by offlineFirst {
      override suspend fun clearOnlineDataIfSent(afterwards: () -> Unit): Boolean =
        offlineFirst.clearOnlineDataIfSent(afterwards).also { connectedGate.await() }

      override suspend fun clearOnlineData(afterwards: () -> Unit) {
        resetGate.await()
        offlineFirst.clearOnlineData(afterwards)
      }
    }
  val recordingEngine =
    object : SyncEngine by engine {
      override suspend fun performSync(): SyncResult {
        calls += "sync ${credentials.stored.token}"
        syncGate.await()
        return engine.performSync()
      }
    }
  val observedQueue =
    object : SyncQueueRepository by FakeSyncQueueRepository() {
      override fun observeSyncStatus(): Flow<SyncStatus> = syncStatus
    }

  /** How often the stored memos were read, by the onboarding check too, the list was loaded and a sync ran. */
  fun loads(): List<Int> = listOf(repository.cachedMemosCalls, repository.listMemosCalls, engine.performSyncCallCount)
}

/** One process: the part of `AppGraph` that the features need, over [fakes]. The real graph opens the data of the user. */
internal class TestFeaturesGraph(
  val fakes: AppFakes,
) {
  private val learnOnlineAccount = LearnOnlineAccountUseCase(fakes.connectionTester, fakes.credentials, fakes.accounts)
  private val checkConnection = CheckConnectionUseCase(fakes.connectionTester, fakes.credentials, learnOnlineAccount)
  private val connectOnline = ConnectOnlineUseCase(fakes.credentials, fakes.accounts, fakes.modes, fakes.gatedOfflineFirst)
  private val saveDailyHabitMemo = SaveDailyHabitMemoUseCase(fakes.recordingRepository) { _, _, _ -> null }
  private val bridge = bridgeTo(fakes.recordingRepository, modes = fakes.modes, accounts = fakes.accounts)
  val journal = RecordingBridge(bridge)
  var scope = createAppCoroutineScope()
    private set
  var holder = createHolder()
    private set

  /** What [TestAppRoot] composed last. */
  lateinit var shown: FeaturesState
  val features: AppFeatures get() = shown.app
  var resetAppCalls = 0

  val modeSelectionDependencies =
    ModeSelectionDependencies(
      checkServer = checkConnection,
      connectServer = connectOnline,
      loadStoredOrConfiguredCredentials =
        LoadStoredOrConfiguredCredentialsUseCase(LoadCredentialsUseCase(fakes.credentials), localConfigProvider = { null }),
      saveAppMode = SaveAppModeUseCase(fakes.modes),
    )
  private val onboardingRepository =
    OnboardingRepositoryImpl(fakes.onboardingStore, HabitPresetsDataSourceImpl(), fakes.repository)
  val onboardingDependencies =
    OnboardingDependencies(
      createFirstHabit = CreateFirstHabitUseCase(CreateMemoUseCase(fakes.recordingRepository)),
      createFirstCheckIn = CreateFirstCheckInUseCase(fakes.recordingRepository, saveDailyHabitMemo),
      markOnboardingCompleted = MarkOnboardingCompletedUseCase(onboardingRepository),
      getHabitPresets = GetHabitPresetsUseCase(onboardingRepository),
    )
  val shouldShowOnboarding = ShouldShowOnboardingUseCase(onboardingRepository)

  /** What `AppGraph.resetGraph` does to the graph. */
  fun reset() {
    scope.cancel()
    scope = createAppCoroutineScope()
    holder = createHolder()
    holder.release()
  }

  fun close() = scope.cancel()

  private fun createHolder() =
    AppFeaturesHolder(
      factory =
        AppFeaturesFactory(
          loadPreferences = LoadPreferencesUseCase(fakes.preferences),
          loadAppMode = LoadAppModeUseCase(fakes.modes),
          savePostsTimeRangeTab = SavePostsTimeRangeTabUseCase(fakes.preferences),
          memosDependencies = memosDependencies(),
          habitsDependencies = habitsOver(journal),
          settingsDependencies = settingsDependencies(),
          learnOnlineAccount = learnOnlineAccount,
          memosJournal = bridge,
        ),
      appScope = scope,
      loadAppDetails = LoadAppDetailsUseCase(AppDetailsProvider()),
      loadAppMode = LoadAppModeUseCase(fakes.modes),
      loadCredentials = LoadCredentialsUseCase(fakes.credentials),
      onlineAccountStore = fakes.accounts,
    )

  private fun memosDependencies() =
    MemosDependencies(
      loadMemos = LoadMemosUseCase(fakes.recordingRepository),
      loadCachedMemos = LoadCachedMemosUseCase(fakes.recordingRepository),
      loadCredentials = LoadCredentialsUseCase(fakes.credentials),
      onlineAccountStore = fakes.accounts,
      createMemo = CreateMemoUseCase(fakes.recordingRepository),
      updateMemo = UpdateMemoUseCase(fakes.recordingRepository),
      deleteMemo = DeleteMemoUseCase(fakes.recordingRepository),
      loadSyncDebounceDuration = LoadSyncDebounceDurationUseCase(fakes.preferences),
      syncEngine = fakes.recordingEngine,
      syncQueueRepository = fakes.observedQueue,
      clock = fakes.clock,
    )

  private fun settingsDependencies() =
    SettingsDependencies(
      checkServer = checkConnection,
      connectServer = connectOnline,
      switchAppMode = SwitchAppModeUseCase(fakes.modes),
      resetApp =
        ResetAppUseCase(
          appModeRepository = fakes.modes,
          memoStorageManager = fakes.memoStorage,
          forgetConnection = ForgetConnectionUseCase(fakes.gatedOfflineFirst, fakes.credentials, fakes.accounts),
          preferencesRepository = fakes.preferences,
          onboardingStore = fakes.onboardingStore,
        ),
      countUnsent = { if (fakes.gatedOfflineFirst.hasUnsentChanges()) 1 else 0 },
      saveLanguage = SaveLanguageUseCase(fakes.preferences, LocaleProvider()),
      saveTheme = SaveThemeUseCase(fakes.preferences),
      saveSyncDebounce = SaveSyncDebounceUseCase(fakes.preferences),
      exportService = testConfig().exportService,
    )
}

/** `AppRoot` over [graph], which shows neither the theme nor the language. */
@Composable
internal fun TestAppRoot(graph: TestFeaturesGraph) {
  val rootState =
    remember {
      AppRootState(
        initialMode = graph.fakes.modes.storedMode,
        initialTheme = graph.fakes.preferences.stored.theme,
        initialLanguage = graph.fakes.preferences.stored.language,
        currentVersion = "",
      )
    }
  val onboarding = rememberOnboardingVisibility(rootState.appMode) { graph.shouldShowOnboarding() }
  val config = remember { testConfig() }
  val featuresState =
    rememberFeaturesState(
      modeSelectionDependencies = graph.modeSelectionDependencies,
      isResetFailed = rootState.isResetFailed,
      onboardingDependencies = graph.onboardingDependencies,
      featuresHolder = { graph.holder },
      featuresVersion = rootState.featuresVersion,
      onModeSelected = {
        rootState.featuresVersion++
        rootState.appMode = it
      },
      onOnboardingCompleted = onboarding::end,
    )
  SideEffect { graph.shown = featuresState }

  SyncAppMode(featuresState, rootState.appMode) { rootState.appMode = it }
  AppContent(
    appMode = rootState.appMode,
    showOnboarding = onboarding.isShown,
    justFinishedOnboarding = false,
    featuresState = featuresState,
    config = config,
    callbacks =
      AppContentCallbacks(
        onHomeScreenShown = {},
        onResetApp = { isComplete ->
          graph.resetAppCalls++
          graph.reset()
          rootState.leaveAfterReset(graph.fakes.preferences.stored, isComplete)
        },
        onThemeChanged = {},
        onLanguageChanged = {},
      ),
  )
}
