package space.be1ski.vibits.feature.homescreen.di

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.core.platform.app.AppDetailsProvider
import space.be1ski.vibits.core.platform.locale.LocaleProvider
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.core.platform.test.FakeFileExporter
import space.be1ski.vibits.core.platform.test.FakeOldOfflineData
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadStoredOrConfiguredCredentialsUseCase
import space.be1ski.vibits.feature.feed.di.FeedDependencies
import space.be1ski.vibits.feature.habits.di.HabitsDependencies
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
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
import space.be1ski.vibits.feature.journal.domain.Checked
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.NewId
import space.be1ski.vibits.feature.journal.domain.OnlineJournal
import space.be1ski.vibits.feature.journal.domain.ServerCheck
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeOfflineData
import space.be1ski.vibits.feature.mode.di.ModeSelectionDependencies
import space.be1ski.vibits.feature.mode.domain.repository.AppModeRepository
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.CheckServerUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectServerUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ForgetConnectionUseCase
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
import space.be1ski.vibits.feature.settings.domain.usecase.ExportService
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveLanguageUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SavePostsTimeRangeTabUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveSyncDebounceUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveThemeUseCase

/** What outlives the process: the stores of the device and the server. */
internal class AppFakes(
  mode: AppMode,
  account: Credentials = Credentials(baseUrl = "https://vibits.example", token = "token-1"),
  onboardingCompleted: Boolean = true,
) {
  val onboardingStore = FakeOnboardingStore(onboardingCompleted)
  val modes = FakeAppModeRepository(mode)
  val credentials = FakeCredentialsRepository(account)
  val preferences = FakePreferencesRepository()
  val journals = JournalsOfModes(mode)
  val offlineData = FakeOfflineData()
  val files = FakeFileExporter()
  val clock = FakeClock()
  val oldOfflineData = FakeOldOfflineData()

  init {
    AppMode.entries.forEach { show(it, emptyJournal) }
  }

  /** Whose data the server gives for every key. */
  var serverAccount = "alice"

  /** How often the app has asked whether to show the onboarding. */
  var onboardingChecks = 0

  /** The answer of the server to a check of the pair waits for it. */
  var connectionGate = CompletableDeferred(Unit)
  var connectionChecks = 0
    private set

  /** A connection waits for it when the stores are written already. */
  var connectedGate = CompletableDeferred(Unit)

  /** The copy of Online is dropped after it: in a reset when the mode is gone, in a connection when the pair is stored. */
  var dropGate = CompletableDeferred(Unit)

  val serverCheck =
    ServerCheck { _, _ ->
      connectionChecks++
      connectionGate.await()
      Checked.Ready(Meta(api = 1, server = "1.1.0", storage = "ok", account = serverAccount, memos = "26.11.3"))
    }
  val gatedModes =
    object : AppModeRepository by modes {
      override suspend fun saveModeOnDisk(mode: AppMode) {
        modes.saveModeOnDisk(mode)
        connectedGate.await()
      }
    }
  val onlineJournal =
    object : OnlineJournal by journals.of(AppMode.ONLINE) {
      override suspend fun dropCopy(): Boolean {
        dropGate.await()
        return journals.of(AppMode.ONLINE).dropCopy()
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

  private val told = mutableListOf<String>()
  private val heard = mutableMapOf<AppMode, Int>()

  /** All that the journals were told to do, without the changes: in its order, between two entries mode by mode. */
  fun told(): List<String> {
    ofModes.forEach { (mode, journal) ->
      told += journal.calls.drop(heard[mode] ?: 0)
      heard[mode] = journal.calls.size
    }
    return told.toList()
  }

  override fun enter(mode: AppMode) {
    entered += mode
    told()
    told += "enter $mode"
    onEnter(mode)
  }
}

/** One process: the part of `AppGraph` that the features need, over [fakes]. The real graph opens the data of the user. */
internal class TestFeaturesGraph(
  val fakes: AppFakes,
) {
  private val checkServer = CheckServerUseCase(fakes.serverCheck)
  private val connectServer = ConnectServerUseCase(fakes.onlineJournal, fakes.credentials, fakes.gatedModes)
  private var ids = 0
  private val newId = NewId { "id ${++ids}" }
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
      checkServer = checkServer,
      connectServer = connectServer,
      loadStoredOrConfiguredCredentials =
        LoadStoredOrConfiguredCredentialsUseCase(LoadCredentialsUseCase(fakes.credentials), localConfigProvider = { null }),
      saveAppMode = SaveAppModeUseCase(fakes.modes),
      oldDataHandler = ModeSelectionOldDataEffectHandler(fakes.oldOfflineData, FakeFileExporter(), fakes.clock),
    )
  private val onboardingRepository =
    OnboardingRepositoryImpl(fakes.onboardingStore, HabitPresetsDataSourceImpl(), fakes.journals)
  val onboardingDependencies =
    OnboardingDependencies(
      createFirstHabit = CreateFirstHabitUseCase(fakes.journals, newId, fakes.clock),
      createFirstCheckIn = CreateFirstCheckInUseCase(fakes.journals, newId),
      markOnboardingCompleted = MarkOnboardingCompletedUseCase(onboardingRepository),
      getHabitPresets = GetHabitPresetsUseCase(onboardingRepository),
    )
  private val shouldShowOnboarding = ShouldShowOnboardingUseCase(onboardingRepository)

  suspend fun shouldShowOnboarding(): Boolean {
    fakes.onboardingChecks++
    return shouldShowOnboarding.invoke()
  }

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
      checkServer = checkServer,
      connectServer = connectServer,
      switchAppMode = SwitchAppModeUseCase(fakes.modes),
      resetApp =
        ResetAppUseCase(
          appModeRepository = fakes.modes,
          offlineData = fakes.offlineData,
          forgetConnection = ForgetConnectionUseCase(fakes.onlineJournal, fakes.credentials),
          preferencesRepository = fakes.preferences,
          onboardingStore = fakes.onboardingStore,
        ),
      countUnsent = { fakes.onlineJournal.kept().unsent },
      saveLanguage = SaveLanguageUseCase(fakes.preferences, LocaleProvider()),
      saveTheme = SaveThemeUseCase(fakes.preferences),
      saveSyncDebounce = SaveSyncDebounceUseCase(fakes.preferences),
      exportService = ExportService(fakes.files, fakes.offlineData, fakes.clock),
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
