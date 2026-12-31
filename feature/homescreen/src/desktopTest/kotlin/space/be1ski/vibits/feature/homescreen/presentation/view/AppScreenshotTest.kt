@file:Suppress("LongMethod")

package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.logging.LogLevel
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.celebration.CelebrationAnimation
import space.be1ski.vibits.core.ui.celebration.CelebrationOverlay
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.core.ui.test.captureAllVariants
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.test.saveScreenshot
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.core.utils.logging.LogEntry
import space.be1ski.vibits.feature.changelog.domain.model.ChangelogEntry
import space.be1ski.vibits.feature.changelog.domain.test.FakeChangelogRepository
import space.be1ski.vibits.feature.changelog.domain.test.FakeInstallationSource
import space.be1ski.vibits.feature.changelog.domain.test.FakeLastSeenVersionStore
import space.be1ski.vibits.feature.changelog.domain.usecase.CheckForUpdateUseCase
import space.be1ski.vibits.feature.changelog.domain.usecase.GetChangelogUseCase
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateSuccessRateUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CountDailyPostsUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractDailyMemosUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.DeleteConfirmation
import space.be1ski.vibits.feature.habits.presentation.state.EditableHabit
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.memos.domain.model.ExportResult
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.PostFilter
import space.be1ski.vibits.feature.memos.domain.repository.ExportService
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import space.be1ski.vibits.feature.settings.presentation.view.SettingsTestTags
import space.be1ski.vibits.feature.sync.domain.model.DayMarks
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import kotlin.test.Test
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

private const val CELEBRATION_SCREENSHOT_PROGRESS = 0.25f
internal const val LOTTIE_LOAD_TIMEOUT_MS = 30_000L

@OptIn(ExperimentalTestApi::class)
class AppScreenshotTest {
  private val configDate = LocalDate(2024, 1, 1)
  private val configInstant = kotlin.time.Instant.fromEpochMilliseconds(1_704_067_200_000) // 2024-01-01T00:00:00Z
  private val timeZone = TimeZone.UTC
  private val today = LocalDate(2024, 12, 15)

  private val exerciseConfig = HabitConfig(tag = "#habits/exercise", label = "Exercise", color = HabitColor(0xFF4CAF50))
  private val waterConfig = HabitConfig(tag = "#habits/water", label = "Water", color = HabitColor(0xFF2196F3))
  private val readingConfig = HabitConfig(tag = "#habits/reading", label = "Reading", color = HabitColor(0xFFFF9800))
  private val meditationConfig = HabitConfig(tag = "#habits/meditation", label = "Meditation", color = HabitColor(0xFF9C27B0))
  private val walkingConfig = HabitConfig(tag = "#habits/walking", label = "Walking", color = HabitColor(0xFF00BCD4))
  private val learningConfig = HabitConfig(tag = "#habits/learning", label = "Learning", color = HabitColor(0xFFE91E63))
  private val noSugarConfig = HabitConfig(tag = "#habits/no_sugar", label = "No Sugar", color = HabitColor(0xFFF44336))
  private val earlySleepConfig = HabitConfig(tag = "#habits/early_sleep", label = "Early Sleep", color = HabitColor(0xFF607D8B))
  private val allHabits =
    listOf(
      waterConfig,
      meditationConfig,
      exerciseConfig,
      readingConfig,
      walkingConfig,
      learningConfig,
      noSugarConfig,
      earlySleepConfig,
    )

  private val fakeExportService =
    object : ExportService {
      override fun exportLogs() = ExportResult.Success("/fake")

      override fun exportMemos() = ExportResult.Success("/fake")
    }

  private val fakeGetChangelog = GetChangelogUseCase(FakeChangelogRepository(), FakeLastSeenVersionStore())

  private val demoMemos: List<Memo> by lazy { generateDemoMemos().sortedByDescending { it.createTime } }
  private val buildActivityData = BuildActivityDataUseCase(BuildDayDataUseCase())

  // region Demo data generation

