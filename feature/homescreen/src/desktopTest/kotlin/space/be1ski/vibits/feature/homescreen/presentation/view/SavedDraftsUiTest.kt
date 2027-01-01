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
import kotlinx.coroutines.flow.update
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.feature.feed.di.FeedDependencies
import space.be1ski.vibits.feature.feed.di.createFeedFeature
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.testJournals
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.journal.domain.unreadView
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val DRAFTS_KEY = "memo_drafts"
private const val TOO_LONG = 100_001
private const val SKIP_ONBOARDING = "Maybe later"

private typealias SavedState = Map<String, List<Any?>>

@OptIn(ExperimentalTestApi::class)
class SavedDraftsUiTest {
  private val today = currentLocalDate()
  private val note = thought("an old note", noon("$today"))
  private val newerNote = note.copy(text = "a newer note")

  /** The onboarding still looks for a list among the memos. */
  private val listMemo = Memo(content = "#habits/config\n\nExercise | #habits/exercise | #4CAF50")
  private val editor = hasSetTextAction()

  @Test
  fun `when the process died with the new memo editor open then it shows its text and a closed edit draft opens with its memo`() =
    draftsTest { screen ->
      send(screen, FeedAction.EditDialog.ShowEditDialog(note, screen.feedState.owner))
      onNode(editor).performTextReplacement("a changed note")
      send(screen, FeedAction.EditDialog.CloseEditDialog)
      typeNewMemo(screen, "a half written memo")
      val saved = save(screen)
      screen.fakes.show(AppMode.OFFLINE, journal(thoughts = listOf(newerNote)))

      startNewProcess(screen, saved)

      onNode(editor).assertTextContains("a half written memo")
      send(screen, FeedAction.CreateDialog.DismissCreateDialog)
      assertEquals(listOf(newerNote), screen.feedState.journal.thoughts)
      send(screen, FeedAction.EditDialog.ShowEditDialog(newerNote, screen.feedState.owner))
      onNode(editor).assertTextContains("a changed note")
      assertEquals(note, screen.feedState.editDialogThought)
    }

  @Test
  fun `when the process died with an edit open then the editor shows its text and keeps the memo it started from`() =
    draftsTest { screen ->
      send(screen, FeedAction.EditDialog.ShowEditDialog(note, screen.feedState.owner))
      onNode(editor).performTextReplacement("a changed note")
      waitForIdle()
      val saved = save(screen)
      screen.fakes.show(AppMode.OFFLINE, journal(thoughts = listOf(newerNote)))

      startNewProcess(screen, saved)

      onNode(editor).assertTextContains("a changed note")
      assertEquals(listOf(newerNote), screen.feedState.journal.thoughts)
      assertEquals(note, screen.feedState.editDialogThought)
    }

  @Test
  fun `when the process died and the next one starts with another account then its thought of the same id opens with its own text`() =
    draftsTest(AppMode.ONLINE) { screen ->
      send(screen, FeedAction.EditDialog.ShowEditDialog(note, screen.feedState.owner))
      onNode(editor).performTextReplacement("a changed note")
      send(screen, FeedAction.EditDialog.CloseEditDialog)
      typeNewMemo(screen, "a half written memo")
      val saved = save(screen)
      val otherNote = note.copy(text = "a note of the other account")
      screen.fakes.show(AppMode.ONLINE, journal(thoughts = listOf(otherNote)))
      screen.fakes.journals
        .of(AppMode.ONLINE)
        .view
        .update { it.copy(owner = "bob") }

      startNewProcess(screen, saved)

      onNode(editor).assertTextContains("a half written memo")
      send(screen, FeedAction.CreateDialog.DismissCreateDialog)
      send(screen, FeedAction.EditDialog.ShowEditDialog(otherNote, "bob"))
      onNode(editor).assertTextContains("a note of the other account")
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
          screen.features.feed.send(FeedAction.CreateDialog.UpdateCreateContent("ab"))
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
      send(screen, FeedAction.EditDialog.ShowEditDialog(note, screen.feedState.owner))
      onNode(editor).performTextReplacement("a deleted text")
      waitForIdle()

      val saved = clearUndoAndStop(screen)

      assertEquals("a deleted text", restore(saved).waitingEdits?.open?.text)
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
      screen.offline.gate = gate
      typeNewMemo(screen, "a new memo")
      onNodeWithText("Create").performClick()
      waitForIdle()
      val saved = save(screen)
      assertEquals("a new memo", restore(saved).createDialogContent)
      runOnUiThread { gate.complete(Unit) }
      waitForIdle()

      recreate(screen, saved)

      assertNoDraft(screen)
      assertEquals(1, screen.offline.sent.size)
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
      send(screen, FeedAction.CreateDialog.ShowCreateDialog)
      send(screen, FeedAction.CreateDialog.UpdateCreateContent("an old text"))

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
      send(screen, FeedAction.CreateDialog.UpdateCreateContent("a".repeat(TOO_LONG)))

      startNewProcess(screen, save(screen))

      assertNoDraft(screen)
    }

