package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.update
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.minus
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.OTHER_DATA_TEST_TAG
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.core.utils.date.startOfWeek
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.feed.presentation.PostFilter
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.domain.model.SuccessRate
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.view.ModeSelectionTestTags
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingStep
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val FRAMES_AFTER_RETURN = 20

private const val RESET_FAILED = "Couldn't reset. Try again."

@OptIn(ExperimentalTestApi::class)
class FeatureLifetimeUiTest {
  private val today = currentLocalDate()
  private val timeZone = TimeZoneContext.System.currentTimeZone()
  private val note = thought("an old note", noon("$today"))
  private val exercise = habitList(noon("$today"), "exercise" to "Exercise")
  private val newAccount =
    journal(
      lists = listOf(habitList(noon("$today"), "reading" to "Reading", "writing" to "Writing")),
      days = listOf(day("$today", "reading")),
      thoughts = listOf(thought("a note of the new account", noon("$today"))),
    )

  @Test
  fun `when the screen is recreated then the tab, period, filter and open editor with its text stay and nothing is loaded again`() =
    lifetimeTest(AppMode.OFFLINE) { screen ->
      val features = screen.features
      val pastWeek = startOfWeek(today.minus(7, DateTimeUnit.DAY))
      runOnUiThread {
        features.app.send(AppAction.TimeRange.SetActivityRange(ActivityRange.Week(pastWeek)))
        features.app.send(AppAction.Navigation.SelectScreen(Screen.FEED))
        features.feed.send(FeedAction.Loading.ChangePostFilter(PostFilter.REGULAR))
        features.feed.send(FeedAction.CreateDialog.ShowCreateDialog)
      }
      onNode(hasSetTextAction()).performTextInput("a half written memo")
      waitForIdle()
      val loadsBefore = screen.fakes.journals.told()

      recreate(screen)

      onNode(hasSetTextAction()).assertTextContains("a half written memo")
      assertEquals(Screen.FEED, screen.features.app.state.value.selectedScreen)
      assertEquals(pastWeek, screen.features.app.state.value.periodStartDate)
      assertEquals(PostFilter.REGULAR, screen.features.feed.state.value.activePostFilter)
      assertEquals(loadsBefore, screen.fakes.journals.told())
      assertSame(features, screen.features)
    }

  @Test
  fun `when the screen is recreated then the open habit editor and the open edit stay`() =
    lifetimeTest(AppMode.OFFLINE) { screen ->
      onNodeWithContentDescription("Track today").performClick()
      onNode(hasText("Exercise") and hasAnyAncestor(hasTestTag(AppShellTestTags.HABIT_EDITOR_DIALOG))).performClick()
      runOnUiThread { screen.features.feed.send(FeedAction.EditDialog.ShowEditDialog(note, screen.features.feed.state.value.owner)) }
      onNode(hasSetTextAction()).performTextReplacement("a changed note")
      waitForIdle()

      recreate(screen)

      onNodeWithTag(AppShellTestTags.HABIT_EDITOR_DIALOG).assertExists()
      assertEquals(
        mapOf("exercise" to false),
        screen.features.habits.state.value.editorSelections,
      )
      onNode(hasSetTextAction()).assertTextContains("a changed note")
      assertEquals(note, screen.features.feed.state.value.editDialogThought)
    }

  @Test
  fun `when the screen is recreated then open Settings keep a typed address and token`() =
    lifetimeTest(AppMode.OFFLINE) { screen ->
      runOnUiThread {
        screen.features.openSettings()
        screen.features.settings.send(SettingsAction.Input.SelectMode(AppMode.ONLINE))
      }
      credentialField("Server address").performTextReplacement("https://typed.example")
      credentialField("Key").performTextReplacement("typed-token")
      waitForIdle()

      // A phone that rotates crosses the border between the layouts, and each shows Settings in its own way.
      screen.wideLayout = true
      recreate(screen)

      credentialField("Server address").assertTextContains("https://typed.example")
      assertEquals("typed-token", screen.features.settings.state.value.editToken)
      assertEquals(AppMode.ONLINE, screen.features.settings.state.value.appMode)
    }

