package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.changelog.domain.test.FakeChangelogRepository
import space.be1ski.vibits.feature.changelog.domain.test.FakeLastSeenVersionStore
import space.be1ski.vibits.feature.changelog.domain.usecase.GetChangelogUseCase
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateActivityDataUseCase
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.activityRangeForAppState
import space.be1ski.vibits.feature.memos.domain.model.ExportResult
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.ExportService
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import java.util.Locale
import kotlin.test.assertEquals

inline fun <T> withEnglishLocale(block: () -> T): T = withLocale("en", block)

inline fun <T> withLocale(
  languageTag: String,
  block: () -> T,
): T {
  val previous = Locale.getDefault()
  Locale.setDefault(Locale.forLanguageTag(languageTag))
  try {
    return block()
  } finally {
    Locale.setDefault(previous)
  }
}

@OptIn(ExperimentalTestApi::class)
fun inBothLayouts(block: ComposeUiTest.(wideLayout: Boolean) -> Unit) {
  withEnglishLocale {
    runWideUiTest { block(true) }
    runCompactUiTest { block(false) }
  }
}

fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
  val results = mutableListOf<TextLayoutResult>()
  assertEquals(true, fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results))
  return results.single()
}

fun testFeatures(
  appState: AppState,
  memosState: MemosState,
  habitsState: HabitsState,
  settingsState: SettingsState = SettingsState(),
): AppFeatures =
  AppFeatures(
    app = RecordingFeature(appState),
    memos = RecordingFeature(memosState),
    habits = RecordingFeature(habitsState),
    settings = RecordingFeature(settingsState),
    loadPreferences = LoadPreferencesUseCase(FakePreferencesRepository()),
  )

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.setVibitsAppForTest(
  features: AppFeatures,
  today: () -> LocalDate,
  clock: () -> LocalDate,
  wideLayout: Boolean,
) {
  setContent { VibitsAppForTest(features, today(), clock, wideLayout) }
}

/** Opens the period of [tab] around [periodStartDate] with its statistics already calculated from [memos]. */
@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.startStatistics(
  memos: List<Memo>,
  today: LocalDate,
  tab: TimeRangeTab,
  periodStartDate: LocalDate,
  screen: Screen,
  wideLayout: Boolean,
  density: Density,
) {
  val appState =
    AppState(
      appMode = AppMode.DEMO,
      selectedScreen = screen,
      habitsTimeRangeTab = tab,
      postsTimeRangeTab = tab,
      periodStartDate = periodStartDate,
    )
  val range = activityRangeForAppState(appState, today)
  val calculate = CalculateActivityDataUseCase(BuildActivityDataUseCase(BuildDayDataUseCase()))(memos, today)
  val cache = ActivityMode.entries.associate { mode -> ActivityCacheKey(range, mode, AppMode.DEMO) to calculate(range, mode) }
  val features = testFeatures(appState, MemosState(memos = memos, initialDataLoaded = true), HabitsState(activityDataCache = cache))
  setContent {
    CompositionLocalProvider(LocalDensity provides density) {
      VibitsAppForTest(features, today = today, clock = { today }, wideLayout = wideLayout)
    }
  }
  waitForIdle()
}

@Composable
fun VibitsAppForTest(
  features: AppFeatures,
  today: LocalDate,
  clock: () -> LocalDate,
  wideLayout: Boolean,
) {
  VibitsTheme(wideLayout = wideLayout) {
    val config = remember { testConfig() }
    VibitsApp(features = features, config = config, clock = clock, today = today)
  }
}

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.setAppContentForTest(
  appMode: AppMode,
  features: AppFeatures,
  wideLayout: Boolean,
) {
  setContent { VibitsTheme(wideLayout = wideLayout) { AppContentForTest(appMode, features) } }
}

@Composable
fun AppContentForTest(
  appMode: AppMode,
  features: AppFeatures,
  justFinishedOnboarding: Boolean = false,
  onHomeScreenShown: () -> Unit = {},
) {
  val config = remember { testConfig() }
  AppContent(
    appMode = appMode,
    showOnboarding = false,
    justFinishedOnboarding = justFinishedOnboarding,
    featuresState =
      FeaturesState(
        modeSelection = RecordingFeature(ModeSelectionState()),
        onboarding = RecordingFeature(OnboardingState()),
        app = features,
        isCatchingUp = remember { mutableStateOf(false) },
      ),
    config = config,
    callbacks =
      AppContentCallbacks(
        onHomeScreenShown = onHomeScreenShown,
        onResetApp = {},
        onThemeChanged = {},
        onLanguageChanged = {},
      ),
  )
}

/** A test stops the app by moving [lifecycle] to `CREATED`. */
internal class ResumedLifecycleOwner : LifecycleOwner {
  override val lifecycle: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)

  init {
    lifecycle.currentState = Lifecycle.State.RESUMED
  }
}

internal fun testConfig() =
  AppContentConfig(
    exportService =
      object : ExportService {
        override fun exportLogs() = ExportResult.Success("/fake")

        override fun exportMemos() = ExportResult.Success("/fake")
      },
    currentVersion = "dev",
    getChangelog = GetChangelogUseCase(FakeChangelogRepository(), FakeLastSeenVersionStore()),
    checkForUpdate = null,
    appUpdater = null,
  )
