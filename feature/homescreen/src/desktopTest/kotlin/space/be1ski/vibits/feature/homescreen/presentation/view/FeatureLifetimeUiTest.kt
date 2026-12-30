package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.CompletableDeferred
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.minus
import space.be1ski.vibits.core.platform.date.currentLocalDate
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.homescreen.presentation.noonMemo
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.PostFilter
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.view.ModeSelectionTestTags
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingStep
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val FRAMES_AFTER_RETURN = 20

@OptIn(ExperimentalTestApi::class)
class FeatureLifetimeUiTest {
  private val today = currentLocalDate()
  private val timeZone = TimeZoneContext.System.currentTimeZone()
  private val note = noonMemo("memos/1", "an old note", today, timeZone)
  private val habits = noonMemo("memos/config", "#habits/config\n\nExercise | #habits/exercise | #4CAF50", today, timeZone)

  @Test
  fun `when the screen is recreated then the tab, period, filter and open editor with its text stay and nothing is loaded again`() =
    lifetimeTest(AppMode.OFFLINE) { screen ->
      val features = screen.features
      val pastWeek = today.minus(7, DateTimeUnit.DAY)
      runOnUiThread {
        features.app.send(AppAction.TimeRange.SetPeriodStartDate(pastWeek))
        features.app.send(AppAction.Navigation.SelectScreen(Screen.FEED))
        features.memos.send(MemosAction.Loading.ChangePostFilter(PostFilter.REGULAR))
        features.memos.send(MemosAction.CreateDialog.ShowCreateDialog)
      }
      onNode(hasSetTextAction()).performTextInput("a half written memo")
      waitForIdle()
      val loadsBefore = screen.fakes.loads()

      recreate(screen)

      onNode(hasSetTextAction()).assertTextContains("a half written memo")
      assertEquals(Screen.FEED, screen.features.app.state.value.selectedScreen)
      assertEquals(pastWeek, screen.features.app.state.value.periodStartDate)
      assertEquals(PostFilter.REGULAR, screen.features.memos.state.value.activePostFilter)
      assertEquals(loadsBefore, screen.fakes.loads())
      assertSame(features, screen.features)
    }

  @Test
  fun `when the screen is recreated then the open habit editor and the open edit stay`() =
    lifetimeTest(AppMode.OFFLINE) { screen ->
      onNodeWithContentDescription("Track today").performClick()
      onNode(hasText("Exercise") and hasAnyAncestor(hasTestTag(AppShellTestTags.HABIT_EDITOR_DIALOG))).performClick()
      runOnUiThread { screen.features.memos.send(MemosAction.EditDialog.ShowEditDialog(note)) }
      onNode(hasSetTextAction()).performTextReplacement("a changed note")
      waitForIdle()

      recreate(screen)

      onNodeWithTag(AppShellTestTags.HABIT_EDITOR_DIALOG).assertExists()
      assertEquals(
        mapOf("#habits/exercise" to true),
        screen.features.habits.state.value.editorSelections,
      )
      onNode(hasSetTextAction()).assertTextContains("a changed note")
      assertEquals(note, screen.features.memos.state.value.editDialogMemo)
    }

  @Test
  fun `when the screen is recreated then open Settings keep a typed address and token`() =
    lifetimeTest(AppMode.OFFLINE) { screen ->
      runOnUiThread {
        screen.features.openSettings()
        screen.features.settings.send(SettingsAction.Input.SelectMode(AppMode.ONLINE))
      }
      credentialField("Base URL").performTextReplacement("https://typed.example")
      credentialField("Access token").performTextReplacement("typed-token")
      waitForIdle()

      // A phone that rotates crosses the border between the layouts, and each shows Settings in its own way.
      screen.wideLayout = true
      recreate(screen)

      credentialField("Base URL").assertTextContains("https://typed.example")
      assertEquals("typed-token", screen.features.settings.state.value.editToken)
      assertEquals(AppMode.ONLINE, screen.features.settings.state.value.appMode)
    }