  @Test
  fun `when the window changes its width or the screen is recreated then the editor of a held text stays over the held changes`() =
    lifetimeTest(AppMode.ONLINE) { screen ->
      val online = screen.fakes.journals.of(AppMode.ONLINE)
      val change = PutThought("change", note.id, "a long text", note.writtenAt, base = note.text)
      val tooLong = Unsent(change, madeAt = note.writtenAt, error = buildJsonObject { put("code", "too_long") })
      runOnUiThread { online.view.update { it.copy(unsent = listOf(tooLong)) } }
      onNodeWithText("Show").performClick()
      onNodeWithText("Edit").performClick()
      onNode(hasSetTextAction()).performTextReplacement("a shorter text")
      online.isWritten = false

      screen.wideLayout = true
      waitForIdle()
      onNodeWithText("Save").performClick()
      waitForIdle()
      assertEquals(listOf("replace change"), online.calls)

      recreate(screen)
      onNodeWithText("Save").performClick()
      waitForIdle()
      assertEquals(listOf("replace change", "replace change"), online.calls)
    }

  @Test
  fun `when a mode was chosen and the screen is recreated then the features stay and nothing is loaded again`() =
    lifetimeTest(AppMode.NOT_SELECTED) { screen ->
      chooseMode(screen, AppMode.OFFLINE)
      val features = screen.features
      val loadsBefore = screen.fakes.journals.told()
      assertEquals(listOf("enter NOT_SELECTED", "enter OFFLINE"), loadsBefore)

      recreate(screen)

      assertEquals(loadsBefore, screen.fakes.journals.told())
      assertSame(features, screen.features)
    }

  @Test
  fun `when the screen is recreated during a save then one memo is created and the editor closes`() =
    lifetimeTest(AppMode.OFFLINE) { screen ->
      val gate = CompletableDeferred<Unit>()
      val offline = screen.fakes.journals.of(AppMode.OFFLINE)
      offline.gate = gate
      runOnUiThread { screen.features.feed.send(FeedAction.CreateDialog.ShowCreateDialog) }
      onNode(hasSetTextAction()).performTextInput("a new memo")
      onNodeWithText("Create").performClick()
      waitForIdle()

      recreate(screen)
      onNodeWithText("Create").assertIsDisplayed()

      runOnUiThread { gate.complete(Unit) }
      waitForIdle()

      onNodeWithText("Create").assertDoesNotExist()
      assertEquals(listOf("a new memo"), offline.sent.map { (command, _) -> assertIs<PutThought>(command).text })
    }

  @Test
  fun `when Settings send a mode change while no screen is shown then the next screen follows it`() =
    lifetimeTest(AppMode.ONLINE) { screen ->
      val features = screen.features
      runOnUiThread { features.openSettings() }
      remove(screen)
      runOnUiThread {
        features.settings.send(SettingsAction.Input.SelectMode(AppMode.OFFLINE))
        features.settings.send(SettingsAction.SaveAndLogs.Save)
      }
      assertEquals(AppMode.OFFLINE, screen.fakes.modes.storedMode)
      assertEquals(AppMode.ONLINE, features.app.state.value.appMode)

      show(screen)

      assertSame(features, screen.features)
      assertEquals(AppMode.OFFLINE, features.app.state.value.appMode)
      assertEquals(OFFLINE_OWNER, features.feed.state.value.owner)
    }

  @Test
  fun `when another account connects then its habits and numbers take the place of the old ones`() =
    lifetimeTest(AppMode.ONLINE) { screen ->
      // The statistics are calculated on another thread, and `waitForIdle` does not wait for it.
      val allDone = SuccessRate(completed = 1, total = 1)
      val halfDone = SuccessRate(completed = 1, total = 2)
      waitUntil(timeoutMillis = 5_000) { allDone in numbersOf(screen).map { it.successRate } }

      connectAnotherAccountInSettings(screen)

      onNodeWithText("Exercise").assertDoesNotExist()
      waitUntil(timeoutMillis = 5_000) { halfDone in numbersOf(screen).map { it.successRate } }
      assertFalse(allDone in numbersOf(screen).map { it.successRate })
      assertEquals(setOf(newAccount.lists), numbersOf(screen).map { it.lists }.toSet())
      onNodeWithText("Reading").assertExists()
    }

  @Test
  fun `when Settings connect another account while no screen is shown then no frame shows an old memo and only the new text stays`() =
    lifetimeTest(AppMode.ONLINE) { screen ->
      val features = screen.features
      leaveTextsAndOpenFeed(screen)

      finishWithoutScreen(screen, { dropGate = it }) { connectAnotherAccountInSettings(screen) }
      assertEquals("token-2", screen.fakes.credentials.stored.token)

      showWithoutOldNote(screen)

      assertSame(features, screen.features)
      assertNewMemoTextAndServerMemo(screen)
    }

