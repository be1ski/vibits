package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.homescreen.presentation.noonMemo
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.restoreDrafts
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

private const val DRAFTS_KEY = "memo_drafts"
private const val TOO_LONG = 100_001
private const val SKIP_ONBOARDING = "Maybe later"

private typealias SavedState = Map<String, List<Any?>>

@OptIn(ExperimentalTestApi::class)
class SavedDraftsUiTest {
  private val today = currentLocalDate()
  private val timeZone = TimeZoneContext.System.currentTimeZone()
  private val note = noonMemo("memos/1", "an old note", today, timeZone)
  private val newerNote = note.copy(content = "a newer note")
  private val habits = noonMemo("memos/config", "#habits/config\n\nExercise | #habits/exercise | #4CAF50", today, timeZone)
  private val alice = ServerUser("users/alice", createTime = Instant.parse("2026-01-01T10:00:00Z"))
  private val editor = hasSetTextAction()

  @Test
  fun `when the process died with the new memo editor open then it shows its text and a closed edit draft opens with its memo`() =
    draftsTest { screen ->
      send(screen, MemosAction.EditDialog.ShowEditDialog(note))
      onNode(editor).performTextReplacement("a changed note")
      send(screen, MemosAction.EditDialog.CloseEditDialog)
      typeNewMemo(screen, "a half written memo")
      screen.fakes.repository.cachedMemosResult = listOf(newerNote)

      startNewProcess(screen, save(screen))

      onNode(editor).assertTextContains("a half written memo")
      send(screen, MemosAction.CreateDialog.DismissCreateDialog)
      assertEquals(listOf(newerNote), screen.memosState.memos)
      send(screen, MemosAction.EditDialog.ShowEditDialog(newerNote))
      onNode(editor).assertTextContains("a changed note")
      assertEquals(note, screen.memosState.editDialogMemo)
    }

  @Test
  fun `when the process died with an edit open then the editor shows its text and keeps the memo it started from`() =
    draftsTest { screen ->
      send(screen, MemosAction.EditDialog.ShowEditDialog(note))
      onNode(editor).performTextReplacement("a changed note")
      screen.fakes.repository.cachedMemosResult = listOf(newerNote)

      startNewProcess(screen, save(screen))

      onNode(editor).assertTextContains("a changed note")
      assertEquals(listOf(newerNote), screen.memosState.memos)
      assertEquals(note, screen.memosState.editDialogMemo)
    }

  @Test
  fun `when the process died and the next one starts with another server then its memo of the same name opens with its own text`() =
    assertEditStaysWithItsAccount(Credentials("https://other.example", "token-2"), alice)

  @Test
  fun `when the process died and the next one starts with another user of the server then the memo opens with its own text`() =
    assertEditStaysWithItsAccount(Credentials("https://memos.example", "token-2"), alice.copy(name = "users/bob"))

  @Test
  fun `when the process died and the next one starts with a new user of the same name then the memo opens with its own text`() =
    assertEditStaysWithItsAccount(
      Credentials("https://memos.example", "token-2"),
      alice.copy(createTime = Instant.parse("2026-06-01T10:00:00Z")),
    )

  private fun assertEditStaysWithItsAccount(
    next: Credentials,
    nextUser: ServerUser,
  ) = draftsTest(AppMode.ONLINE) { screen ->
    screen.fakes.accounts.save(OnlineAccount("https://memos.example", alice))
    send(screen, MemosAction.EditDialog.ShowEditDialog(note))
    onNode(editor).performTextReplacement("a changed note")
    send(screen, MemosAction.EditDialog.CloseEditDialog)
    typeNewMemo(screen, "a half written memo")
    val saved = save(screen)
    val otherNote = note.copy(content = "a note of the other account")
    screen.fakes.credentials.save(next)
    screen.fakes.accounts.save(OnlineAccount(next.baseUrl, nextUser))
    screen.fakes.repository.cachedMemosResult = listOf(otherNote)
    screen.fakes.engine.performSyncResult = SyncResult.Success(listOf(otherNote), conflicts = emptyList())

    startNewProcess(screen, saved)

    onNode(editor).assertTextContains("a half written memo")
    send(screen, MemosAction.CreateDialog.DismissCreateDialog)
    send(screen, MemosAction.EditDialog.ShowEditDialog(otherNote))
    onNode(editor).assertTextContains("a note of the other account")
  }

