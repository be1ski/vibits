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
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.atStartOfDayIn
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.app.AppDetails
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
import space.be1ski.vibits.feature.homescreen.presentation.noon
import space.be1ski.vibits.feature.homescreen.presentation.testOwners
import space.be1ski.vibits.feature.journal.domain.Journal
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val ROUNDING_PX = 0.1f

internal val LANGUAGES =
  listOf(
    "ar",
    "az",
    "be",
    "de",
    "en",
    "es",
    "fr",
    "hi",
    "ja",
    "ka",
    "kk",
    "ky",
    "pt",
    "ro",
    "ru",
    "tg",
    "tk",
    "uk",
    "uz",
    "zh",
  )

internal val androidAppDetails =
  AppDetails(
    version = "1.8.2",
    environment = "android",
    credentialsStore = "SharedPreferences(memos_credentials)",
    memosDatabase = "/data/user/0/space.be1ski.vibits/databases/memos.db",
    offlineStorage = "/storage/emulated/0/Android/data/space.be1ski.vibits/files/Documents/memos.json",
  )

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

fun SemanticsNodeInteraction.assertNothingCut(name: String) {
  val layout = textLayout()
  val lines = layout.multiParagraph
  assertFalse(lines.didExceedMaxLines, "$name has no room for its last letters")
  val width = (0 until lines.lineCount).maxOf { lines.getLineWidth(it) }
  assertTrue(width <= layout.size.width + ROUNDING_PX, "$name is $width px wide and cut to ${layout.size}")
  assertTrue(lines.height <= layout.size.height + ROUNDING_PX, "$name is ${lines.height} px high and cut to ${layout.size}")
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
    owners = testOwners,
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

/** In the zone of the device, in which the screens tell the date. */
internal fun noon(date: String): String = noon(date, TimeZoneContext.System.currentTimeZone())

/** The feed after a read of [journal] in [mode]. */
fun loadedFeed(
  journal: Journal,
  mode: AppMode,
): MemosState =
  MemosState(
    memos = memosOf(journal),
    initialDataLoaded = true,
    isOfflineMode = mode == AppMode.OFFLINE || mode == AppMode.DEMO,
  )

/** The inverse of `journalOf`, the newest first. */
private fun memosOf(journal: Journal): List<Memo> {
  val lists =
    journal.lists.map { list ->
      val habits = list.habits.joinToString("") { "${it.label} | #habits/${it.id} | ${it.color}\n" }
      Memo("memos/${list.id}", "#habits/config\n\n$habits", createTime = list.since.instant)
    }
  val days =
    journal.days.map { day ->
      val marks = day.marks.joinToString("") { if (it.done) "#habits/${it.habit}\n" else "- [ ] #habits/${it.habit}\n" }
      Memo("memos/${day.date}", "#habits/daily ${day.date}\n\n$marks", createTime = day.date.atStartOfDayIn(TimeZone.UTC))
    }
  val thoughts = journal.thoughts.map { Memo("memos/${it.id}", it.text, createTime = it.writtenAt.instant) }
  return (lists + days + thoughts).sortedByDescending { it.createTime }
}

/** Opens the period of [tab] around [periodStartDate] with its statistics already calculated from [journal]. */
@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.startStatistics(
  journal: Journal,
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
  val calculate = CalculateActivityDataUseCase(BuildActivityDataUseCase(BuildDayDataUseCase()))(journal, today)
  val cache = ActivityMode.entries.associate { mode -> ActivityCacheKey(range, mode, AppMode.DEMO) to calculate(range, mode) }
  val features = testFeatures(appState, loadedFeed(journal, AppMode.DEMO), HabitsState(activityDataCache = cache))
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