  @Test
  fun `when Settings renew the token of the same user while no screen is shown then a closed edit opens with its memo`() =
    lifetimeTest(AppMode.ONLINE) { screen ->
      leaveTextsAndOpenFeed(screen)

      finishWithoutScreen(screen, { connectionGate = it }) { connectInSettings(screen) }
      assertEquals("token-2", screen.fakes.credentials.stored.token)
      show(screen)

      assertEquals(listOf("enter ONLINE", "endPass", "enter ONLINE"), screen.fakes.journals.told())
      runOnUiThread { screen.features.feed.send(FeedAction.EditDialog.ShowEditDialog(note, screen.features.feed.state.value.owner)) }
      waitForIdle()
      onNode(hasSetTextAction()).assertTextContains("a changed note")
    }

  @Test
  fun `when the stored pair cannot be read then the next screen shows the loading state for one frame and then the feed`() =
    lifetimeTest(AppMode.ONLINE) { screen ->
      val features = screen.features
      runOnUiThread { features.app.send(AppAction.Navigation.SelectScreen(Screen.FEED)) }
      remove(screen)
      screen.fakes.credentials.save(Credentials(baseUrl = "", token = ""))

      assertEquals(listOf(0), framesWith(screen, hasTestTag(AppShellTestTags.LOADING_SCREEN)))

      assertSame(features, screen.features)
      onNodeWithText("an old note").assertExists()
    }

  @Test
  fun `when Settings switch Offline to Online while no screen is shown then no frame shows a local memo and only the new text stays`() =
    lifetimeTest(AppMode.OFFLINE) { screen ->
      val features = screen.features
      leaveTextsAndOpenFeed(screen)

      finishWithoutScreen(screen, { dropGate = it }) { connectAnotherAccountInSettings(screen) }
      assertEquals(AppMode.ONLINE, screen.fakes.modes.storedMode)

      showWithoutOldNote(screen)

      assertSame(features, screen.features)
      assertNewMemoTextAndServerMemo(screen)
    }

  @Test
  fun `when Settings saved an address with spaces and a slash then a recreation keeps the features and shows no loading state`() =
    lifetimeTest(AppMode.ONLINE) { screen ->
      val features = screen.features
      runOnUiThread {
        features.openSettings()
        features.settings.send(SettingsAction.Input.UpdateBaseUrl(" https://vibits.example/ "))
        features.settings.send(SettingsAction.Input.UpdateToken(" token-2 "))
        features.settings.send(SettingsAction.SaveAndLogs.Save)
      }
      waitForIdle()
      assertEquals(Credentials("https://vibits.example/", "token-2"), screen.fakes.credentials.stored)
      val loadsBefore = screen.fakes.journals.told()
      remove(screen)

      assertEquals(emptyList(), framesWith(screen, hasTestTag(AppShellTestTags.LOADING_SCREEN)))

      assertSame(features, screen.features)
      assertEquals(loadsBefore, screen.fakes.journals.told())
    }

  @Test
  fun `when a reset ends while no screen is shown then the next screen is the mode choice and the old journal is never drawn`() =
    lifetimeTest(AppMode.OFFLINE) { screen ->
      val old = screen.features
      runOnUiThread {
        old.app.send(AppAction.Navigation.SelectScreen(Screen.FEED))
        old.openSettings()
        old.settings.send(SettingsAction.Reset.RequestReset)
      }
      waitForIdle()
      onNodeWithText("an old note").assertExists()
      remove(screen)
      runOnUiThread { old.settings.send(SettingsAction.Reset.ConfirmReset(everything = false)) }
      assertEquals(AppMode.NOT_SELECTED, screen.fakes.modes.storedMode)

      showWithoutOldNote(screen)

      assertEquals(1, screen.graph.resetAppCalls)
      onNodeWithTag(ModeSelectionTestTags.OFFLINE_CARD).assertExists()
      assertReplaced(old, screen)
    }