  private fun generateDemoMemos(): List<Memo> {
    val memos = mutableListOf<Memo>()
    val rng = kotlin.random.Random(42)

    // Config memo
    val configContent =
      buildString {
        appendLine("#habits/config")
        appendLine()
        allHabits.forEach { h ->
          appendLine("${h.label} | ${h.tag} | #${h.color.argb.toString(16).takeLast(6).uppercase()}")
        }
      }
    memos.add(Memo(name = "memos/1", content = configContent, createTime = configInstant))

    // Daily tracking memos for ~11 months (Jan 2024 – Dec 2024)
    var id = 2
    var cursor = configDate
    while (cursor <= today) {
      val completedHabits =
        allHabits.filter { rng.nextFloat() < 0.5f }
      if (completedHabits.isNotEmpty()) {
        val dayStr = cursor.toString()
        val content =
          buildString {
            appendLine("#habits/daily $dayStr")
            appendLine()
            completedHabits.forEach { h -> appendLine(h.tag) }
          }
        val dayOffset = cursor.toEpochDays() - configDate.toEpochDays()
        memos.add(
          Memo(
            name = "memos/$id",
            content = content,
            createTime = configInstant + dayOffset.days + 8.hours,
          ),
        )
        id++
      }

      // Occasional regular posts
      if (rng.nextFloat() < 0.3f) {
        val content = "Day note for $cursor - ${listOf("Great day!", "Feeling productive", "Need more rest", "Good progress").random(rng)}"
        val dayOffset = cursor.toEpochDays() - configDate.toEpochDays()
        memos.add(
          Memo(
            name = "memos/$id",
            content = content,
            createTime = configInstant + dayOffset.days + 12.hours,
          ),
        )
        id++
      }

      cursor = LocalDate.fromEpochDays(cursor.toEpochDays() + 1)
    }
    return memos
  }

  private fun computeCache(
    memos: List<Memo>,
    range: ActivityRange,
    mode: ActivityMode,
    appMode: AppMode = AppMode.DEMO,
  ): Pair<ActivityCacheKey, CachedActivity> {
    val configTimeline = ExtractHabitsConfigUseCase(memos, timeZone)
    val dailyMemos = ExtractDailyMemosUseCase(memos)
    val weekData =
      buildActivityData.buildWeekData(
        configTimeline = if (mode == ActivityMode.HABITS) configTimeline else emptyList(),
        dailyMemos = dailyMemos,
        counts = CountDailyPostsUseCase(memos, timeZone),
        range = range,
        mode = mode,
        today = today,
      )
    val configStartDate = configTimeline.firstOrNull()?.date
    val successRate =
      if (mode == ActivityMode.HABITS && configTimeline.isNotEmpty()) {
        CalculateSuccessRateUseCase(weekData, range, today, configStartDate)
      } else {
        null
      }
    val key = ActivityCacheKey(range, mode, appMode)
    val cached = CachedActivity(weekData, configTimeline, successRate)
    return key to cached
  }

  // endregion

  // region Helpers

  private fun ComposeUiTest.setVibitsApp(
    appState: AppState,
    memosState: MemosState = MemosState(memos = demoMemos, initialDataLoaded = true),
    habitsState: HabitsState = HabitsState(),
    settingsState: SettingsState = SettingsState(),
    darkTheme: Boolean = false,
    wideLayout: Boolean = true,
    currentVersion: String = "dev",
    getChangelog: GetChangelogUseCase = fakeGetChangelog,
    checkForUpdate: CheckForUpdateUseCase? = null,
    testLogs: List<LogEntry>? = null,
  ) {
    val features =
      AppFeatures(
        app = RecordingFeature(appState),
        memos = RecordingFeature(memosState),
        habits = RecordingFeature(habitsState),
        settings = RecordingFeature(settingsState),
        loadPreferences = LoadPreferencesUseCase(FakePreferencesRepository()),
      )
    setContent {
      VibitsTheme(darkTheme = darkTheme, wideLayout = wideLayout) {
        VibitsApp(
          features = features,
          config =
            AppContentConfig(
              exportService = fakeExportService,
              currentVersion = currentVersion,
              getChangelog = getChangelog,
              checkForUpdate = checkForUpdate,
              appUpdater = null,
            ),
          testLogs = testLogs,
          clock = { today },
          today = today,
        )
      }
    }
  }

  private fun ComposeUiTest.captureApp(
    name: String,
    appState: AppState,
    memosState: MemosState = MemosState(memos = demoMemos, initialDataLoaded = true),
    habitsState: HabitsState = HabitsState(),
    settingsState: SettingsState = SettingsState(),
    wideLayout: Boolean = true,
    hero: Boolean = false,
    currentVersion: String = "dev",
    getChangelog: GetChangelogUseCase = fakeGetChangelog,
    checkForUpdate: CheckForUpdateUseCase? = null,
    testLogs: List<LogEntry>? = null,
  ) {
    val platform = if (wideLayout) "wide" else "compact"
    setVibitsApp(
      appState,
      memosState,
      habitsState,
      settingsState,
      darkTheme = false,
      wideLayout = wideLayout,
      currentVersion = currentVersion,
      getChangelog = getChangelog,
      checkForUpdate = checkForUpdate,
      testLogs = testLogs,
    )
    saveScreenshot("${platform}_light_$name", hero = hero)
    setVibitsApp(
      appState,
      memosState,
      habitsState,
      settingsState,
      darkTheme = true,
      wideLayout = wideLayout,
      currentVersion = currentVersion,
      getChangelog = getChangelog,
      checkForUpdate = checkForUpdate,
      testLogs = testLogs,
    )
    saveScreenshot("${platform}_dark_$name", hero = hero)
  }

