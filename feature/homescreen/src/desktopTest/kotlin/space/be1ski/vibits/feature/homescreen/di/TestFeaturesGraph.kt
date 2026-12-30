package space.be1ski.vibits.feature.homescreen.di

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import space.be1ski.vibits.core.platform.app.AppDetailsProvider
import space.be1ski.vibits.core.platform.locale.LocaleProvider
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.usecase.InitializeCredentialsFromEnvUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadKeychainCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.SaveCredentialsUseCase
import space.be1ski.vibits.feature.habits.di.HabitsDependencies
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveHabitsConfigMemoUseCase
import space.be1ski.vibits.feature.homescreen.domain.usecase.LoadAppDetailsUseCase
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.view.AppContent
import space.be1ski.vibits.feature.homescreen.presentation.view.AppContentCallbacks
import space.be1ski.vibits.feature.homescreen.presentation.view.FeaturesState
import space.be1ski.vibits.feature.homescreen.presentation.view.SyncAppMode
import space.be1ski.vibits.feature.homescreen.presentation.view.rememberFeaturesState
import space.be1ski.vibits.feature.homescreen.presentation.view.rememberOnboardingVisibility
import space.be1ski.vibits.feature.homescreen.presentation.view.testConfig
import space.be1ski.vibits.feature.memos.di.MemosDependencies
import space.be1ski.vibits.feature.memos.domain.model.Memo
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
import space.be1ski.vibits.feature.mode.domain.usecase.LoadAppModeUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ResetAppUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ResetAppWithMemosUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.SaveAppModeUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.SwitchAppModeUseCase
import space.be1ski.vibits.feature.onboarding.data.HabitPresetsDataSourceImpl
import space.be1ski.vibits.feature.onboarding.data.OnboardingRepositoryImpl
import space.be1ski.vibits.feature.onboarding.di.OnboardingDependencies
import space.be1ski.vibits.feature.onboarding.domain.test.FakeOnboardingStore
import space.be1ski.vibits.feature.onboarding.domain.usecase.CreateFirstCheckInUseCase
import space.be1ski.vibits.feature.onboarding.domain.usecase.CreateFirstHabitUseCase
import space.be1ski.vibits.feature.onboarding.domain.usecase.GetHabitPresetsUseCase
import space.be1ski.vibits.feature.onboarding.domain.usecase.IsOnboardingCompletedUseCase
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
  val syncStatus = MutableStateFlow(SyncStatus())

  /** `createMemo` waits for it. */
  var createMemoGate = CompletableDeferred(Unit)
  var enteredCreateMemoCalls = 0
    private set

  /** The reads of the stored memos and the syncs in their order, without the reads of the onboarding check. */
  val calls = mutableListOf<String>()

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
        name: String,
        content: String,
      ): Memo {
        val updated = Memo(name = name, content = content, createTime = Clock.System.now())
        repository.cachedMemosResult = repository.cachedMemosResult.filterNot { it.name == name } + updated
        return updated
      }
    }
  val recordingEngine =
    object : SyncEngine by engine {
      override suspend fun performSync(): SyncResult {
        calls += "sync ${credentials.stored.token}"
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
      connectionTester = { _, _ -> Result.success(Unit) },
      initializeCredentialsFromEnv =
        InitializeCredentialsFromEnvUseCase(
          LoadCredentialsUseCase(fakes.credentials),
          SaveCredentialsUseCase(fakes.credentials),
          localConfigProvider = { null },
        ),
      loadCredentials = LoadCredentialsUseCase(fakes.credentials),
      loadKeychainCredentials = LoadKeychainCredentialsUseCase(fakes.credentials),
      saveCredentials = SaveCredentialsUseCase(fakes.credentials),
      saveAppMode = SaveAppModeUseCase(fakes.modes),
    )
  private val onboardingRepository =
    OnboardingRepositoryImpl(fakes.onboardingStore, HabitPresetsDataSourceImpl(), fakes.repository)
  val onboardingDependencies =
    OnboardingDependencies(
      createFirstHabit = CreateFirstHabitUseCase(CreateMemoUseCase(fakes.recordingRepository)),
      createFirstCheckIn = CreateFirstCheckInUseCase(fakes.recordingRepository, CreateMemoUseCase(fakes.recordingRepository)),
      markOnboardingCompleted = MarkOnboardingCompletedUseCase(onboardingRepository),
      isOnboardingCompleted = IsOnboardingCompletedUseCase(onboardingRepository),
      shouldShowOnboarding = ShouldShowOnboardingUseCase(onboardingRepository),
      getHabitPresets = GetHabitPresetsUseCase(onboardingRepository),
    )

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
          habitsDependencies = habitsDependencies(),
          settingsDependencies = settingsDependencies(),
        ),
      appScope = scope,
      loadAppDetails = LoadAppDetailsUseCase(AppDetailsProvider()),
    )

  private fun memosDependencies() =
    MemosDependencies(
      loadMemos = LoadMemosUseCase(fakes.recordingRepository),
      loadCachedMemos = LoadCachedMemosUseCase(fakes.recordingRepository),
      loadCredentials = LoadCredentialsUseCase(fakes.credentials),
      saveCredentials = SaveCredentialsUseCase(fakes.credentials),
      createMemo = CreateMemoUseCase(fakes.recordingRepository),
      updateMemo = UpdateMemoUseCase(fakes.recordingRepository),
      deleteMemo = DeleteMemoUseCase(fakes.recordingRepository),
      loadSyncDebounceDuration = LoadSyncDebounceDurationUseCase(fakes.preferences),
      syncEngine = fakes.recordingEngine,
      syncQueueRepository = fakes.observedQueue,
    )

  private fun habitsDependencies() =
    HabitsDependencies(
      memosRepository = fakes.recordingRepository,
      buildActivityDataUseCase = BuildActivityDataUseCase(BuildDayDataUseCase()),
      saveDailyHabitMemo = SaveDailyHabitMemoUseCase(fakes.recordingRepository),
      saveHabitsConfigMemo = SaveHabitsConfigMemoUseCase(fakes.recordingRepository),
    )

  private fun settingsDependencies(): SettingsDependencies {
    val offlineFirst = FakeOfflineFirstMemoOperations()
    val resetApp = ResetAppUseCase(fakes.modes, fakes.credentials, fakes.preferences, fakes.onboardingStore, offlineFirst)
    return SettingsDependencies(
      connectionTester = { _, _ -> Result.success(Unit) },
      switchAppMode = SwitchAppModeUseCase(fakes.modes),
      saveCredentials = SaveCredentialsUseCase(fakes.credentials),
      resetApp = resetApp,
      resetAppWithMemos = ResetAppWithMemosUseCase(resetApp, FakeMemoStorageManager()),
      offlineFirstMemoOperations = offlineFirst,
      saveLanguage = SaveLanguageUseCase(fakes.preferences, LocaleProvider()),
      saveTheme = SaveThemeUseCase(fakes.preferences),
      saveSyncDebounce = SaveSyncDebounceUseCase(fakes.preferences),
      exportService = testConfig().exportService,
    )
  }
}