  @Test
  fun `when Demo is chosen on empty stores then the new features run in Demo and load the list`() =
    lifetimeTest(AppMode.NOT_SELECTED, account = Credentials(baseUrl = "", token = "")) { screen ->
      val old = screen.features

      chooseMode(screen, AppMode.DEMO)

      assertReplaced(old, screen)
      assertEquals(AppMode.DEMO, screen.features.app.state.value.appMode)
      assertEquals(listOf("enter NOT_SELECTED", "enter DEMO"), screen.fakes.journals.told())
      assertEquals(listOf(note), screen.features.feed.state.value.journal.thoughts)
    }

  @Test
  fun `when Online is chosen after a checked login then the new features have the new account and load the list`() =
    lifetimeTest(AppMode.NOT_SELECTED, account = Credentials(baseUrl = "", token = "")) { screen ->
      val old = screen.features

      connectOnStartScreen(screen)

      assertReplaced(old, screen)
      assertOnlineWithNewAccount(screen)
    }

  @Test
  fun `when the screen goes after Online was stored but before the choice arrived then the next one has new features in Online`() =
    lifetimeTest(AppMode.NOT_SELECTED, account = Credentials(baseUrl = "", token = "")) { screen ->
      val old = screen.features
      screen.fakes.connectedGate = CompletableDeferred()
      connectOnStartScreen(screen)
      assertEquals(AppMode.ONLINE, screen.fakes.modes.storedMode)
      assertSame(old, screen.features)

      recreate(screen)

      assertReplaced(old, screen)
      assertOnlineWithNewAccount(screen)
    }

  @Test
  fun `when the screen is recreated while Settings check another account then the new screen shows the journal of that account only`() =
    lifetimeTest(AppMode.ONLINE) { screen ->
      val features = screen.features
      runOnUiThread { features.app.send(AppAction.Navigation.SelectScreen(Screen.FEED)) }
      waitForIdle()
      onNodeWithText("an old note").assertExists()
      val check = CompletableDeferred<Unit>()
      screen.fakes.connectionGate = check
      askForAnotherAccountInSettings(screen)

      recreate(screen)
      assertEquals("token-1", screen.fakes.credentials.stored.token)
      runOnUiThread { check.complete(Unit) }
      waitForIdle()
      dropTheCopy(screen)

      assertSame(features, screen.features)
      assertEquals("token-2", screen.fakes.credentials.stored.token)
      onNodeWithText("a note of the new account").assertExists()
      onNodeWithText("an old note").assertDoesNotExist()
      assertEquals(1, screen.fakes.connectionChecks)
    }

  @Test
  fun `when the screen is recreated while Settings ask about the copy of another account then the question is displayed again`() =
    lifetimeTest(AppMode.ONLINE) { screen ->
      askForAnotherAccountInSettings(screen)

      recreate(screen)

      onNodeWithTag(OTHER_DATA_TEST_TAG).assertIsDisplayed()
    }

  @Test
  fun `when the app is reset then the old features stop and the next screen starts with new ones`() =
    lifetimeTest(AppMode.OFFLINE) { screen ->
      val old = screen.features

      runOnUiThread {
        old.openSettings()
        old.settings.send(SettingsAction.Reset.RequestReset)
        old.settings.send(SettingsAction.Reset.ConfirmReset(everything = false))
      }
      waitForIdle()

      assertEquals(1, screen.graph.resetAppCalls)
      onNodeWithTag(ModeSelectionTestTags.OFFLINE_CARD).assertExists()
      assertReplaced(old, screen)
      assertEquals(AppMode.NOT_SELECTED, screen.features.app.state.value.appMode)
    }

  @Test
  fun `when a mode was chosen and only the settings are reset then the old offline data is offered again`() =
    lifetimeTest(AppMode.NOT_SELECTED, account = Credentials(baseUrl = "", token = "")) { screen ->
      screen.fakes.oldOfflineData.look = { true }
      recreate(screen)
      onNodeWithTag(ModeSelectionTestTags.OLD_DATA_BUTTON).assertIsDisplayed()
      chooseMode(screen, AppMode.OFFLINE)
      onNodeWithTag(ModeSelectionTestTags.OLD_DATA_BUTTON).assertDoesNotExist()

      runOnUiThread {
        screen.features.settings.send(SettingsAction.Reset.RequestReset)
        screen.features.settings.send(SettingsAction.Reset.ConfirmReset(everything = false))
      }
      waitForIdle()

      assertEquals(1, screen.graph.resetAppCalls)
      onNodeWithTag(ModeSelectionTestTags.OLD_DATA_BUTTON).assertIsDisplayed()
    }