  private fun captureAppAllVariants(
    name: String,
    appState: AppState,
    memosState: MemosState = MemosState(memos = demoMemos, initialDataLoaded = true),
    habitsState: HabitsState = HabitsState(),
    settingsState: SettingsState = SettingsState(),
    hero: Boolean = false,
    currentVersion: String = "dev",
    getChangelog: GetChangelogUseCase = fakeGetChangelog,
    testLogs: List<LogEntry>? = null,
  ) {
    runWideUiTest {
      captureApp(
        name,
        appState,
        memosState,
        habitsState,
        settingsState,
        hero = hero,
        currentVersion = currentVersion,
        getChangelog = getChangelog,
        testLogs = testLogs,
      )
    }
    runCompactUiTest {
      captureApp(
        name,
        appState,
        memosState,
        habitsState,
        settingsState,
        wideLayout = false,
        hero = hero,
        currentVersion = currentVersion,
        getChangelog = getChangelog,
        testLogs = testLogs,
      )
    }
  }

  private fun habitsAppState(
    tab: TimeRangeTab = TimeRangeTab.WEEKS,
    periodStartDate: LocalDate = LocalDate(2024, 12, 9),
  ) = AppState(
    appMode = AppMode.DEMO,
    selectedScreen = Screen.HABITS,
    habitsTimeRangeTab = tab,
    periodStartDate = periodStartDate,
  )

  private fun postsAppState(
    tab: TimeRangeTab = TimeRangeTab.WEEKS,
    periodStartDate: LocalDate = LocalDate(2024, 12, 9),
  ) = AppState(
    appMode = AppMode.DEMO,
    selectedScreen = Screen.STATS,
    postsTimeRangeTab = tab,
    periodStartDate = periodStartDate,
  )

  private val refusedText =
    SyncOperation(
      id = "op-text",
      type = SyncOperationType.CREATE,
      memoName = "memos/local",
      content = "A long line of a note that is over the limit of the server.\n".repeat(150),
      status = SyncOperationStatus.TOO_LONG,
    )
  private val refusedDelete =
    SyncOperation(
      id = "op-delete",
      type = SyncOperationType.DELETE,
      memoName = "memos/deleted",
      baseContent = "Notes from the meeting",
      status = SyncOperationStatus.FAILED,
    )
  private val refusedMarks =
    SyncOperation(
      id = "op-marks",
      type = SyncOperationType.MARKS,
      memoName = "memos/day",
      content = DayMarks(LocalDate(2024, 12, 14), mapOf("#habits/water" to true)).toContent(),
      status = SyncOperationStatus.TOO_LONG,
    )

  private fun onlineFeedAppState() = feedAppState().copy(appMode = AppMode.ONLINE)

  private fun feedAppState() =
    AppState(
      appMode = AppMode.DEMO,
      selectedScreen = Screen.FEED,
      periodStartDate = LocalDate(2024, 12, 9),
    )

  private fun habitsStateWithCache(
    range: ActivityRange,
    mode: ActivityMode = ActivityMode.HABITS,
    extraCache: Map<ActivityCacheKey, CachedActivity> = emptyMap(),
  ): HabitsState {
    val (key, cached) = computeCache(demoMemos, range, mode)
    return HabitsState(activityDataCache = extraCache + (key to cached))
  }

  // endregion

  // region Loading

  @Test
  fun `when app is loading then captures loading screen`() {
    val features =
      AppFeatures(
        app = RecordingFeature(AppState(appMode = AppMode.DEMO, periodStartDate = today)),
        memos = RecordingFeature(MemosState(initialDataLoaded = false)),
        habits = RecordingFeature(HabitsState()),
        settings = RecordingFeature(SettingsState()),
        loadPreferences = LoadPreferencesUseCase(FakePreferencesRepository()),
      )
    captureAllVariants(
      "app_loading",
      assertions = { onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertIsDisplayed() },
    ) {
      AppContent(
        appMode = AppMode.DEMO,
        showOnboarding = false,
        justFinishedOnboarding = false,
        featuresState =
          FeaturesState(
            modeSelection = RecordingFeature(ModeSelectionState()),
            onboarding = RecordingFeature(OnboardingState()),
            app = features,
            isCatchingUp = remember { mutableStateOf(false) },
          ),
        config =
          AppContentConfig(
            exportService = fakeExportService,
            currentVersion = "dev",
            getChangelog = fakeGetChangelog,
            checkForUpdate = null,
            appUpdater = null,
          ),
        callbacks =
          AppContentCallbacks(
            onHomeScreenShown = {},
            onResetApp = {},
            onThemeChanged = {},
            onLanguageChanged = {},
          ),
      )
    }
  }