  @Test
  fun `when an edit restored after the process died is saved in Demo and its memo is gone then the feed has the new text`() =
    draftsTest(AppMode.DEMO) { screen ->
      send(screen, MemosAction.EditDialog.ShowEditDialog(note))
      onNode(editor).performTextReplacement("a changed note")
      // Demo makes its memos anew in every process.
      val newMemo = noonMemo("memos/2", "a memo of the new process", today, timeZone)
      screen.fakes.repository.cachedMemosResult = listOf(newMemo)
      startNewProcess(screen, save(screen))
      assertEquals(listOf(newMemo), screen.memosState.memos)

      onNodeWithText("Save").performClick()
      waitForIdle()
      onNode(editor).assertDoesNotExist()
      runOnUiThread { screen.features.app.send(AppAction.Navigation.SelectScreen(Screen.FEED)) }
      waitForIdle()

      onNodeWithText("a changed note").assertExists()
      onNodeWithText("a memo of the new process").assertExists()
    }

  @Test
  fun `when the restored state is saved again before any frame then the saved string is the same`() =
    draftsTest { screen ->
      typeNewMemo(screen, "a half written memo")
      val saved = save(screen)
      var unread: Any? = null
      var savedAgain: SavedState = emptyMap()
      screen.onApplied = {
        unread = screen.registry.consumeRestored(DRAFTS_KEY)
        savedAgain = screen.registry.performSave()
      }

      startNewProcess(screen, saved)

      assertNull(unread)
      assertEquals(saved.drafts(), savedAgain.drafts())
    }

  @Test
  fun `when a letter is typed and the state is saved in the same call on the main thread then the letter is in it`() =
    draftsTest { screen ->
      typeNewMemo(screen, "a")

      val saved =
        runOnUiThread {
          screen.features.memos.send(MemosAction.CreateDialog.UpdateCreateContent("ab"))
          screen.registry.performSave()
        }

      assertEquals("ab", restore(saved).createDialogContent)
    }

  @Test
  fun `when a deleted text of a new memo is brought back by undo and the app stops before the next frame then the text is saved`() =
    draftsTest { screen ->
      typeNewMemo(screen, "a deleted text")

      val saved = clearUndoAndStop(screen)

      assertEquals("a deleted text", restore(saved).createDialogContent)
    }

  @Test
  fun `when a deleted text of an edit is brought back by undo and the app stops before the next frame then the text is saved`() =
    draftsTest { screen ->
      send(screen, MemosAction.EditDialog.ShowEditDialog(note))
      onNode(editor).performTextReplacement("a deleted text")
      waitForIdle()

      val saved = clearUndoAndStop(screen)

      assertEquals("a deleted text", restore(saved).editDialogContent)
    }

  @Test
  fun `when the screen is recreated in a live process then the live text wins over the saved one`() =
    draftsTest { screen ->
      typeNewMemo(screen, "the saved text")
      val saved = save(screen)
      onNode(editor).performTextReplacement("the live text")
      waitForIdle()

      recreate(screen, saved)

      onNode(editor).assertTextContains("the live text")
    }

  @Test
  fun `when a memo was saved before the recreation then its text does not come back`() =
    draftsTest { screen ->
      val gate = CompletableDeferred<Unit>()
      screen.fakes.createMemoGate = gate
      typeNewMemo(screen, "a new memo")
      onNodeWithText("Create").performClick()
      waitForIdle()
      val saved = save(screen)
      assertEquals("a new memo", restore(saved).createDialogContent)
      runOnUiThread { gate.complete(Unit) }
      waitForIdle()

      recreate(screen, saved)

      assertNoDraft(screen)
      assertEquals(1, screen.fakes.enteredCreateMemoCalls)
    }

  @Test
  fun `when the screen is recreated, the app reset and a mode chosen then no old text is back`() =
    draftsTest { screen ->
      typeNewMemo(screen, "an old text")
      recreate(screen, save(screen))
      onNode(editor).assertTextContains("an old text")

      runOnUiThread { screen.features.confirmReset() }
      waitForIdle()
      assertEquals(1, screen.graph.resetAppCalls)
      assertNoDraft(screen)

      recreate(screen, save(screen))
      assertNoDraft(screen)

      runOnUiThread { screen.chooseOffline() }
      waitForIdle()
      assertEquals(AppMode.OFFLINE, screen.fakes.modes.storedMode)
      assertNoDraft(screen)

      recreate(screen, save(screen))
      assertNoDraft(screen)
    }