  @Test
  fun `when a mode was chosen and the screen is recreated then the features stay and nothing is loaded again`() =
    lifetimeTest(AppMode.NOT_SELECTED) { screen ->
      chooseMode(screen, AppMode.OFFLINE)
      val features = screen.features
      val loadsBefore = screen.fakes.loads()
      assertEquals(1, loadsBefore.first())

      recreate(screen)

      assertEquals(loadsBefore, screen.fakes.loads())
      assertSame(features, screen.features)
    }

  @Test
  fun `when the screen is recreated during a save then one memo is created and the editor closes`() =
    lifetimeTest(AppMode.OFFLINE) { screen ->
      val gate = CompletableDeferred<Unit>()
      screen.fakes.createMemoGate = gate
      screen.fakes.repository.createMemoResult = Result.success(noonMemo("memos/2", "a new memo", today, timeZone))
      runOnUiThread { screen.features.memos.send(MemosAction.CreateDialog.ShowCreateDialog) }
      onNode(hasSetTextAction()).performTextInput("a new memo")
      onNodeWithText("Create").performClick()
      waitForIdle()
      assertEquals(1, screen.fakes.enteredCreateMemoCalls)

      recreate(screen)
      onNodeWithText("Create").assertIsDisplayed()

      runOnUiThread { gate.complete(Unit) }
      waitForIdle()

      onNodeWithText("Create").assertDoesNotExist()
      assertEquals(1, screen.fakes.enteredCreateMemoCalls)
      val memos = screen.features.memos.state.value.memos
      assertEquals(1, memos.count { it.content == "a new memo" })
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
      assertTrue(features.memos.state.value.isOfflineMode)
    }

  @Test
  fun `when a reset ends while no screen is shown then the next screen is the mode choice and the old memos are never drawn`() =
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
      runOnUiThread { old.settings.send(SettingsAction.Reset.ConfirmReset) }
      assertEquals(AppMode.NOT_SELECTED, screen.fakes.modes.storedMode)

      mainClock.autoAdvance = false
      screen.isShown = true
      repeat(FRAMES_AFTER_RETURN) { frame ->
        mainClock.advanceTimeByFrame()
        assertEquals(0, onAllNodesWithText("an old note").fetchSemanticsNodes().size, "old notes in frame $frame")
      }
      mainClock.autoAdvance = true
      waitForIdle()