  @Test
  fun `when the first load failed then captures the failure screen`() =
    captureFirstLoadFailure("app_first_load_failure", SettingsState(), AppShellTestTags.FIRST_LOAD_FAILURE)

  @Test
  fun `when settings open over the failed first load then captures the settings dialog`() =
    captureFirstLoadFailure(
      "app_first_load_failure_settings",
      SettingsState(isOpen = true, appMode = AppMode.ONLINE, editBaseUrl = "https://memos.example.com", editToken = "token"),
      SettingsTestTags.SETTINGS_DIALOG,
    )

  private fun captureFirstLoadFailure(
    name: String,
    settingsState: SettingsState,
    displayedTag: String,
  ) {
    val features =
      AppFeatures(
        app = RecordingFeature(AppState(appMode = AppMode.ONLINE, periodStartDate = today)),
        memos = RecordingFeature(MemosState(serverFailure = ServerFailure(503, ServerFailure.Retry.LOAD))),
        habits = RecordingFeature(HabitsState()),
        settings = RecordingFeature(settingsState),
        loadPreferences = LoadPreferencesUseCase(FakePreferencesRepository()),
      )
    captureAllVariants(
      name,
      assertions = { onNodeWithTag(displayedTag).assertIsDisplayed() },
    ) {
      AppContentForTest(AppMode.ONLINE, features)
    }
  }

  // endregion

  // region Habits stats

  @Test
  fun `when habits week view then captures week habits`() {
    val periodStart = LocalDate(2024, 12, 9)
    val range = ActivityRange.Week(periodStart)
    val appState = habitsAppState(tab = TimeRangeTab.WEEKS, periodStartDate = periodStart)
    val habitsState = habitsStateWithCache(range)
    captureAppAllVariants(name = "app_habits_week", appState = appState, habitsState = habitsState, hero = true)
  }

  @Test
  fun `when habits month view then captures month habits`() {
    val periodStart = LocalDate(2024, 11, 1)
    val range = ActivityRange.Month(2024, Month.NOVEMBER)
    val appState = habitsAppState(tab = TimeRangeTab.MONTHS, periodStartDate = periodStart)
    val habitsState = habitsStateWithCache(range)
    captureAppAllVariants(name = "app_habits_month", appState = appState, habitsState = habitsState, hero = true)
  }

  @Test
  fun `when habits quarter view then captures quarter habits`() {
    val periodStart = LocalDate(2024, 10, 1)
    val range = ActivityRange.Quarter(2024, 4)
    val appState = habitsAppState(tab = TimeRangeTab.QUARTERS, periodStartDate = periodStart)
    val habitsState = habitsStateWithCache(range)
    captureAppAllVariants(name = "app_habits_quarter", appState = appState, habitsState = habitsState, hero = true)
  }

  @Test
  fun `when habits year view then captures year habits`() {
    val periodStart = LocalDate(2024, 6, 15)
    val range = ActivityRange.Year(2024)
    val appState = habitsAppState(tab = TimeRangeTab.YEARS, periodStartDate = periodStart)
    val habitsState = habitsStateWithCache(range)
    captureAppAllVariants(name = "app_habits_year", appState = appState, habitsState = habitsState, hero = true)
  }

  @Test
  fun `when period loading then captures loading period`() =
    captureAppAllVariants(
      name = "app_habits_loading_period",
      appState = habitsAppState(),
      habitsState = HabitsState(isInitialLoading = true),
    )

  @Test
  fun `when refreshing over data then captures refreshing`() {
    val (key, cached) = computeCache(demoMemos, ActivityRange.Week(LocalDate(2024, 12, 9)), ActivityMode.HABITS, AppMode.ONLINE)
    captureAppAllVariants(
      name = "app_habits_refreshing",
      appState = habitsAppState().copy(appMode = AppMode.ONLINE),
      memosState = MemosState(memos = demoMemos, initialDataLoaded = true, remoteLoadsInFlight = 1),
      habitsState = HabitsState(activityDataCache = mapOf(key to cached)),
    )
  }

  @Test
  fun `when a server load failed over data then captures the failure line`() {
    val (key, cached) = computeCache(demoMemos, ActivityRange.Week(LocalDate(2024, 12, 9)), ActivityMode.HABITS, AppMode.ONLINE)
    captureAppAllVariants(
      name = "app_habits_server_failure",
      appState = habitsAppState().copy(appMode = AppMode.ONLINE),
      memosState = MemosState(memos = demoMemos, initialDataLoaded = true, serverFailure = ServerFailure(503, ServerFailure.Retry.LOAD)),
      habitsState = HabitsState(activityDataCache = mapOf(key to cached)),
    )
  }

  // endregion

  // region Posts stats

