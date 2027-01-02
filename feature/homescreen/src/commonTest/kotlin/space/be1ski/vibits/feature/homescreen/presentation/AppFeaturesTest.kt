package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.elm.FeatureImpl
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.homescreen.presentation.effect.AppEffect
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.journal.domain.unreadView
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.model.UserPreferences
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.reducer.settingsReducer
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class AppFeaturesTest {
  private val app =
    RecordingFeature<AppAction, AppState, AppEffect, Nothing>(
      AppState(appMode = AppMode.ONLINE, periodStartDate = LocalDate(2026, 11, 30)),
    )
  private val credentials = FakeCredentialsRepository(Credentials(baseUrl = "https://vibits.example", token = "token-1"))

  @Test
  fun `when Settings are opened then they get the saved preferences and the account and the mode`() {
    val settings = recordingSettings(SettingsState())

    features(settings).openSettings()

    val open =
      SettingsAction.Dialog.Open(
        baseUrl = "https://vibits.example",
        token = "token-1",
        appMode = AppMode.ONLINE,
        language = AppLanguage.RUSSIAN,
        theme = AppTheme.DARK,
        syncDebounceSeconds = 25,
        meta = null,
        isOtherData = false,
      )
    assertEquals(listOf<SettingsAction>(open), settings.actions)
  }

  @Test
  fun `when Settings open then they get what the journal has last heard of its server`() {
    val meta = Meta(api = 1, server = "1.0.0", storage = "ok", account = "account-2", memos = "26.11.3")
    mapOf(
      unreadView.copy(meta = meta, state = SyncState.Idle) to (meta to false),
      unreadView.copy(meta = meta, state = SyncState.OtherData) to (meta to true),
      unreadView.copy(state = SyncState.NoConnection) to (null to false),
    ).forEach { (view, wanted) ->
      val settings = recordingSettings(SettingsState())
      val journal = FakeJournalRepository(view)

      features(settings, FakeJournals(of = { journal })).openSettings()

      assertEquals(listOf(wanted), settings.actions.filterIsInstance<SettingsAction.Dialog.Open>().map { it.meta to it.isOtherData })
    }
  }

  @Test
  fun `when another pair is saved in the stores then Settings opened again get it also in Offline`() {
    val settings = recordingSettings(SettingsState())
    val features = features(settings)
    app.setState(app.state.value.copy(appMode = AppMode.OFFLINE))
    features.openSettings()

    credentials.save(Credentials(baseUrl = "https://other.example", token = "token-2"))
    features.openSettings()

    val opened = settings.actions.filterIsInstance<SettingsAction.Dialog.Open>()
    assertEquals(
      listOf("https://vibits.example" to "token-1", "https://other.example" to "token-2"),
      opened.map { it.baseUrl to it.token },
    )
    assertEquals(AppMode.OFFLINE, opened.last().appMode)
  }

  @Test
  fun `when a theme and a language and a sync delay were cancelled then Settings offer the saved ones again`() =
    runTest {
      val settings =
        FeatureImpl<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification>(
          name = "settings",
          initialState = SettingsState(),
          reducer = settingsReducer,
          effectHandler = { emptyFlow() },
        )
      settings.launchIn(backgroundScope)
      val features = features(settings)
      features.openSettings()
      settings.send(SettingsAction.Input.SelectTheme(AppTheme.LIGHT))
      settings.send(SettingsAction.Input.SelectLanguage(AppLanguage.FRENCH))
      settings.send(SettingsAction.Input.SelectSyncDebounce(12))
      settings.send(SettingsAction.Dialog.Dismiss)
      runCurrent()

      features.openSettings()
      runCurrent()

      val offered = settings.state.value
      assertEquals(
        Triple(AppTheme.DARK, AppLanguage.RUSSIAN, 25),
        Triple(offered.selectedTheme, offered.selectedLanguage, offered.selectedSyncDebounceSeconds),
      )
    }

  @Test
  fun `when a screen is chosen then Settings are dismissed and the screen is selected`() {
    val settings = recordingSettings(SettingsState(isOpen = true))

    features(settings).selectScreen(Screen.FEED)

    assertEquals(listOf<SettingsAction>(SettingsAction.Dialog.Dismiss), settings.actions)
    assertEquals(listOf<AppAction>(AppAction.Navigation.SelectScreen(Screen.FEED)), app.actions)
  }

  @Test
  fun `when a screen is chosen during a reset or a connect step then nothing changes`() =
    listOf(
      SettingsState(isOpen = true, showResetConfirmation = true, isResetting = true),
      SettingsState(isOpen = true, isConnecting = true),
    ).forEach { busy ->
      val settings = recordingSettings(busy)

      features(settings).selectScreen(Screen.FEED)

      assertEquals(emptyList(), settings.actions)
      assertEquals(emptyList(), app.actions)
    }

  private fun recordingSettings(state: SettingsState) =
    RecordingFeature<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification>(state)

  private fun features(
    settings: Feature<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification>,
    journals: Journals = testJournals(),
  ) = AppFeatures(
    app = app,
    feed = RecordingFeature(FeedState()),
    habits = RecordingFeature(HabitsState()),
    settings = settings,
    storedSettings =
      testStoredSettings(
        preferences = FakePreferencesRepository(UserPreferences(TimeRangeTab.WEEKS, AppLanguage.RUSSIAN, AppTheme.DARK, 25.seconds)),
        credentials = credentials,
      ),
    journals = journals,
  )
}