  @Test
  fun `when a reset leaves something behind then the mode screen says so and the next one takes it`() =
    lifetimeTest(AppMode.OFFLINE) { screen ->
      screen.fakes.offlineData.onDelete = { error("disk full") }
      val old = screen.features

      resetEverything(screen)

      assertEquals(AppMode.NOT_SELECTED, screen.fakes.modes.storedMode)
      onNodeWithTag(ModeSelectionTestTags.OFFLINE_CARD).assertExists()
      onNodeWithText(RESET_FAILED).assertIsDisplayed()
      onNodeWithText("an old note").assertDoesNotExist()
      assertReplaced(old, screen)
      assertEquals("token-1", screen.fakes.credentials.stored.token)
      onNodeWithTag(ModeSelectionTestTags.QUICK_ONLINE_DIALOG).assertDoesNotExist()

      recreate(screen)
      onNodeWithText(RESET_FAILED).assertIsDisplayed()
      onNodeWithTag(ModeSelectionTestTags.QUICK_ONLINE_DIALOG).assertDoesNotExist()

      screen.fakes.offlineData.onDelete = {}
      onNodeWithTag(ModeSelectionTestTags.OFFLINE_BUTTON).performClick()
      waitForIdle()
      onNodeWithText(RESET_FAILED).assertDoesNotExist()
      resetEverything(screen)

      assertEquals(2, screen.graph.resetAppCalls)
      onNodeWithTag(ModeSelectionTestTags.OFFLINE_CARD).assertExists()
      onNodeWithText(RESET_FAILED).assertDoesNotExist()
    }

  @Test
  fun `when the reset cannot take the mode away then Settings say so and the app stays as it was`() =
    lifetimeTest(AppMode.OFFLINE) { screen ->
      screen.fakes.modes.forgetFailure = IllegalStateException("disk full")
      val old = screen.features

      resetEverything(screen)

      assertSame(old, screen.features)
      assertEquals(AppMode.OFFLINE, screen.fakes.modes.storedMode)
      assertEquals(0, screen.fakes.offlineData.deletions)
      assertEquals(0, screen.graph.resetAppCalls)
      onNodeWithText(RESET_FAILED).assertExists()
      onNodeWithTag(ModeSelectionTestTags.OFFLINE_CARD).assertDoesNotExist()
    }

  @Test
  fun `when the screen is recreated while a reset runs then no mode can be chosen until it has ended`() =
    lifetimeTest(AppMode.ONLINE) { screen ->
      screen.fakes.dropGate = CompletableDeferred()
      resetEverything(screen)
      assertEquals(AppMode.NOT_SELECTED, screen.fakes.modes.storedMode)
      remove(screen)

      assertEquals(emptyList(), framesWith(screen, hasTestTag(ModeSelectionTestTags.OFFLINE_CARD)))

      runOnUiThread { screen.fakes.dropGate.complete(Unit) }
      waitForIdle()
      assertEquals(1, screen.graph.resetAppCalls)
      onNodeWithTag(ModeSelectionTestTags.OFFLINE_CARD).assertExists()
    }

  @Test
  fun `when the screen is recreated on the last step of the onboarding then the new habit is on the home screen`() =
    lifetimeTest(AppMode.OFFLINE, onboardingCompleted = false) { screen ->
      createHabitInOnboarding(screen)

      recreate(screen)

      // The statistics are calculated on another thread, and `waitForIdle` does not wait for it.
      waitUntilAtLeastOneExists(hasText("Exercise"), timeoutMillis = 5_000)
      onNodeWithText("No habits configured yet.").assertDoesNotExist()
      onNodeWithText("Exercise").assertExists()
      assertEquals(listOf(exercise), screen.features.feed.state.value.journal.lists)
    }

  @Test
  fun `when the onboarding has written the habit then the journal is not asked to read it`() =
    lifetimeTest(AppMode.OFFLINE, onboardingCompleted = false) { screen ->
      val offline = screen.fakes.journals.of(AppMode.OFFLINE)
      val callsBefore = offline.calls.toList()

      createHabitInOnboarding(screen)

      assertEquals(callsBefore, offline.calls)
    }

  private fun numbersOf(screen: TestScreen): Collection<CachedActivity> = screen.features.habits.state.value.activityDataCache.values

