package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.elm.FeatureImpl
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.core.ui.form.OTHER_DATA_TEST_TAG
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.homescreen.presentation.testJournals
import space.be1ski.vibits.feature.homescreen.presentation.testStoredSettings
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.unreadView
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.reducer.settingsReducer
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import space.be1ski.vibits.feature.settings.presentation.view.SettingsTestTags
import kotlin.test.Test
import kotlin.test.assertEquals

private const val DROP_COPY = "Drop the copy and continue"
private const val CANCEL = "Cancel"

@OptIn(ExperimentalTestApi::class)
class SettingsConnectionUiTest {
  private val checked = CheckedCredentials(Credentials("https://b.example", "token-b"), account = "account-b")
  private val form =
    SettingsState(isOpen = true, appMode = AppMode.ONLINE, editBaseUrl = "https://b.example", editToken = "token-b")
  private val asking = form.copy(checked = checked, unsentToDrop = 3)
  private val loaded = loadedFeed(journal(), AppMode.ONLINE)
  private val firstLoadFailed =
    FeedState(view = unreadView.copy(owner = ownerOf(AppMode.ONLINE), state = SyncState.NoConnection))
  private val answers =
    mapOf(
      DROP_COPY to SettingsAction.Connection.ConfirmDiscard,
      CANCEL to SettingsAction.Connection.CancelDiscard,
    )

  @Test
  fun `when unsent changes would be lost then the question is displayed and each button sends only its answer`() =
    inBothLayouts { wideLayout ->
      answers.forEach { (label, answer) -> assertQuestionAnswers(loaded, wideLayout, label, answer) }
    }

  @Test
  fun `when the first load failed then the question over the settings is displayed and answers`() =
    inBothLayouts { wideLayout ->
      answers.forEach { (label, answer) -> assertQuestionAnswers(firstLoadFailed, wideLayout, label, answer) }
    }

  @Test
  fun `when the connect step runs after the question then neither button nor field is enabled`() =
    inBothLayouts { wideLayout ->
      startSettings(asking.copy(isConnecting = true), loaded, wideLayout)

      questionButton(DROP_COPY).assertIsNotEnabled()
      questionButton(CANCEL).assertIsNotEnabled()
      field("Server address").assertIsNotEnabled()
      field("Key").assertIsNotEnabled()
    }

  @Test
  fun `when the connect step or a reset runs then the fields are disabled, and enabled without one`() =
    inBothLayouts { wideLayout ->
      listOf(form.copy(checked = checked, isConnecting = true), form.copy(isResetting = true)).forEach { busy ->
        startSettings(busy, loaded, wideLayout)

        field("Server address").assertIsNotEnabled()
        field("Key").assertIsNotEnabled()
      }

      startSettings(form, loaded, wideLayout)

      field("Server address").assertIsEnabled()
      field("Key").assertIsEnabled()
    }

  @Test
  fun `when the connect step failed then the form says that nothing was saved`() =
    inBothLayouts { wideLayout ->
      startSettings(form.copy(validationError = CredentialValidationError.SaveFailed), loaded, wideLayout)

      onNodeWithText("Couldn't save. Try again.").assertIsDisplayed()
    }

  @Test
  fun `when the server has answered then Online shows its storage and the versions it told and no other mode does`() =
    inBothLayouts { wideLayout ->
      val meta = Meta(api = 1, server = "1.0.7", storage = "ok", account = "account-1", memos = "0.30.4")
      val rows = listOf("Storage: ", "Server version: ", "Memos version: ")
      listOf(
        form.copy(meta = meta) to listOf("ok", "1.0.7", "0.30.4"),
        form.copy(meta = meta.copy(storage = "busy", account = null, memos = null)) to listOf("busy", "1.0.7", null),
        form to listOf(null, null, null),
        form.copy(appMode = AppMode.DEMO, meta = meta) to listOf(null, null, null),
      ).forEach { (state, values) ->
        startSettings(state.copy(appDetails = androidAppDetails), loaded, wideLayout)

        rows.zip(values).forEach { (label, value) ->
          val row = onNodeWithText(label, substring = true)
          if (value == null) row.assertDoesNotExist() else row.assertTextContains(value, substring = true)
        }
      }
    }

  @Test
  fun `when the platform refuses an http address then the form asks for https`() =
    inBothLayouts { wideLayout ->
      startSettings(form.copy(validationError = CredentialValidationError.HttpsRequired), loaded, wideLayout)

      onNodeWithText("This address uses http. On this device Vibits needs https.").assertIsDisplayed()
    }

  @Test
  fun `when the account or the mode changes with the connection then the app enters Online anew`() =
    inBothLayouts { wideLayout ->
      listOf(
        AppMode.ONLINE to SettingsEffect.Notification.OnlineConnected(checked.credentials, accountChanged = true),
        AppMode.ONLINE to SettingsEffect.Notification.OnlineConnected(Credentials("https://a.example", "token-a"), accountChanged = true),
        AppMode.OFFLINE to SettingsEffect.Notification.OnlineConnected(checked.credentials, accountChanged = false),
        AppMode.DEMO to SettingsEffect.Notification.OnlineConnected(checked.credentials, accountChanged = true),
      ).forEach { (appMode, connected) ->
        val sent = actionsAfter(connected, appMode, wideLayout)

        assertEquals(connected.credentials, sent.credentials)
        assertEquals(listOf(AppMode.ONLINE), sent.entered)
        assertEquals(emptyList(), sent.feed)
        assertEquals(listOf<AppAction>(AppAction.Mode.SetAppMode(AppMode.ONLINE)), sent.app)
        assertEquals(listOf<HabitsAction>(HabitsAction.Cache.InvalidateAllCache), sent.habits)
      }
    }

