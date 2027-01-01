package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.journal.domain.unreadView
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import kotlin.test.Test
import kotlin.test.assertEquals

private const val FRAMES_AFTER_SAVE = 20

@OptIn(ExperimentalTestApi::class)
class ModeEntryUiTest {
  private val records = journal(thoughts = listOf(thought("a note to see", "2026-11-30T12:00:00Z")))

  @Test
  fun `when credentials are stored but no mode is chosen then Online is entered only after its choice`() =
    liveAppTest(AppMode.NOT_SELECTED) { app ->
      assertEquals(listOf(AppMode.NOT_SELECTED), app.fakes.journals.entered)

      onNodeWithText("Use saved").performClick()
      waitForIdle()

      assertEquals(listOf(AppMode.NOT_SELECTED, AppMode.ONLINE), app.fakes.journals.entered)
    }

  @Test
  fun `when Offline is switched to Online then Online is entered once with the saved credentials`() =
    listOf("token-1", "token-2").forEach { token ->
      liveAppTest(AppMode.OFFLINE) { app ->
        saveSettings(app, AppMode.ONLINE, token)

        assertEquals(listOf(AppMode.OFFLINE, AppMode.ONLINE), app.fakes.journals.entered)
        assertEquals(token, app.fakes.credentials.stored.token)
      }
    }

  @Test
  fun `when the same account takes a new token in Online then the journal is entered again and its data stays on the screen`() =
    liveAppTest(AppMode.ONLINE, prepare = { show(AppMode.ONLINE, records) }) { app ->
      openFeed(app)

      saveSettings(app, AppMode.ONLINE, token = "token-2")

      assertEquals(listOf(AppMode.ONLINE, AppMode.ONLINE), app.fakes.journals.entered)
      onNodeWithText("a note to see").assertExists()
    }

  @Test
  fun `when another account connects in Online then the old data leaves the screen before the new comes`() =
    liveAppTest(AppMode.ONLINE, prepare = { show(AppMode.ONLINE, records) }) { app ->
      openFeed(app)
      onNodeWithText("a note to see").assertExists()
      app.fakes.user = ServerUser("users/bob", createTime = null)
      val online = app.fakes.journals.of(AppMode.ONLINE)
      app.fakes.journals.onEnter = { online.view.value = unreadView.copy(owner = "bob") }

      saveSettings(app, AppMode.ONLINE, token = "token-2")

      assertEquals(listOf(AppMode.ONLINE, AppMode.ONLINE), app.fakes.journals.entered)
      onNodeWithText("a note to see").assertDoesNotExist()
      onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertExists()

      val recordsOfBob = journal(thoughts = listOf(thought("a note of the new account", "2026-11-30T12:00:00Z")))
      runOnUiThread { online.view.value = loadedView(recordsOfBob, AppMode.ONLINE).copy(owner = "bob") }
      waitForIdle()

      onNodeWithText("a note to see").assertDoesNotExist()
      onNodeWithText("a note of the new account").assertExists()
    }

  @Test
  fun `when the app starts in Online with data of an unknown account then it asks the server whose they are`() =
    liveAppTest(AppMode.ONLINE, prepare = { accounts.clear() }) { app ->
      assertEquals(OnlineAccount("https://memos.example", app.fakes.user), app.fakes.accounts.stored)
      assertEquals(listOf(AppMode.ONLINE), app.fakes.journals.entered)
    }

  @Test
  fun `when the app starts in another mode then it does not ask the server about the account`() =
    listOf(AppMode.OFFLINE, AppMode.DEMO, AppMode.NOT_SELECTED).forEach { mode ->
      liveAppTest(mode, prepare = { accounts.clear() }) { app ->
        assertEquals(0, app.fakes.connectionChecks, "$mode")
        assertEquals(null, app.fakes.accounts.stored, "$mode")
      }
    }

  @Test
  fun `when Online is switched to Offline with edited credentials then Offline is entered`() =
    liveAppTest(AppMode.ONLINE) { app ->
      saveSettings(app, AppMode.OFFLINE, token = "token-2")

      assertEquals(AppMode.OFFLINE, app.fakes.modes.storedMode)
      assertEquals(listOf(AppMode.ONLINE, AppMode.OFFLINE), app.fakes.journals.entered)
    }

  @Test
  fun `when Offline is switched to Online with unsent changes then the dot shows them without a new write`() {
    val marks = SetMarks("marks", LocalDate(2026, 11, 30), listOf(Mark("gym", done = true)))
    val waiting = Unsent(marks, madeAt = moment("2026-11-30T12:00:00Z"), error = null)
    liveAppTest(AppMode.OFFLINE, prepare = { journals.of(AppMode.ONLINE).view.update { it.copy(unsent = listOf(waiting)) } }) { app ->
      onNodeWithContentDescription("1 pending change").assertDoesNotExist()

      saveSettings(app, AppMode.ONLINE, token = "token-1")

      onNodeWithContentDescription("1 pending change").assertExists()
    }
  }