  @Test
  fun `when the state is saved right after a reset, before the next frame, then it holds no draft`() =
    draftsTest { screen ->
      typeNewMemo(screen, "an old text")

      val saved = saveBeforeNextFrame(screen) { screen.features.confirmReset() }
      assertEquals(1, screen.graph.resetAppCalls)

      startNewProcess(screen, saved)
      assertNoDraft(screen)
    }

  @Test
  fun `when the state is saved right after a mode choice, before the next frame, then it holds no draft`() =
    draftsTest(AppMode.NOT_SELECTED) { screen ->
      // No screen offers an editor before a mode is chosen, so the text comes from an action.
      send(screen, MemosAction.CreateDialog.ShowCreateDialog)
      send(screen, MemosAction.CreateDialog.UpdateCreateContent("an old text"))

      val saved = saveBeforeNextFrame(screen) { screen.chooseOffline() }
      assertEquals(AppMode.OFFLINE, screen.fakes.modes.storedMode)

      startNewProcess(screen, saved)
      assertNoDraft(screen)
    }

  @Test
  fun `when the text became too long after a recreation and the process died then no old text is back`() =
    draftsTest { screen ->
      typeNewMemo(screen, "an old text")
      recreate(screen, save(screen))
      send(screen, MemosAction.CreateDialog.UpdateCreateContent("a".repeat(TOO_LONG)))

      startNewProcess(screen, save(screen))

      assertNoDraft(screen)
    }

  @Test
  fun `when the process died during a save then the editor is editable and nothing is written`() =
    draftsTest { screen ->
      screen.fakes.createMemoGate = CompletableDeferred()
      typeNewMemo(screen, "a new memo")
      onNodeWithText("Create").performClick()
      waitForIdle()
      assertEquals(1, screen.fakes.enteredCreateMemoCalls)

      startNewProcess(screen, save(screen))

      onNodeWithText("Create").assertIsEnabled()
      onNode(editor).performTextReplacement("a changed memo")
      waitForIdle()
      assertEquals("a changed memo", screen.memosState.createDialogContent)
      assertEquals(1, screen.fakes.enteredCreateMemoCalls)
    }

  @Test
  fun `when the saved string cannot be read then the app starts and the next state is saved and restored`() =
    draftsTest(saved = mapOf(DRAFTS_KEY to listOf("not json"))) { screen ->
      assertNoDraft(screen)
      typeNewMemo(screen, "a half written memo")

      startNewProcess(screen, save(screen))

      onNode(editor).assertTextContains("a half written memo")
    }

  @Test
  fun `when the first load fails after a restore then the editor shows its text after Retry`() =
    draftsTest(AppMode.ONLINE) { screen ->
      typeNewMemo(screen, "a half written memo")
      screen.fakes.repository.cachedMemosResult = emptyList()
      screen.fakes.engine.performSyncResult = SyncResult.Error(exception = null, memos = null, conflicts = null)

      startNewProcess(screen, save(screen))

      onNodeWithTag(AppShellTestTags.FIRST_LOAD_FAILURE).assertExists()
      onNode(editor).assertDoesNotExist()

      screen.fakes.engine.performSyncResult = SyncResult.Success(listOf(note), conflicts = emptyList())
      onNodeWithText("Retry").performClick()
      waitForIdle()

      onNode(editor).assertTextContains("a half written memo")
    }

  @Test
  fun `when the app was reset after the state was saved and the screen is recreated with it then no old text is back`() =
    draftsTest { screen ->
      typeNewMemo(screen, "an old text")
      val saved = save(screen)
      saveBeforeNextFrame(screen) { screen.features.confirmReset() }
      assertEquals(1, screen.graph.resetAppCalls)

      recreate(screen, saved)

      assertNoDraft(screen)
    }

  @Test
  fun `when the onboarding was skipped and the screen is recreated then the open editor stays and nothing is loaded again`() =
    draftsTest(onboardingCompleted = false) { screen ->
      skipOnboarding()
      typeNewMemo(screen, "a half written memo")
      val loadsBefore = screen.fakes.loads()

      recreate(screen, save(screen))

      onNode(editor).assertTextContains("a half written memo")
      onNodeWithText(SKIP_ONBOARDING).assertDoesNotExist()
      assertEquals(loadsBefore, screen.fakes.loads())
    }