      assertEquals(1, screen.graph.resetAppCalls)
      onNodeWithTag(ModeSelectionTestTags.OFFLINE_CARD).assertExists()
      assertReplaced(old, screen)
    }

  @Test
  fun `when Demo is chosen on empty stores then the new features run in Demo and load the list`() =
    lifetimeTest(AppMode.NOT_SELECTED, account = Credentials(baseUrl = "", token = "")) { screen ->
      val old = screen.features
      assertEquals(emptyList(), screen.fakes.calls)

      chooseMode(screen, AppMode.DEMO)

      assertReplaced(old, screen)
      assertEquals(AppMode.DEMO, screen.features.app.state.value.appMode)
      assertTrue(screen.features.memos.state.value.isOfflineMode)
      assertEquals(listOf("read"), screen.fakes.calls)
      assertTrue(note in screen.features.memos.state.value.memos)
    }

  @Test
  fun `when Online is chosen after a checked login then the new features have the new account and load the list`() =
    lifetimeTest(AppMode.NOT_SELECTED, account = Credentials(baseUrl = "", token = "")) { screen ->
      val old = screen.features
      screen.fakes.engine.performSyncResult = SyncResult.Success(listOf(note))

      runOnUiThread {
        listOf(
          ModeSelectionAction.Dialog.Show,
          ModeSelectionAction.Input.UpdateBaseUrl("https://new.example"),
          ModeSelectionAction.Input.UpdateToken("token-2"),
          ModeSelectionAction.Validation.Submit,
        ).forEach(screen.graph.shown.modeSelection::send)
      }
      waitForIdle()

      assertReplaced(old, screen)
      assertEquals(AppMode.ONLINE, screen.features.app.state.value.appMode)
      assertEquals("https://new.example", screen.features.memos.state.value.baseUrl)
      assertEquals("token-2", screen.features.memos.state.value.token)
      assertEquals(listOf("read", "sync token-2"), screen.fakes.calls)
      assertEquals(listOf(note), screen.features.memos.state.value.memos)
    }

  @Test
  fun `when the app is reset then the old features stop and the next screen starts with new ones`() =
    lifetimeTest(AppMode.OFFLINE) { screen ->
      val old = screen.features

      runOnUiThread {
        old.openSettings()
        old.settings.send(SettingsAction.Reset.RequestReset)
        old.settings.send(SettingsAction.Reset.ConfirmReset)
      }
      waitForIdle()

      assertEquals(1, screen.graph.resetAppCalls)
      onNodeWithTag(ModeSelectionTestTags.OFFLINE_CARD).assertExists()
      assertReplaced(old, screen)
      assertEquals(AppMode.NOT_SELECTED, screen.features.app.state.value.appMode)
    }

  @Test
  fun `when the screen is recreated on the last step of the onboarding then the new habit is on the home screen`() =
    lifetimeTest(AppMode.OFFLINE, storedMemos = emptyList(), onboardingCompleted = false) { screen ->
      createHabitInOnboarding(screen)

      recreate(screen)

      onNodeWithText("No habits configured yet.").assertDoesNotExist()
      onNodeWithText("Exercise").assertExists()
      assertEquals(listOf(habits), screen.features.memos.state.value.memos)
    }

  @Test
  fun `when the onboarding has written the habit then the stored memos are read once more while it is still open`() =
    lifetimeTest(AppMode.OFFLINE, storedMemos = emptyList(), onboardingCompleted = false) { screen ->
      createHabitInOnboarding(screen)

      assertEquals(listOf("read", "read"), screen.fakes.calls)
      assertEquals(0, screen.fakes.repository.listMemosCalls)
    }

  /** Ends on the last step of the onboarding. The store has [habits] from the moment of the write, not before. */
  private fun ComposeUiTest.createHabitInOnboarding(screen: TestScreen) {
    onNodeWithText("Maybe later").assertExists()
    val write = CompletableDeferred<Unit>()
    screen.fakes.createMemoGate = write
    val onboarding = screen.graph.shown.onboarding
    runOnUiThread {
      listOf(
        OnboardingAction.Navigation.Continue,
        OnboardingAction.Preset.SelectPreset("exercise", "Exercise"),
        OnboardingAction.Navigation.Continue,
      ).forEach(onboarding::send)
    }
    waitForIdle()
    assertEquals(1, screen.fakes.enteredCreateMemoCalls)
    assertEquals(listOf("read"), screen.fakes.calls)

    runOnUiThread {
      screen.fakes.repository.cachedMemosResult = listOf(habits)
      write.complete(Unit)
    }
    waitForIdle()
    val written = screen.fakes.repository.lastCreatedContent
    assertEquals(habits.content, written.trim())
    assertEquals(OnboardingStep.Success, onboarding.state.value.currentStep)
  }

  private fun lifetimeTest(
    mode: AppMode,
    account: Credentials = Credentials(baseUrl = "https://memos.example", token = "token-1"),
    storedMemos: List<Memo> = listOf(habits, note),
    onboardingCompleted: Boolean = true,
    block: ComposeUiTest.(TestScreen) -> Unit,
  ) = withEnglishLocale {
    runWideUiTest {
      val fakes = AppFakes(mode, account, onboardingCompleted).apply { repository.cachedMemosResult = storedMemos }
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
    assertEquals(1, screen.fakes.runningMemosFeatures)
    runOnUiThread { old.memos.send(MemosAction.CreateDialog.ShowCreateDialog) }
    assertFalse(old.memos.state.value.showCreateDialog)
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