  @Test
  fun `when posts week view then captures week posts`() {
    val periodStart = LocalDate(2024, 12, 9)
    val range = ActivityRange.Week(periodStart)
    val appState = postsAppState(tab = TimeRangeTab.WEEKS, periodStartDate = periodStart)
    val habitsState = habitsStateWithCache(range, mode = ActivityMode.POSTS)
    captureAppAllVariants(name = "app_memos_week", appState = appState, habitsState = habitsState, hero = true)
  }

  @Test
  fun `when posts week view expanded then captures week posts with memos`() {
    val periodStart = LocalDate(2024, 12, 9)
    val range = ActivityRange.Week(periodStart)
    val appState = postsAppState(tab = TimeRangeTab.WEEKS, periodStartDate = periodStart).copy(postsListExpanded = true)
    val habitsState = habitsStateWithCache(range, mode = ActivityMode.POSTS)
    captureAppAllVariants(name = "app_memos_week_expanded", appState = appState, habitsState = habitsState, hero = true)
  }

  @Test
  fun `when posts month view then captures month posts`() {
    val periodStart = LocalDate(2024, 11, 1)
    val range = ActivityRange.Month(2024, Month.NOVEMBER)
    val appState = postsAppState(tab = TimeRangeTab.MONTHS, periodStartDate = periodStart)
    val habitsState = habitsStateWithCache(range, mode = ActivityMode.POSTS)
    captureAppAllVariants(name = "app_memos_month", appState = appState, habitsState = habitsState, hero = true)
  }

  @Test
  fun `when posts year view then captures year posts`() {
    val periodStart = LocalDate(2024, 1, 1)
    val range = ActivityRange.Year(2024)
    val appState = postsAppState(tab = TimeRangeTab.YEARS, periodStartDate = periodStart)
    val habitsState = habitsStateWithCache(range, mode = ActivityMode.POSTS)
    captureAppAllVariants(name = "app_memos_year", appState = appState, habitsState = habitsState, hero = true)
  }

  // endregion

  // region Feed

  @Test
  fun `when feed has data then captures feed screen`() = captureAppAllVariants(name = "app_feed", appState = feedAppState(), hero = true)

  @Test
  fun `when feed tracking filter then captures tracking feed`() =
    captureAppAllVariants(
      name = "app_feed_tracking",
      appState = feedAppState(),
      memosState = MemosState(memos = demoMemos, initialDataLoaded = true, activePostFilter = PostFilter.HABIT_TRACKING),
      hero = true,
    )

  @Test
  fun `when feed is empty then captures empty feed`() =
    captureAppAllVariants(
      name = "app_feed_empty",
      appState = feedAppState(),
      memosState = MemosState(memos = emptyList(), initialDataLoaded = true),
    )

  // endregion

  // region Settings dialogs

  private fun captureSettingsVariants(
    name: String,
    settingsState: SettingsState,
    hero: Boolean = false,
    testLogs: List<LogEntry>? = null,
  ) {
    runWideUiTest {
      captureApp(
        name,
        appState = habitsAppState(),
        settingsState = settingsState,
        hero = hero,
        testLogs = testLogs,
      )
    }
    runCompactUiTest {
      captureApp(
        name,
        appState = habitsAppState(),
        settingsState = settingsState,
        wideLayout = false,
        hero = hero,
        testLogs = testLogs,
      )
    }
  }

  @Test
  fun `when settings open in online mode then captures online settings`() =
    captureSettingsVariants(
      name = "app_settings_online",
      hero = true,
      settingsState =
        SettingsState(
          isOpen = true,
          appMode = AppMode.ONLINE,
          editBaseUrl = "https://memos.example.com",
          editToken = "test-token-123",
        ),
    )

  @Test
  fun `when settings open on a phone in Russian then captures online settings`() =
    withLocale("ru") {
      runDesktopComposeUiTest(width = 448, height = 997) {
        captureApp(
          name = "app_settings_phone",
          appState = habitsAppState(),
          settingsState = SettingsState(isOpen = true, appMode = AppMode.ONLINE, appDetails = androidAppDetails),
          wideLayout = false,
        )
      }
    }

  @Test
  fun `when settings open in demo mode then captures demo settings`() =
    captureSettingsVariants(
      name = "app_settings_demo",
      settingsState = SettingsState(isOpen = true, appMode = AppMode.DEMO),
    )

