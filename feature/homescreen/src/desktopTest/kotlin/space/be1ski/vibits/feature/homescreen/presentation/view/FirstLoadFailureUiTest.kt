package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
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
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.feed.di.FeedDependencies
import space.be1ski.vibits.feature.feed.di.createFeedFeature
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.di.BridgeJournals
import space.be1ski.vibits.feature.homescreen.di.JournalsOfModes
import space.be1ski.vibits.feature.homescreen.di.bridgeTo
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.homescreen.presentation.testJournals
import space.be1ski.vibits.feature.homescreen.presentation.testStoredSettings
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.unreadView
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosRepository
import space.be1ski.vibits.feature.memos.data.platform.createOfflineMemoStorage
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.model.UserPreferences
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import space.be1ski.vibits.feature.settings.presentation.view.SettingsTestTags
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class FirstLoadFailureUiTest {
  private val notLoaded = FeedState()
  private val failedFirstLoad = failed(SyncState.NoConnection)
  private val credentialsHint = "Check the address and the key, then try again."

  @Test
  fun `when the first load failed then its reason replaces the spinner, with the hint where the address or the key can be wrong`() =
    inBothLayouts { wideLayout ->
      listOf(
        Triple(SyncState.NoConnection, "Couldn't refresh data from the server", true),
        Triple(SyncState.Key, "The server does not know this key.", true),
        Triple(SyncState.Storage("disk full"), "The server is running but cannot reach its storage (disk full).", false),
        Triple(
          SyncState.OtherData,
          "This address now leads to other data. This device holds a copy and 1 unsent changes of the data it led to before.",
          false,
        ),
        Triple(SyncState.Unreadable, "Couldn't load your data", false),
      ).forEach { (state, text, hasHint) ->
        startApp(failed(state), wideLayout = wideLayout)

        onNodeWithText(text).assertExists()
        assertEquals(if (hasHint) 1 else 0, onAllNodesWithText(credentialsHint).fetchSemanticsNodes().size, "$state")
        onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertDoesNotExist()
      }
    }

  @Test
  fun `when the offline memos cannot be read at startup then the failure with Retry and Settings replaces the spinner`() =
    inBothLayouts { wideLayout ->
      val repository = FakeMemosRepository().apply { cachedMemosError = IllegalStateException("memos.json cannot be read") }
      withFailedOfflineStart(repository, wideLayout) {
        onNodeWithText("Couldn't load your data").assertExists()
        onNode(hasText("server", substring = true, ignoreCase = true)).assertDoesNotExist()
        onNodeWithText("Settings").assertHasClickAction()
        onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertDoesNotExist()

        val readsBefore = repository.cachedMemosCalls
        onNodeWithText("Retry").performClick()
        waitUntil(timeoutMillis = 5_000) { repository.cachedMemosCalls > readsBefore }
        waitUntilFailureShows()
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

      assertEquals(listOf(FeedAction.Sync.AppResumed, FeedAction.Loading.Retry), (features.feed as RecordingFeature).actions)
    }

  @Test
  fun `when a pass begins while the settings are open over the failure then they stay open over the loading screen`() =
    inBothLayouts { wideLayout ->
      val features =
        startApp(failedFirstLoad, settingsState = SettingsState(isOpen = true, appMode = AppMode.ONLINE), wideLayout = wideLayout)
      onNodeWithTag(AppShellTestTags.FIRST_LOAD_FAILURE).assertExists()

      (features.feed as RecordingFeature).setState(notLoaded)
      waitForIdle()

      onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertExists()
      onNodeWithTag(SettingsTestTags.SETTINGS_DIALOG).assertIsDisplayed()
    }

  @Test
  fun `when the first load has not ended then the loading screen stays in every mode`() =
    inBothLayouts { wideLayout ->
      listOf(AppMode.ONLINE, AppMode.OFFLINE, AppMode.DEMO).forEach { appMode ->
        startApp(FeedState(unreadView.copy(owner = ownerOf(appMode))), appMode, wideLayout = wideLayout)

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
  fun `when new credentials are saved then Online is entered on the loading, failed and home screens`() =
    inBothLayouts { wideLayout ->
      listOf(notLoaded, failedFirstLoad, loadedFeed(emptyJournal, AppMode.ONLINE)).forEach { feedState ->
        val journals = JournalsOfModes(AppMode.ONLINE)
        val features = startApp(feedState, journals = journals, wideLayout = wideLayout)

        val credentials = Credentials("https://new.example", "token-2")
        features.settingsNotification(SettingsEffect.Notification.OnlineConnected(credentials, accountChanged = false))
        waitUntil { journals.entered.isNotEmpty() }
        waitForIdle()

        assertEquals(listOf(AppMode.ONLINE), journals.entered, "$feedState")
        assertEquals(credentials, features.knownCredentials)
      }
    }

  @Test
  fun `when the mode is switched while the first load runs then the app follows the new mode`() =
    inBothLayouts { wideLayout ->
      val journals = JournalsOfModes(AppMode.ONLINE)
      val features = startApp(notLoaded, journals = journals, wideLayout = wideLayout)

      features.settingsNotification(SettingsEffect.Notification.ModeChanged(AppMode.DEMO))
      waitUntil { journals.entered.isNotEmpty() }
      waitForIdle()

      assertEquals(listOf<AppAction>(AppAction.Mode.SetAppMode(AppMode.DEMO)), (features.app as RecordingFeature).actions)
      assertEquals(listOf<HabitsAction>(HabitsAction.Cache.InvalidateAllCache), (features.habits as RecordingFeature).actions)
      assertEquals(listOf(AppMode.DEMO), journals.entered)
    }

  @Test
  fun `when a pass after the failed first load brings nothing then the real empty account opens`() =
    inBothLayouts { wideLayout ->
      val features = startApp(failedFirstLoad, wideLayout = wideLayout)
      onNodeWithTag(AppShellTestTags.FIRST_LOAD_FAILURE).assertExists()

      (features.feed as RecordingFeature).setState(loadedFeed(emptyJournal, AppMode.ONLINE))
      waitForIdle()

      onNode(hasText("Couldn't refresh", substring = true)).assertDoesNotExist()
      onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertDoesNotExist()
      onNodeWithText("No habits configured yet.").assertExists()
    }

  /** One change waits: only [SyncState.OtherData] tells of it. */
  private fun failed(state: SyncState): FeedState {
    val change = PutThought("change", "note", "A note", moment("2026-11-30T12:00:00Z"), base = null)
    val waiting = Unsent(change, madeAt = change.writtenAt, error = null)
    return FeedState(unreadView.copy(state = state, unsent = listOf(waiting)))
  }

  /** The app over the bridge to [repository]. */
  private fun ComposeUiTest.withFailedOfflineStart(
    repository: MemosRepository,
    wideLayout: Boolean,
    block: () -> Unit,
  ) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    try {
      val journals = BridgeJournals(bridgeTo(repository, scope = scope))
      journals.enter(AppMode.OFFLINE)
      val feed = createFeedFeature(FeedDependencies(journals, newId = { "id" }, FakeClock()), savedDrafts = null)
      feed.launchIn(scope)
      val features =
        AppFeatures(
          app = RecordingFeature(AppState(appMode = AppMode.OFFLINE, periodStartDate = LocalDate(2026, 11, 30))),
          feed = feed,
          habits = RecordingFeature(HabitsState()),
          settings = RecordingFeature(SettingsState()),
          storedSettings = testStoredSettings(),
          journals = journals,
        )
      setAppContentForTest(AppMode.OFFLINE, features, wideLayout)
      waitUntilFailureShows()
      block()
    } finally {
      scope.cancel()
    }
  }

  private fun ComposeUiTest.waitUntilFailureShows() =
    waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag(AppShellTestTags.FIRST_LOAD_FAILURE).fetchSemanticsNodes().isNotEmpty() }

  private fun ComposeUiTest.startApp(
    feedState: FeedState,
    appMode: AppMode = AppMode.ONLINE,
    settingsState: SettingsState = SettingsState(),
    preferences: UserPreferences = UserPreferences(TimeRangeTab.WEEKS),
    journals: Journals = testJournals(),
    wideLayout: Boolean,
  ): AppFeatures {
    val features =
      AppFeatures(
        app = RecordingFeature(AppState(appMode = appMode, periodStartDate = LocalDate(2026, 11, 30))),
        feed = RecordingFeature(feedState),
        habits = RecordingFeature(HabitsState()),
        settings = RecordingFeature(settingsState),
        storedSettings = testStoredSettings(FakePreferencesRepository(preferences)),
        journals = journals,
      )
    setAppContentForTest(appMode, features, wideLayout)
    waitForIdle()
    return features
  }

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
