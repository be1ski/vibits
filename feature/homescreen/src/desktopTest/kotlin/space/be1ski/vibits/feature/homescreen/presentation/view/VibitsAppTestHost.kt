package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.changelog.domain.test.FakeChangelogRepository
import space.be1ski.vibits.feature.changelog.domain.test.FakeLastSeenVersionStore
import space.be1ski.vibits.feature.changelog.domain.usecase.GetChangelogUseCase
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.memos.domain.model.ExportResult
import space.be1ski.vibits.feature.memos.domain.repository.ExportService
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingEffect
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingState
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import java.util.Locale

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
  onboarding: Feature<OnboardingAction, OnboardingState, OnboardingEffect.Command, OnboardingEffect.Notification> =
    remember { RecordingFeature(OnboardingState()) },
  startWithOnboarding: Boolean = false,
  modeSelection: Feature<ModeSelectionAction, ModeSelectionState, ModeSelectionEffect.Command, ModeSelectionEffect.Notification> =
    remember { RecordingFeature(ModeSelectionState()) },
  justFinishedOnboarding: Boolean = false,
  onHomeScreenShown: () -> Unit = {},
) {
  val config = remember { testConfig() }
  var showOnboarding by remember { mutableStateOf(startWithOnboarding) }
  ObserveOnboardingNotifications(onboarding, features) { showOnboarding = false }
  AppContent(
    appMode = appMode,
    showOnboarding = showOnboarding,
    justFinishedOnboarding = justFinishedOnboarding,
    featuresState =
      FeaturesState(
        modeSelection = modeSelection,
        onboarding = onboarding,
        app = features,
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