  @Test
  fun `when the same account connects in Online then only the pair and a load follow`() =
    inBothLayouts { wideLayout ->
      val connected = SettingsEffect.Notification.OnlineConnected(checked.credentials, accountChanged = false)

      val sent = actionsAfter(connected, AppMode.ONLINE, wideLayout)

      assertEquals(Credentials("https://b.example", "token-b"), sent.credentials)
      assertEquals(listOf(AppMode.ONLINE), sent.entered)
      assertEquals(emptyList(), sent.feed)
      assertEquals(emptyList(), sent.app)
      assertEquals(emptyList(), sent.habits)
    }

  @Test
  fun `when the window changes its width while the question is open then it stays on top and answers`() =
    listOf(true, false).forEach { startsWide ->
      withEnglishLocale {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
          runWideUiTest {
            val commands = mutableListOf<SettingsEffect.Command>()
            val settings =
              FeatureImpl<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification>(
                name = "settings",
                initialState = asking,
                reducer = settingsReducer,
                effectHandler = { command ->
                  commands += command
                  emptyFlow()
                },
              )
            settings.launchIn(scope)
            val wideLayout = mutableStateOf(startsWide)
            startApp(settings, loaded, wideLayout)

            wideLayout.value = !startsWide
            waitForIdle()

            onNodeWithTag(if (startsWide) SettingsTestTags.SETTINGS_DIALOG else SettingsTestTags.SETTINGS_PAGE).assertExists()
            onNodeWithTag(OTHER_DATA_TEST_TAG).assertIsDisplayed()
            questionButton(DROP_COPY).performClick()
            waitForIdle()

            assertEquals(listOf<SettingsEffect.Command>(SettingsEffect.Command.Connect(checked, dropCopy = true)), commands)
          }
        } finally {
          scope.cancel()
        }
      }
    }

  private fun ComposeUiTest.assertQuestionAnswers(
    feedState: FeedState,
    wideLayout: Boolean,
    label: String,
    answer: SettingsAction,
  ) {
    val settings = startSettings(asking, feedState, wideLayout)
    onNodeWithTag(OTHER_DATA_TEST_TAG).assertIsDisplayed()
    onNodeWithText("This address now leads to other data. This device holds a copy and 3 unsent changes of the data it led to before.")
      .assertIsDisplayed()

    questionButton(label).assertIsDisplayed().performClick()
    waitForIdle()

    assertEquals(listOf(answer), settings.actions)
  }

  private fun ComposeUiTest.startSettings(
    settingsState: SettingsState,
    feedState: FeedState,
    wideLayout: Boolean,
  ) = RecordingFeature<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification>(settingsState)
    .also { startApp(it, feedState, mutableStateOf(wideLayout)) }

  private class SentActions(
    val app: List<AppAction>,
    val feed: List<FeedAction>,
    val entered: List<AppMode>,
    val credentials: Credentials,
    val habits: List<HabitsAction>,
  )

  private fun ComposeUiTest.actionsAfter(
    connected: SettingsEffect.Notification.OnlineConnected,
    appMode: AppMode,
    wideLayout: Boolean,
  ): SentActions {
    val settings =
      RecordingFeature<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification>(SettingsState())
    val entered = mutableListOf<AppMode>()
    val journals =
      object : Journals by testJournals() {
        override fun enter(mode: AppMode) {
          entered += mode
        }
      }
    val features = startApp(settings, loadedFeed(journal(), appMode), mutableStateOf(wideLayout), appMode, journals)
    val app = features.app as RecordingFeature
    val feed = features.feed as RecordingFeature
    val habits = features.habits as RecordingFeature
    val before = Triple(app.actions.size, feed.actions.size, habits.actions.size)

    settings.sendNotification(connected)
    waitUntil { entered.isNotEmpty() }
    waitForIdle()

    return SentActions(
      app = app.actions.drop(before.first),
      feed = feed.actions.drop(before.second),
      entered = entered,
      credentials = features.knownCredentials,
      habits = habits.actions.drop(before.third),
    )
  }

  private fun ComposeUiTest.startApp(
    settings: Feature<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification>,
    feedState: FeedState,
    wideLayout: State<Boolean>,
    appMode: AppMode = AppMode.ONLINE,
    journals: Journals = testJournals(),
  ): AppFeatures {
    val features =
      AppFeatures(
        app = RecordingFeature(AppState(appMode = appMode, periodStartDate = LocalDate(2026, 11, 30))),
        feed = RecordingFeature(feedState),
        habits = RecordingFeature(HabitsState()),
        settings = settings,
        storedSettings = testStoredSettings(),
        journals = journals,
      )
    setContent { VibitsTheme(wideLayout = wideLayout.value) { AppContentForTest(appMode, features) } }
    waitForIdle()
    return features
  }

  private fun ComposeUiTest.questionButton(label: String): SemanticsNodeInteraction =
    onNode(hasText(label) and hasAnyAncestor(hasTestTag(OTHER_DATA_TEST_TAG)))

  // Not hasSetTextAction: a disabled field has none.
  private fun ComposeUiTest.field(label: String): SemanticsNodeInteraction =
    onNode(hasText(label) and SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
}