  @Test
  fun `when the onboarding was skipped and the process died then the restored editor is not covered`() =
    draftsTest(onboardingCompleted = false) { screen ->
      skipOnboarding()
      typeNewMemo(screen, "a half written memo")
      val readsBefore = screen.fakes.repository.cachedMemosCalls

      startNewProcess(screen, save(screen))

      onNode(editor).assertTextContains("a half written memo")
      onNodeWithText(SKIP_ONBOARDING).assertDoesNotExist()
      // The new memos feature reads the store, the onboarding check does not.
      assertEquals(readsBefore + 1, screen.fakes.repository.cachedMemosCalls)
    }

  @Test
  fun `when the onboarding was skipped and the app starts without a saved state then the onboarding is shown again`() =
    draftsTest(onboardingCompleted = false) { screen ->
      skipOnboarding()

      startNewProcess(screen, emptyMap())

      onNodeWithText(SKIP_ONBOARDING).assertExists()
    }

  @Test
  fun `when the mode goes from Offline to Online and back after a skipped onboarding then the onboarding is shown again`() =
    draftsTest(onboardingCompleted = false) { screen ->
      skipOnboarding()

      for (mode in listOf(AppMode.ONLINE, AppMode.OFFLINE)) {
        runOnUiThread {
          screen.features.openSettings()
          screen.features.settings.send(SettingsAction.Input.SelectMode(mode))
          screen.features.settings.send(SettingsAction.SaveAndLogs.Save)
        }
        waitForIdle()
        assertEquals(mode, screen.features.app.state.value.appMode)
      }

      onNodeWithText(SKIP_ONBOARDING).assertExists()
    }

  @Test
  fun `when the app is reset after a skipped onboarding and Offline is chosen then the onboarding is shown again`() =
    draftsTest(onboardingCompleted = false) { screen ->
      skipOnboarding()

      runOnUiThread { screen.features.confirmReset() }
      waitForIdle()
      runOnUiThread { screen.chooseOffline() }
      waitForIdle()

      onNodeWithText(SKIP_ONBOARDING).assertExists()
    }

  @Test
  fun `when the screen is recreated after a reset with an older state and Offline is chosen then the onboarding is shown again`() =
    draftsTest(onboardingCompleted = false) { screen ->
      skipOnboarding()
      val saved = save(screen)
      saveBeforeNextFrame(screen) { screen.features.confirmReset() }

      recreate(screen, saved)
      runOnUiThread { screen.chooseOffline() }
      waitForIdle()

      onNodeWithText(SKIP_ONBOARDING).assertExists()
    }

  @Test
  fun `when a habit list is stored and the screen is recreated twice then the onboarding check has read the memos once`() =
    draftsTest(onboardingCompleted = false, storedMemos = listOf(habits, note)) { screen ->
      assertEquals(listOf("read"), screen.fakes.calls)
      assertEquals(2, screen.fakes.repository.cachedMemosCalls, "a read of the memos feature and one of the check")

      repeat(2) { recreate(screen, save(screen)) }

      assertEquals(2, screen.fakes.repository.cachedMemosCalls)
    }

  @Test
  fun `when the habit list was deleted and the screen is recreated then the open editor is not covered by the onboarding`() =
    draftsTest(onboardingCompleted = false, storedMemos = listOf(habits, note)) { screen ->
      screen.fakes.repository.cachedMemosResult = listOf(note)
      typeNewMemo(screen, "a half written memo")

      recreate(screen, save(screen))

      onNode(editor).assertTextContains("a half written memo")
      onNodeWithText(SKIP_ONBOARDING).assertDoesNotExist()
    }

  private fun ComposeUiTest.skipOnboarding() {
    onNodeWithText(SKIP_ONBOARDING).performClick()
    waitForIdle()
    onNodeWithText(SKIP_ONBOARDING).assertDoesNotExist()
  }

  private fun draftsTest(
    mode: AppMode = AppMode.OFFLINE,
    saved: SavedState = emptyMap(),
    onboardingCompleted: Boolean = true,
    storedMemos: List<Memo> = listOf(note),
    block: DesktopComposeUiTest.(TestScreen) -> Unit,
  ) = withEnglishLocale {
    runWideUiTest {
      val fakes = AppFakes(mode, onboardingCompleted = onboardingCompleted).apply { repository.cachedMemosResult = storedMemos }
      val screen = TestScreen(fakes, saved)
      try {
        setContent {
          if (screen.isShown) {
            CompositionLocalProvider(
              LocalSaveableStateRegistry provides screen.registry,
              LocalLifecycleOwner provides screen.lifecycleOwner,
            ) {
              VibitsTheme(wideLayout = false) { TestAppRoot(screen.graph) }
              // Applied together with the root and after it
              DisposableEffect(Unit) {
                screen.onApplied()
                onDispose {}
              }
            }
          }
        }
        waitForIdle()
        block(screen)
      } finally {
        screen.graph.close()
      }
    }
  }