  private fun ComposeUiTest.resetEverything(screen: TestScreen) {
    runOnUiThread {
      screen.features.openSettings()
      screen.features.settings.send(SettingsAction.Reset.RequestReset)
      screen.features.settings.send(SettingsAction.Reset.ConfirmReset(everything = true))
    }
    waitForIdle()
  }

  /** Ends on the last step of the onboarding. The journal has [exercise] from the moment of the write, not before. */
  private fun ComposeUiTest.createHabitInOnboarding(screen: TestScreen) {
    onNodeWithText("Maybe later").assertExists()
    val write = CompletableDeferred<Unit>()
    val offline = screen.fakes.journals.of(AppMode.OFFLINE)
    offline.gate = write
    val onboarding = screen.graph.shown.onboarding
    runOnUiThread {
      listOf(
        OnboardingAction.Navigation.Continue,
        OnboardingAction.Preset.SelectPreset("exercise", "Exercise"),
        OnboardingAction.Navigation.Continue,
      ).forEach(onboarding::send)
    }
    waitForIdle()
    assertTrue(onboarding.state.value.isCreatingHabit)

    runOnUiThread {
      screen.fakes.show(AppMode.OFFLINE, journal(lists = listOf(exercise)))
      write.complete(Unit)
    }
    waitForIdle()
    val (list, owner) = offline.sent.single()
    assertEquals(exercise.habits to OFFLINE_OWNER, (list as PutHabitList).habits to owner)
    assertEquals(OnboardingStep.Success, onboarding.state.value.currentStep)
  }

  private fun ComposeUiTest.connectOnStartScreen(screen: TestScreen) {
    runOnUiThread {
      listOf(
        ModeSelectionAction.Dialog.Show,
        ModeSelectionAction.Input.UpdateBaseUrl("https://new.example"),
        ModeSelectionAction.Input.UpdateToken("token-2"),
        ModeSelectionAction.Validation.Submit,
      ).forEach(screen.graph.shown.modeSelection::send)
    }
    waitForIdle()
  }

  private fun assertOnlineWithNewAccount(screen: TestScreen) {
    assertEquals(AppMode.ONLINE, screen.features.app.state.value.appMode)
    assertEquals(Credentials("https://new.example", "token-2"), screen.features.knownCredentials)
    assertEquals(listOf("enter NOT_SELECTED", "endPass", "enter ONLINE"), screen.fakes.journals.told())
    assertEquals(listOf(note), screen.features.feed.state.value.journal.thoughts)
  }

  private fun ComposeUiTest.connectAnotherAccountInSettings(screen: TestScreen) {
    askForAnotherAccountInSettings(screen)
    dropTheCopy(screen)
  }

  private fun ComposeUiTest.dropTheCopy(screen: TestScreen) {
    runOnUiThread { screen.features.settings.send(SettingsAction.Connection.ConfirmDiscard) }
    waitForIdle()
  }

  private fun ComposeUiTest.askForAnotherAccountInSettings(screen: TestScreen) {
    screen.fakes.serverAccount = "bob"
    val journals = screen.fakes.journals
    journals.onEnter = { mode ->
      journals.of(AppMode.ONLINE).view.update { it.copy(journal = newAccount, owner = "bob") }
      journals.current.value = journals.of(mode)
    }
    connectInSettings(screen)
  }

  private fun ComposeUiTest.connectInSettings(screen: TestScreen) {
    runOnUiThread {
      screen.features.openSettings()
      screen.features.settings.send(SettingsAction.Input.SelectMode(AppMode.ONLINE))
      screen.features.settings.send(SettingsAction.Input.UpdateToken("token-2"))
      screen.features.settings.send(SettingsAction.SaveAndLogs.Save)
    }
    waitForIdle()
  }

  /** A new memo and a changed old one, both in closed editors. */
  private fun ComposeUiTest.leaveTextsAndOpenFeed(screen: TestScreen) {
    runOnUiThread {
      screen.features.app.send(AppAction.Navigation.SelectScreen(Screen.FEED))
      screen.features.feed.send(FeedAction.EditDialog.ShowEditDialog(note, screen.features.feed.state.value.owner))
    }
    onNode(hasSetTextAction()).performTextReplacement("a changed note")
    runOnUiThread {
      screen.features.feed.send(FeedAction.EditDialog.CloseEditDialog)
      screen.features.feed.send(FeedAction.CreateDialog.ShowCreateDialog)
    }
    onNode(hasSetTextAction()).performTextInput("a half written memo")
    runOnUiThread { screen.features.feed.send(FeedAction.CreateDialog.CloseCreateDialog) }
    waitForIdle()
    onNodeWithText("an old note").assertExists()
  }