  @Test
  fun `when logs dialog open then captures logs`() =
    captureSettingsVariants(
      name = "app_settings_logs",
      settingsState = SettingsState(isOpen = true, appMode = AppMode.DEMO, showLogsDialog = true),
      testLogs =
        listOf(
          LogEntry(LocalDateTime(2024, 1, 1, 10, 0, 0), LogLevel.INFO, "App", "Application started"),
          LogEntry(LocalDateTime(2024, 1, 1, 10, 0, 1), LogLevel.INFO, "Sync", "Syncing memos..."),
          LogEntry(LocalDateTime(2024, 1, 1, 10, 0, 2), LogLevel.DEBUG, "Network", "GET /api/memos 200 OK"),
          LogEntry(LocalDateTime(2024, 1, 1, 10, 0, 3), LogLevel.WARN, "Cache", "Cache miss for key: habits"),
          LogEntry(LocalDateTime(2024, 1, 1, 10, 0, 4), LogLevel.INFO, "Sync", "Sync complete: 42 memos"),
        ),
    )

  @Test
  fun `when reset confirmation open then captures reset dialog`() =
    captureSettingsVariants(
      name = "app_settings_reset",
      settingsState =
        SettingsState(isOpen = true, appMode = AppMode.DEMO, showResetConfirmation = true, hasUnsentChanges = false),
    )

  @Test
  fun `when reset confirmation open with unsent changes then captures the warning`() =
    captureSettingsVariants(
      name = "app_settings_reset_unsent_changes",
      settingsState =
        SettingsState(isOpen = true, appMode = AppMode.ONLINE, showResetConfirmation = true, hasUnsentChanges = true),
    )

  @Test
  fun `when resetting failed then captures the reset error`() =
    captureSettingsVariants(
      name = "app_settings_reset_failed",
      settingsState = SettingsState(isOpen = true, appMode = AppMode.OFFLINE, resetFailed = true),
    )

  @Test
  fun `when connecting would lose unsent changes then captures the question`() =
    captureSettingsVariants(
      name = "app_settings_discard_question",
      settingsState = editedConnection.copy(showDiscardQuestion = true),
    )

  @Test
  fun `when connecting failed then captures the save error`() =
    captureSettingsVariants(
      name = "app_settings_save_failed",
      settingsState = editedConnection.copy(validationError = CredentialValidationError.SAVE_FAILED),
    )

  @Test
  fun `when the platform refuses an http address then captures the error`() =
    captureSettingsVariants(
      name = "app_settings_https_required",
      settingsState =
        editedConnection.copy(
          editBaseUrl = "http://memos.example.com",
          validationError = CredentialValidationError.HTTPS_REQUIRED,
        ),
    )

  private val editedConnection =
    SettingsState(
      isOpen = true,
      appMode = AppMode.ONLINE,
      editBaseUrl = "https://memos.example.com",
      editToken = "test-token-123",
    )

  // endregion

  // region Habit dialogs

  @Test
  fun `when habit editor open then captures editor dialog`() {
    val editorDay =
      ContributionDay(
        date = today,
        count = 1,
        totalHabits = 4,
        completionRatio = 0.25f,
        habitStatuses =
          listOf(
            HabitStatus(tag = "#habits/exercise", label = "Exercise", done = true),
            HabitStatus(tag = "#habits/water", label = "Water", done = false),
            HabitStatus(tag = "#habits/reading", label = "Reading", done = false),
            HabitStatus(tag = "#habits/meditation", label = "Meditation", done = false),
          ),
        dailyMemos = emptyList(),
        inRange = true,
      )
    val range = ActivityRange.Week(LocalDate(2024, 12, 9))
    captureAppAllVariants(
      name = "app_habit_editor",
      appState = habitsAppState(),
      hero = true,
      habitsState =
        habitsStateWithCache(range).copy(
          editorDay = editorDay,
          editorConfig = allHabits,
          editorSelections =
            mapOf(
              "#habits/exercise" to true,
              "#habits/water" to false,
              "#habits/reading" to false,
              "#habits/meditation" to false,
            ),
        ),
    )
  }

  @Test
  fun `when config dialog open then captures habits config`() {
    val range = ActivityRange.Week(LocalDate(2024, 12, 9))
    captureAppAllVariants(
      name = "app_habits_config",
      appState = habitsAppState(),
      habitsState =
        habitsStateWithCache(range).copy(
          showConfigDialog = true,
          editingHabits =
            allHabits.mapIndexed { i, h ->
              EditableHabit(id = "$i", tag = h.tag, label = h.label, color = h.color)
            },
        ),
    )
  }

  @Test
  fun `when delete confirm shown then captures delete dialog`() {
    val testDay =
      ContributionDay(
        date = today,
        count = 2,
        totalHabits = 4,
        completionRatio = 0.5f,
        habitStatuses =
          listOf(
            HabitStatus(tag = "#habits/exercise", label = "Exercise", done = true),
            HabitStatus(tag = "#habits/water", label = "Water", done = true),
            HabitStatus(tag = "#habits/reading", label = "Reading", done = false),
            HabitStatus(tag = "#habits/meditation", label = "Meditation", done = false),
          ),
        dailyMemos = emptyList(),
        inRange = true,
      )
    val range = ActivityRange.Week(LocalDate(2024, 12, 9))
    captureAppAllVariants(
      name = "app_habits_delete",
      appState = habitsAppState(),
      habitsState =
        habitsStateWithCache(range).copy(
          deleteConfirmation = DeleteConfirmation.DELETE_REQUESTED,
          editorDay = testDay,
        ),
    )
  }