  private fun ComposeUiTest.send(
    screen: TestScreen,
    action: MemosAction,
  ) {
    runOnUiThread { screen.features.memos.send(action) }
    waitForIdle()
  }

  private fun ComposeUiTest.typeNewMemo(
    screen: TestScreen,
    text: String,
  ) {
    send(screen, MemosAction.CreateDialog.ShowCreateDialog)
    onNode(editor).performTextInput(text)
    waitForIdle()
  }

  /** The text comes back, the app stops and its state is saved in one call, so the state cannot learn of the undo by a frame. */
  private fun DesktopComposeUiTest.clearUndoAndStop(screen: TestScreen): SavedState {
    onNode(editor).performTextClearance()
    waitForIdle()
    var saved: SavedState = emptyMap()
    inOneCall {
      pressUndo()
      screen.lifecycleOwner.lifecycle.currentState = Lifecycle.State.CREATED
      saved = screen.registry.performSave()
    }
    return saved
  }

  /** The handlers of the screen hear of what [act] did, but no frame comes before the state is saved. */
  private fun ComposeUiTest.saveBeforeNextFrame(
    screen: TestScreen,
    act: () -> Unit,
  ): SavedState {
    val old = screen.features
    mainClock.autoAdvance = false
    val saved =
      runOnUiThread {
        act()
        mainClock.scheduler.runCurrent()
        screen.registry.performSave()
      }
    assertEquals(0, screen.fakes.runningMemosFeatures)
    assertSame(old, screen.features)
    mainClock.autoAdvance = true
    return saved
  }

  private fun ComposeUiTest.save(screen: TestScreen): SavedState = runOnUiThread { screen.registry.performSave() }

  private fun ComposeUiTest.recreate(
    screen: TestScreen,
    saved: SavedState,
  ) {
    screen.isShown = false
    waitForIdle()
    screen.registry = registryOf(saved)
    screen.isShown = true
    waitForIdle()
  }

  private fun ComposeUiTest.startNewProcess(
    screen: TestScreen,
    saved: SavedState,
  ) {
    screen.isShown = false
    waitForIdle()
    screen.graph.close()
    screen.graph = TestFeaturesGraph(screen.fakes)
    recreate(screen, saved)
  }

  private fun ComposeUiTest.assertNoDraft(screen: TestScreen) {
    assertFalse(screen.memosState.showCreateDialog)
    assertEquals("", screen.memosState.createDialogContent)
    assertNull(save(screen)[DRAFTS_KEY])
  }

  private fun AppFeatures.confirmReset() {
    openSettings()
    settings.send(SettingsAction.Reset.RequestReset)
    settings.send(SettingsAction.Reset.ConfirmReset(everything = false))
  }

  /** In the place of the features of [draftsTest]: Offline. */
  private fun restore(saved: SavedState): MemosState = MemosState(isOfflineMode = true).restoreDrafts(saved.drafts(), user = null)

  private fun SavedState.drafts(): String {
    assertTrue(DRAFTS_KEY in this, "no saved drafts")
    return assertIs<String>(getValue(DRAFTS_KEY).single())
  }

  private class TestScreen(
    val fakes: AppFakes,
    saved: SavedState,
  ) {
    var graph by mutableStateOf(TestFeaturesGraph(fakes))
    var registry by mutableStateOf(registryOf(saved))
    var isShown by mutableStateOf(true)
    var onApplied: () -> Unit = {}
    val lifecycleOwner = ResumedLifecycleOwner()
    val features: AppFeatures get() = graph.features
    val memosState: MemosState get() = features.memos.state.value

    fun chooseOffline() = graph.shown.modeSelection.send(ModeSelectionAction.Selection.SelectMode(AppMode.OFFLINE))
  }
}

private fun registryOf(saved: SavedState) = SaveableStateRegistry(restoredValues = saved, canBeSaved = { true })