/** `AppRoot` over [graph], without the theme and the language. */
@Composable
internal fun TestAppRoot(graph: TestFeaturesGraph) {
  var featuresVersion by remember { mutableIntStateOf(0) }
  var appMode by remember { mutableStateOf(graph.fakes.modes.storedMode) }
  val onboarding = rememberOnboardingVisibility(appMode) { graph.onboardingDependencies.shouldShowOnboarding() }
  val config = remember { testConfig() }
  val featuresState =
    rememberFeaturesState(
      modeSelectionDependencies = graph.modeSelectionDependencies,
      onboardingDependencies = graph.onboardingDependencies,
      featuresHolder = { graph.holder },
      featuresVersion = featuresVersion,
      onModeSelected = {
        featuresVersion++
        appMode = it
      },
      onOnboardingCompleted = onboarding::end,
    )
  SideEffect { graph.shown = featuresState }

  SyncAppMode(featuresState, appMode) { appMode = it }
  AppContent(
    appMode = appMode,
    showOnboarding = onboarding.isShown,
    justFinishedOnboarding = false,
    featuresState = featuresState,
    config = config,
    callbacks =
      AppContentCallbacks(
        onHomeScreenShown = {},
        onResetApp = {
          graph.resetAppCalls++
          graph.reset()
          featuresVersion++
          appMode = AppMode.NOT_SELECTED
        },
        onThemeChanged = {},
        onLanguageChanged = {},
      ),
  )
}