  @Test
  fun `when the process died during a save then the editor is editable and nothing is written`() =
    draftsTest { screen ->
      val journal = StartedWrites(screen.offline)
      screen.fakes.journals.onEnter = {
        screen.fakes.journals.current.value = journal
      }
      runOnUiThread { screen.fakes.journals.enter(AppMode.OFFLINE) }
      screen.offline.gate = CompletableDeferred()
      typeNewMemo(screen, "a new memo")
      onNodeWithText("Create").performClick()
      waitForIdle()
      assertEquals(1, journal.count)

      startNewProcess(screen, save(screen))

      onNodeWithText("Create").assertIsEnabled()
      onNode(editor).performTextReplacement("a changed memo")
      waitForIdle()
      assertEquals("a changed memo", screen.feedState.createDialogContent)
      assertEquals(1, journal.count)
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
      val online = screen.fakes.journals.of(AppMode.ONLINE)
      online.view.value = unreadView.copy(state = SyncState.NoConnection, passEndedAt = screen.fakes.clock.now())

      startNewProcess(screen, save(screen))

      onNodeWithTag(AppShellTestTags.FIRST_LOAD_FAILURE).assertExists()
      onNode(editor).assertDoesNotExist()

      onNodeWithText("Retry").performClick()
      waitForIdle()
      assertEquals(listOf("synchronize"), online.calls)
      runOnUiThread { screen.fakes.show(AppMode.ONLINE, journal(thoughts = listOf(note))) }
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
      val loadsBefore = screen.fakes.journals.told()

      recreate(screen, save(screen))

      onNode(editor).assertTextContains("a half written memo")
      onNodeWithText(SKIP_ONBOARDING).assertDoesNotExist()
      assertEquals(loadsBefore, screen.fakes.journals.told())
    }

  @Test
  fun `when the onboarding was skipped and the process died then the restored editor is not covered`() =
    draftsTest(onboardingCompleted = false) { screen ->
      skipOnboarding()
      typeNewMemo(screen, "a half written memo")
      val checksBefore = screen.fakes.repository.cachedMemosCalls

      startNewProcess(screen, save(screen))

      onNode(editor).assertTextContains("a half written memo")
      onNodeWithText(SKIP_ONBOARDING).assertDoesNotExist()
      assertEquals(checksBefore, screen.fakes.repository.cachedMemosCalls)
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
    draftsTest(onboardingCompleted = false, storedMemos = listOf(listMemo)) { screen ->
      assertEquals(1, screen.fakes.repository.cachedMemosCalls)

      repeat(2) { recreate(screen, save(screen)) }

      assertEquals(1, screen.fakes.repository.cachedMemosCalls)
    }

  @Test
  fun `when the habit list was deleted and the screen is recreated then the open editor is not covered by the onboarding`() =
    draftsTest(onboardingCompleted = false, storedMemos = listOf(listMemo)) { screen ->
      screen.fakes.repository.cachedMemosResult = emptyList()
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
    storedMemos: List<Memo> = emptyList(),
    block: DesktopComposeUiTest.(TestScreen) -> Unit,
  ) = withEnglishLocale {
    runWideUiTest {
      val fakes = AppFakes(mode, onboardingCompleted = onboardingCompleted)
      fakes.repository.cachedMemosResult = storedMemos
      fakes.show(mode, journal(thoughts = listOf(note)))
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
    action: FeedAction,
  ) {
    runOnUiThread { screen.features.feed.send(action) }
    waitForIdle()
  }

  private fun ComposeUiTest.typeNewMemo(
    screen: TestScreen,
    text: String,
  ) {
    send(screen, FeedAction.CreateDialog.ShowCreateDialog)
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
    assertEquals(0, screen.fakes.journals.runningFeeds)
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
    assertFalse(screen.feedState.showCreateDialog)
    assertEquals("", screen.feedState.createDialogContent)
    assertNull(save(screen)[DRAFTS_KEY])
  }

  private fun AppFeatures.confirmReset() {
    openSettings()
    settings.send(SettingsAction.Reset.RequestReset)
    settings.send(SettingsAction.Reset.ConfirmReset(everything = false))
  }

  private fun restore(saved: SavedState): FeedState =
    createFeedFeature(FeedDependencies(testJournals(), newId = { "id" }, FakeClock()), saved.drafts()).state.value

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
    val feedState: FeedState get() = features.feed.state.value
    val offline: FakeJournalRepository get() = fakes.journals.of(AppMode.OFFLINE)

    fun chooseOffline() = graph.shown.modeSelection.send(ModeSelectionAction.Selection.SelectMode(AppMode.OFFLINE))
  }
}

/** Counts the writes as they begin: [journal] records one only when it has ended. */
private class StartedWrites(
  private val journal: JournalRepository,
) : JournalRepository by journal {
  var count = 0

  override suspend fun send(
    command: Command,
    owner: String?,
  ): Boolean {
    count++
    return journal.send(command, owner)
  }
}

private fun registryOf(saved: SavedState) = SaveableStateRegistry(restoredValues = saved, canBeSaved = { true })