  /** [connect] starts on the screen, and what [hold] holds back comes when the screen is gone. */
  private fun ComposeUiTest.finishWithoutScreen(
    screen: TestScreen,
    hold: AppFakes.(CompletableDeferred<Unit>) -> Unit,
    connect: () -> Unit,
  ) {
    val answer = CompletableDeferred<Unit>()
    screen.fakes.hold(answer)
    connect()
    remove(screen)
    runOnUiThread { answer.complete(Unit) }
    waitForIdle()
  }

  private fun ComposeUiTest.showWithoutOldNote(screen: TestScreen) = assertEquals(emptyList(), framesWith(screen, hasText("an old note")))

  /** Looks at every frame, because what waits for the next screen is handled after its first one. */
  private fun ComposeUiTest.framesWith(
    screen: TestScreen,
    matcher: SemanticsMatcher,
  ): List<Int> {
    mainClock.autoAdvance = false
    screen.isShown = true
    val frames =
      (0 until FRAMES_AFTER_RETURN).filter {
        mainClock.advanceTimeByFrame()
        onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
      }
    mainClock.autoAdvance = true
    waitForIdle()
    return frames
  }

  private fun ComposeUiTest.assertNewMemoTextAndServerMemo(screen: TestScreen) {
    val state = screen.features.feed.state.value
    assertEquals(newAccount, state.journal)
    assertEquals(emptyMap(), state.editDrafts)
    runOnUiThread { screen.features.feed.send(FeedAction.CreateDialog.ShowCreateDialog) }
    waitForIdle()
    onNode(hasSetTextAction()).assertTextContains("a half written memo")
  }

  private fun lifetimeTest(
    mode: AppMode,
    account: Credentials = Credentials(baseUrl = "https://vibits.example", token = "token-1"),
    onboardingCompleted: Boolean = true,
    block: ComposeUiTest.(TestScreen) -> Unit,
  ) = withEnglishLocale {
    runWideUiTest {
      val fakes = AppFakes(mode, account, onboardingCompleted)
      val records = journal(lists = listOf(exercise), days = listOf(day("$today", "exercise")), thoughts = listOf(note))
      AppMode.entries.forEach { fakes.show(it, if (onboardingCompleted) records else emptyJournal) }
      val screen = TestScreen(TestFeaturesGraph(fakes))
      try {
        setContent {
          if (screen.isShown) {
            VibitsTheme(wideLayout = screen.wideLayout) { TestAppRoot(screen.graph) }
          }
        }
        waitForIdle()
        block(screen)
      } finally {
        screen.graph.close()
      }
    }
  }

  private fun ComposeUiTest.recreate(screen: TestScreen) {
    remove(screen)
    show(screen)
  }

  private fun ComposeUiTest.remove(screen: TestScreen) {
    screen.isShown = false
    waitForIdle()
  }

  private fun ComposeUiTest.show(screen: TestScreen) {
    screen.isShown = true
    waitForIdle()
  }

  private fun ComposeUiTest.chooseMode(
    screen: TestScreen,
    mode: AppMode,
  ) {
    val modeSelection = screen.graph.shown.modeSelection
    runOnUiThread { modeSelection.send(ModeSelectionAction.Selection.SelectMode(mode)) }
    waitForIdle()
  }

  private fun ComposeUiTest.credentialField(label: String): SemanticsNodeInteraction = onNode(hasSetTextAction() and hasText(label))

  private fun ComposeUiTest.assertReplaced(
    old: AppFeatures,
    screen: TestScreen,
  ) {
    assertNotSame(old, screen.features)
    assertEquals(1, screen.fakes.journals.runningFeeds)
    runOnUiThread { old.feed.send(FeedAction.CreateDialog.ShowCreateDialog) }
    assertFalse(old.feed.state.value.showCreateDialog)
  }

  private class TestScreen(
    val graph: TestFeaturesGraph,
  ) {
    val fakes: AppFakes get() = graph.fakes
    val features: AppFeatures get() = graph.features
    var isShown by mutableStateOf(true)
    var wideLayout by mutableStateOf(false)
  }
}