  @Test
  fun `when single toggle shown then captures toggle dialog`() {
    val testDay =
      ContributionDay(
        date = today,
        count = 1,
        totalHabits = 4,
        completionRatio = 0.25f,
        habitStatuses =
          listOf(
            HabitStatus(tag = "#habits/exercise", label = "Exercise", done = true),
            HabitStatus(tag = "#habits/water", label = "Water", done = false),
            HabitStatus(tag = "#habits/reading", label = "Reading", done = false),
            HabitStatus(tag = "#habits/meditation", label = "Meditation", done = false),
          ),
        dailyMemos = emptyList(),
        inRange = true,
      )
    val range = ActivityRange.Week(LocalDate(2024, 12, 9))
    captureAppAllVariants(
      name = "app_habits_toggle",
      appState = habitsAppState(),
      habitsState =
        habitsStateWithCache(range).copy(
          singleToggleDay = testDay,
          singleToggleHabitTag = "#habits/water",
          singleToggleHabitLabel = "Water",
          singleToggleConfig = allHabits,
        ),
    )
  }

  // endregion

  // region Feed dialogs

  @Test
  fun `when edit config warning shown then captures warning dialog`() =
    captureAppAllVariants(
      name = "app_feed_edit_warning",
      appState = feedAppState(),
      habitsState = HabitsState(showEditConfigWarning = true),
    )

  @Test
  fun `when changelog dialog shown then captures changelog`() {
    val entries =
      listOf(
        ChangelogEntry(
          version = "1.2.0",
          title = "Release 1.2.0",
          body = "## Highlights\n* **Changelog dialog** on app upgrade\n* Improved sync reliability\n* Fixed habit streak calculation",
          date = "2026-03-01",
        ),
        ChangelogEntry(
          version = "1.1.0",
          title = "Release 1.1.0",
          body = "## Changes\n* Desktop sidebar layout\n* Dark mode improvements\n* Bug fixes",
          date = "2026-02-15",
        ),
      )

    fun freshChangelog() =
      GetChangelogUseCase(
        FakeChangelogRepository().apply { releasesResult = Result.success(entries) },
        FakeLastSeenVersionStore("1.0.0"),
      )
    val appState = habitsAppState()
    runWideUiTest {
      setVibitsApp(appState, currentVersion = "1.2.0", getChangelog = freshChangelog())
      saveScreenshot("wide_light_app_changelog")
      setVibitsApp(appState, darkTheme = true, currentVersion = "1.2.0", getChangelog = freshChangelog())
      saveScreenshot("wide_dark_app_changelog")
    }
    runCompactUiTest {
      setVibitsApp(appState, wideLayout = false, currentVersion = "1.2.0", getChangelog = freshChangelog())
      saveScreenshot("compact_light_app_changelog")
      setVibitsApp(appState, darkTheme = true, wideLayout = false, currentVersion = "1.2.0", getChangelog = freshChangelog())
      saveScreenshot("compact_dark_app_changelog")
    }
  }

  @Test
  fun `when changes are refused then captures the line under a failure line and alone`() {
    val refused = SyncStatus(refused = listOf(refusedText, refusedDelete))
    val memosState = MemosState(memos = demoMemos, initialDataLoaded = true, syncStatus = refused)
    captureAppAllVariants(name = "app_refused_line_too_long", appState = onlineFeedAppState(), memosState = memosState)
    captureAppAllVariants(
      name = "app_refused_line_under_failure",
      appState = onlineFeedAppState(),
      memosState =
        memosState.copy(
          syncStatus = SyncStatus(refused = listOf(refusedDelete)),
          serverFailure = ServerFailure(503, ServerFailure.Retry.LOAD),
        ),
    )
  }

  @Test
  fun `when refused changes are shown then captures a text over the limit, a delete and marks, also in a language with long words`() {
    val refused = listOf(refusedMarks, refusedDelete, refusedText)
    val memosState =
      MemosState(memos = demoMemos, initialDataLoaded = true, syncStatus = SyncStatus(refused = refused), openRefusals = refused)
    captureAppAllVariants(name = "app_refused_dialog", appState = onlineFeedAppState(), memosState = memosState)
    withLocale("tg") {
      captureAppAllVariants(name = "app_refused_dialog_tajik", appState = onlineFeedAppState(), memosState = memosState)
    }
  }