  @Test
  fun `when the journal of the new mode is held back then nothing of the one that was left is shown, a failure included`() =
    liveAppTest(
      AppMode.ONLINE,
      prepare = {
        show(AppMode.ONLINE, records)
        journals.of(AppMode.ONLINE).view.update { it.copy(state = SyncState.NoConnection) }
        show(AppMode.OFFLINE, journal(thoughts = listOf(thought("a note of this device", "2026-11-30T12:00:00Z"))))
      },
    ) { app ->
      openFeed(app)
      onNodeWithText("a note to see").assertExists()
      onNodeWithText("Couldn't refresh data from the server").assertExists()
      app.fakes.journals.onEnter = {}

      mainClock.autoAdvance = false
      sendSettings(app, AppMode.OFFLINE, token = "token-1")
      val old = hasText("a note to see") or hasText("Couldn't refresh data from the server")
      val framesInOffline =
        (0 until FRAMES_AFTER_SAVE).mapNotNull {
          mainClock.advanceTimeByFrame()
          onAllNodes(old)
            .fetchSemanticsNodes()
            .size
            .takeIf { app.features.app.state.value.appMode == AppMode.OFFLINE }
        }
      assertEquals(setOf(0), framesInOffline.toSet())
      mainClock.autoAdvance = true
      waitForIdle()

      onNodeWithTag(AppShellTestTags.LOADING_SCREEN).assertExists()
      onNodeWithTag(AppShellTestTags.FIRST_LOAD_FAILURE).assertDoesNotExist()

      runOnUiThread { app.fakes.journals.run { current.value = of(AppMode.OFFLINE) } }
      waitForIdle()

      onNodeWithText("a note of this device").assertExists()
    }

  @Test
  fun `when the onboarding is completed or skipped then the home screen shows and the journal is not read again`() =
    listOf(OnboardingAction.Completion.GoToDashboard, OnboardingAction.Navigation.Skip).forEach { end ->
      liveAppTest(AppMode.OFFLINE, onboardingCompleted = false) { app ->
        onNodeWithText("Maybe later").assertExists()
        val offline = app.fakes.journals.of(AppMode.OFFLINE)
        val callsBefore = offline.calls.toList()
        runOnUiThread { app.shown.onboarding.send(end) }
        waitForIdle()

        onNodeWithText("Maybe later").assertDoesNotExist()
        onNodeWithText("No habits configured yet.").assertExists()
        assertEquals(callsBefore, offline.calls, "$end")
      }
    }

  @Test
  fun `when nothing could be read in Online then the failure offers Retry, which starts a pass`() =
    liveAppTest(
      AppMode.ONLINE,
      prepare = {
        journals.of(AppMode.ONLINE).view.value = unreadView.copy(state = SyncState.NoConnection, passEndedAt = clock.now())
      },
    ) { app ->
      val online = app.fakes.journals.of(AppMode.ONLINE)
      onNodeWithTag(AppShellTestTags.FIRST_LOAD_FAILURE).assertExists()

      onNodeWithText("Retry").performClick()
      waitForIdle()
      assertEquals(listOf("synchronize"), online.calls)

      runOnUiThread { app.fakes.show(AppMode.ONLINE, records) }
      openFeed(app)
      onNodeWithText("a note to see").assertExists()
    }

  private fun ComposeUiTest.openFeed(app: TestFeaturesGraph) {
    runOnUiThread { app.features.app.send(AppAction.Navigation.SelectScreen(Screen.FEED)) }
    waitForIdle()
  }

  private fun ComposeUiTest.saveSettings(
    app: TestFeaturesGraph,
    mode: AppMode,
    token: String,
  ) {
    sendSettings(app, mode, token)
    waitForIdle()
  }

  private fun ComposeUiTest.sendSettings(
    app: TestFeaturesGraph,
    mode: AppMode,
    token: String,
  ) = runOnUiThread {
    app.features.openSettings()
    listOf(
      SettingsAction.Input.UpdateToken(token),
      SettingsAction.Input.SelectMode(mode),
      SettingsAction.SaveAndLogs.Save,
    ).forEach(app.features.settings::send)
  }

  private fun liveAppTest(
    mode: AppMode,
    onboardingCompleted: Boolean = true,
    prepare: AppFakes.() -> Unit = {},
    block: ComposeUiTest.(TestFeaturesGraph) -> Unit,
  ) = inBothLayouts { wideLayout ->
    val app = TestFeaturesGraph(AppFakes(mode, onboardingCompleted = onboardingCompleted).apply(prepare))
    try {
      setContent { VibitsTheme(wideLayout = wideLayout) { TestAppRoot(app) } }
      waitForIdle()
      block(app)
    } finally {
      app.close()
    }
  }
}
