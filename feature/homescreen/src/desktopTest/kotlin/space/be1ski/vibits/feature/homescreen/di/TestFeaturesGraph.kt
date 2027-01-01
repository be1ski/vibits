package space.be1ski.vibits.feature.homescreen.di

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import space.be1ski.vibits.core.platform.app.AppDetailsProvider
import space.be1ski.vibits.core.platform.locale.LocaleProvider
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.core.platform.test.FakeFileExporter
import space.be1ski.vibits.core.platform.test.FakeOldOfflineData
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.model.isFilled
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadStoredOrConfiguredCredentialsUseCase
import space.be1ski.vibits.feature.feed.di.FeedDependencies
import space.be1ski.vibits.feature.habits.di.HabitsDependencies
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.homescreen.domain.usecase.LoadAppDetailsUseCase
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.StoredSettings
import space.be1ski.vibits.feature.homescreen.presentation.view.AppContent
import space.be1ski.vibits.feature.homescreen.presentation.view.AppContentCallbacks
import space.be1ski.vibits.feature.homescreen.presentation.view.AppRootState
import space.be1ski.vibits.feature.homescreen.presentation.view.FeaturesState
import space.be1ski.vibits.feature.homescreen.presentation.view.SyncAppMode
import space.be1ski.vibits.feature.homescreen.presentation.view.loadedView
import space.be1ski.vibits.feature.homescreen.presentation.view.rememberFeaturesState
import space.be1ski.vibits.feature.homescreen.presentation.view.rememberOnboardingVisibility
import space.be1ski.vibits.feature.homescreen.presentation.view.testConfig
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.NewId
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.ConnectionTester
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoStorageManager
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.memos.domain.usecase.CreateMemoUseCase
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
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionOldDataEffectHandler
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
import space.be1ski.vibits.feature.settings.domain.usecase.SaveLanguageUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SavePostsTimeRangeTabUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveSyncDebounceUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveThemeUseCase
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations
import space.be1ski.vibits.feature.sync.domain.test.FakeOfflineFirstMemoOperations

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
  val journals = JournalsOfModes(mode)
  val offlineFirst = FakeOfflineFirstMemoOperations()
  val memoStorage = FakeMemoStorageManager()
  val clock = FakeClock()
  val oldOfflineData = FakeOldOfflineData()

  init {
    AppMode.entries.forEach { show(it, emptyJournal) }
  }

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

  /** The switch to another account waits for it when the stores are written already. */
  var connectedGate = CompletableDeferred(Unit)

  /** A reset waits for it when the mode is gone already. */
  var resetGate = CompletableDeferred(Unit)

  val recordingRepository =
    object : MemosRepository by repository {
      override suspend fun createMemo(content: String): Memo {
        enteredCreateMemoCalls++
        createMemoGate.await()
        return repository.createMemo(content)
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

  /** A pass of the journal of [mode] has just brought [journal]. */
  fun show(
    mode: AppMode,
    journal: Journal,
  ) {
    journals.of(mode).view.value = loadedView(journal, mode).copy(passEndedAt = clock.now())
  }
}

/**
 * One journal per mode. What the real ones do by themselves a test does here: it sets their `view`, and reads in [entered] and in
 * `calls` what they were told.
 */
internal class JournalsOfModes(
  mode: AppMode,
) : Journals {
  private val ofModes = AppMode.entries.associateWith { FakeJournalRepository() }
  override val current = MutableStateFlow<JournalRepository>(of(mode))
  val entered = mutableListOf<AppMode>()

  /** Runs in place of the change of [current], which a test can hold back so. */
  var onEnter: (AppMode) -> Unit = { current.value = of(it) }

  /** Each running feed observes the journal. */
  val runningFeeds: Int get() = current.subscriptionCount.value

  fun of(mode: AppMode): FakeJournalRepository = ofModes.getValue(mode)

  /** All that the journals were told to do, without the changes. */
  fun told(): List<String> = entered.map { "enter $it" } + ofModes.values.flatMap { it.calls }

  override fun enter(mode: AppMode) {
    entered += mode
    onEnter(mode)
  }
}

/** One process: the part of `AppGraph` that the features need, over [fakes]. The real graph opens the data of the user. */
internal class TestFeaturesGraph(
  val fakes: AppFakes,
) {
  private val learnOnlineAccount = LearnOnlineAccountUseCase(fakes.connectionTester, fakes.credentials, fakes.accounts)
  private val checkConnection = CheckConnectionUseCase(fakes.connectionTester, fakes.credentials, learnOnlineAccount)
  private val connectOnline = ConnectOnlineUseCase(fakes.credentials, fakes.accounts, fakes.modes, fakes.gatedOfflineFirst)
  private var ids = 0
  private val newId = NewId { "id ${++ids}" }
  private val saveDailyHabitMemo = SaveDailyHabitMemoUseCase(fakes.recordingRepository) { _, _, _ -> null }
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
      oldDataHandler = ModeSelectionOldDataEffectHandler(fakes.oldOfflineData, FakeFileExporter(), fakes.clock),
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
          feedDependencies = FeedDependencies(fakes.journals, newId, fakes.clock),
          habitsDependencies = HabitsDependencies(BuildActivityDataUseCase(BuildDayDataUseCase()), fakes.journals, newId, fakes.clock),
          settingsDependencies = settingsDependencies(),
          learnOnlineAccount = learnOnlineAccount,
          storedSettings = StoredSettings(LoadPreferencesUseCase(fakes.preferences), LoadCredentialsUseCase(fakes.credentials)),
          journals = fakes.journals,
        ),
      appScope = scope,
      loadAppDetails = LoadAppDetailsUseCase(AppDetailsProvider()),
      loadAppMode = LoadAppModeUseCase(fakes.modes),
      loadCredentials = LoadCredentialsUseCase(fakes.credentials),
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
          rootState.leaveAfterReset(graph.holder, graph.fakes.preferences.stored, isComplete)
        },
        onThemeChanged = {},
        onLanguageChanged = {},
      ),
  )
}