  @Test
  fun `when only leftovers are refused then captures the dialog without Send again`() {
    val leftoverEdit =
      refusedText.copy(
        type = SyncOperationType.UPDATE,
        content = "Buy milk and bread",
        status = SyncOperationStatus.FAILED,
      )
    val refused = listOf(leftoverEdit, refusedDelete.copy(baseContent = null))
    captureAppAllVariants(
      name = "app_refused_dialog_leftovers",
      appState = onlineFeedAppState(),
      memosState =
        MemosState(memos = demoMemos, initialDataLoaded = true, syncStatus = SyncStatus(refused = refused), openRefusals = refused),
    )
  }

  @Test
  fun `when sync conflict dialog shown then captures conflict dialog`() =
    captureAppAllVariants(
      name = "app_sync_conflict",
      appState = feedAppState(),
      memosState =
        MemosState(
          memos = demoMemos,
          initialDataLoaded = true,
          showConflictDialog = true,
          syncConflicts =
            listOf(
              SyncConflict(
                operation =
                  SyncOperation(
                    id = "op1",
                    type = SyncOperationType.UPDATE,
                    memoName = demoMemos.first().name,
                  ),
                operationIds = setOf("op1"),
                localMemo = demoMemos.first(),
                serverMemo = demoMemos.first(),
              ),
            ),
        ),
    )

  @Test
  fun `when creating a memo failed then captures create dialog with text and error`() =
    captureAppAllVariants(
      name = "app_create_memo_failed",
      appState = feedAppState(),
      memosState =
        MemosState(
          memos = demoMemos,
          initialDataLoaded = true,
          showCreateDialog = true,
          createDialogContent = "Buy milk on the way home",
          createDialogFailed = true,
        ),
    )

  // endregion

  // region Celebration

  @Test
  fun `when all habits completed then captures confetti celebration`() {
    val periodStart = LocalDate(2024, 12, 9)
    val range = ActivityRange.Week(periodStart)
    val appState = habitsAppState(tab = TimeRangeTab.WEEKS, periodStartDate = periodStart)
    val habitsState = habitsStateWithCache(range)
    runWideUiTest {
      captureCelebration("wide", appState, habitsState)
    }
    runCompactUiTest {
      captureCelebration("compact", appState, habitsState, wideLayout = false)
    }
  }

  @Suppress("BlockingMethodInNonBlockingContext")
  private fun ComposeUiTest.captureCelebration(
    platform: String,
    appState: AppState,
    habitsState: HabitsState,
    wideLayout: Boolean = true,
  ) {
    for (darkTheme in listOf(false, true)) {
      val theme = if (darkTheme) "dark" else "light"
      var animation by mutableStateOf<CelebrationAnimation?>(null)
      val features =
        AppFeatures(
          app = RecordingFeature(appState),
          memos = RecordingFeature(MemosState(memos = demoMemos, initialDataLoaded = true)),
          habits = RecordingFeature(habitsState),
          settings = RecordingFeature(SettingsState()),
          loadPreferences = LoadPreferencesUseCase(FakePreferencesRepository()),
        )
      setContent {
        VibitsTheme(darkTheme = darkTheme, wideLayout = wideLayout) {
          VibitsApp(
            features = features,
            config =
              AppContentConfig(
                exportService = fakeExportService,
                currentVersion = "dev",
                getChangelog = fakeGetChangelog,
                checkForUpdate = null,
                appUpdater = null,
              ),
            clock = { today },
            today = today,
          )
          CelebrationOverlay(
            animation = animation,
            onFinished = {},
            frozenProgress = CELEBRATION_SCREENSHOT_PROGRESS,
          )
        }
      }
      waitForIdle()
      val withoutConfetti = capturePixels()
      animation = CelebrationAnimation.Confetti
      waitUntil(timeoutMillis = LOTTIE_LOAD_TIMEOUT_MS) { !capturePixels().contentEquals(withoutConfetti) }
      saveScreenshot("${platform}_${theme}_app_celebration_confetti")
    }
  }

  private fun ComposeUiTest.capturePixels(): IntArray = onRoot().captureToImage().toPixelMap().buffer

  // endregion

  // region Update pill

  @Test
  fun `when update available then captures update pill`() {
    val fakeCheckForUpdate =
      CheckForUpdateUseCase(
        FakeChangelogRepository().apply {
          releasesResult =
            Result.success(
              listOf(ChangelogEntry("2.0.0", "Major Update", "New features", "2026-03-01", hasDmgAsset = true)),
            )
        },
        FakeInstallationSource(homebrew = true),
      )
    runWideUiTest {
      captureApp(
        "app_update_pill",
        appState = habitsAppState(),
        currentVersion = "1.0.0",
        checkForUpdate = fakeCheckForUpdate,
      )
    }
  }

  // endregion
}
