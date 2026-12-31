package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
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
import space.be1ski.vibits.feature.memos.presentation.view.FeedTestTags
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class ReloadOnReturnUiTest {
  private val today = currentLocalDate()
  private val timeZone = TimeZoneContext.System.currentTimeZone()
  private val note = noonMemo("memos/1", "an old note", today, timeZone)
  private val noteFromPhone = noonMemo("memos/2", "written on the phone", today, timeZone)
  private val habits = noonMemo("memos/config", "#habits/config\n\nExercise | #habits/exercise", today, timeZone)
  private val conflict = conflictAbout("memos/1")
  private val textField = hasSetTextAction()

  @Test
  fun `when the app comes back 60 seconds after the first load then it syncs once and shows the new list`() =
    returnTest { screen ->
      runOnUiThread { screen.features.app.send(AppAction.Navigation.SelectScreen(Screen.FEED)) }
      screen.serve(listOf(noteFromPhone, note))

      comeBack(screen, after = 60.seconds)

      assertEquals(2, screen.syncs, "the start and the return")
      onNodeWithText("written on the phone").assertIsDisplayed()
    }

  @Test
  fun `when the app comes back 59 seconds after the first load then it does not sync`() =
    returnTest { screen ->
      comeBack(screen, after = 59.seconds)

      assertEquals(1, screen.syncs, "only the start")
    }

  @Test
  fun `when the app comes back in Offline then it does not sync`() =
    returnTest(mode = AppMode.OFFLINE) { screen ->
      comeBack(screen, after = 60.seconds)

      assertEquals(0, screen.syncs)
    }

  @Test
  fun `when a return brings another text of the memo being edited then the typed text stays and Save starts from the opened memo`() =
    returnTest { screen ->
      val newerNote = note.copy(content = "a newer note")
      runOnUiThread { screen.features.memos.send(MemosAction.EditDialog.ShowEditDialog(note)) }
      onNode(textField).performTextReplacement("a typed text")
      screen.serve(listOf(newerNote))

      comeBack(screen, after = 60.seconds)

      assertEquals(listOf(newerNote), screen.memosState.memos)
      onNode(textField).assertTextContains("a typed text")
      onNodeWithText("Save").performClick()
      waitForIdle()
      assertEquals(listOf(note to "a typed text"), screen.fakes.updates.toList())
    }

  @Test
  fun `when a return brings another habit list while the settings are open then the typed name stays`() =
    returnTest(memos = listOf(habits)) { screen ->
      val newerHabits = habits.copy(content = habits.content + "\nReading | #habits/reading")
      runOnUiThread {
        screen.features.habits.send(
          HabitsAction.Config.OpenConfigDialog(
            listOf(HabitConfig("#habits/exercise", "Exercise")),
            todayConfigMemo = habits,
          ),
        )
      }
      onNode(textField).performTextReplacement("Running")
      screen.serve(listOf(newerHabits))

      comeBack(screen, after = 60.seconds)

      assertEquals(listOf(newerHabits), screen.memosState.memos)
      onNodeWithTag(StatsTestTags.HABITS_CONFIG_DIALOG).assertExists()
      onNode(textField).assertTextContains("Running")
    }

  /** A Web tab that another one has put aside: it is stopped, but its last picture stays. */
  @Test
  fun `when the features are stopped under a screen that stays then a return neither syncs nor starts new ones`() =
    listOf(true, false).forEach { isStopped ->
      returnTest { screen ->
        if (isStopped) runOnUiThread { screen.graph.reset() }

        comeBack(screen, after = 60.seconds)

        assertEquals(if (isStopped) 1 else 2, screen.syncs, "stopped: $isStopped")
        assertEquals(if (isStopped) 0 else 1, screen.fakes.runningMemosFeatures, "stopped: $isStopped")
      }
    }

  @Test
  fun `when a return brings another number of conflicts then the open question waits for them and the answer is about them`() {
    val brought = listOf(conflict.copy(serverMemo = note), conflictAbout("memos/2"))
    returnTest(conflicts = listOf(conflict)) { screen ->
      assertAnswerWaitsForReturn(screen, SyncResult.Success(listOf(note), brought))

      onNodeWithText("2 conflicts detected").assertIsDisplayed()
      onNodeWithText("Keep local").performClick()
      waitForIdle()

      assertEquals(
        listOf(brought to ConflictChoice.KEEP_LOCAL),
        screen.fakes.engine.answers
          .toList(),
      )
    }
  }

  @Test
  fun `when a return fails before it looked at the changes then the open question can be answered again`() =
    returnTest(conflicts = listOf(conflict)) { screen ->
      assertAnswerWaitsForReturn(screen, SyncResult.Error(exception = null, memos = null, conflicts = null))

      onNodeWithText("1 conflict detected").assertIsDisplayed()
      onNodeWithText("Keep server").performClick()
      waitForIdle()

      assertEquals(
        listOf(listOf(conflict) to ConflictChoice.KEEP_SERVER),
        screen.fakes.engine.answers
          .toList(),
      )
    }

  private fun ComposeUiTest.assertAnswerWaitsForReturn(
    screen: ReturnScreen,
    result: SyncResult,
  ) {
    onNodeWithTag(FeedTestTags.SYNC_CONFLICT_DIALOG).assertIsDisplayed()
    val gate = CompletableDeferred<Unit>()
    screen.fakes.syncGate = gate
    screen.fakes.engine.performSyncResult = result

    comeBack(screen, after = 60.seconds)

    assertEquals(2, screen.syncs, "the start and the return")
    onNodeWithText("Keep local").assertIsNotEnabled()
    onNodeWithText("Keep server").assertIsNotEnabled()
    onNodeWithText("Cancel").assertIsEnabled()

    runOnUiThread { gate.complete(Unit) }
    waitForIdle()

    onNodeWithText("Keep local").assertIsEnabled()
    onNodeWithText("Keep server").assertIsEnabled()
  }

  private fun conflictAbout(memoName: String) =
    SyncConflict(
      operation = SyncOperation(id = "op of $memoName", type = SyncOperationType.UPDATE, memoName = memoName, content = "local"),
      operationIds = setOf("op of $memoName"),
      localMemo = null,
      serverMemo = null,
    )

  private fun ComposeUiTest.comeBack(
    screen: ReturnScreen,
    after: Duration,
  ) {
    runOnUiThread { screen.lifecycleOwner.lifecycle.currentState = Lifecycle.State.STARTED }
    waitForIdle()
    screen.fakes.clock.move(after)
    runOnUiThread { screen.lifecycleOwner.lifecycle.currentState = Lifecycle.State.RESUMED }
    waitForIdle()
  }

  /** The app with [memos] on the device and on the server, after its first load. */
  private fun returnTest(
    mode: AppMode = AppMode.ONLINE,
    memos: List<Memo> = listOf(note),
    conflicts: List<SyncConflict> = emptyList(),
    block: ComposeUiTest.(ReturnScreen) -> Unit,
  ) = withEnglishLocale {
    runCompactUiTest {
      val screen = ReturnScreen(mode)
      screen.serve(memos, conflicts)
      try {
        setContent {
          CompositionLocalProvider(LocalLifecycleOwner provides screen.lifecycleOwner) {
            VibitsTheme(wideLayout = false) { TestAppRoot(screen.graph) }
          }
        }
        waitForIdle()
        assertEquals(memos, screen.memosState.memos)
        block(screen)
      } finally {
        screen.graph.close()
      }
    }
  }

  internal class ReturnScreen(
    mode: AppMode,
  ) {
    val fakes = AppFakes(mode)
    val graph = TestFeaturesGraph(fakes)
    val lifecycleOwner = ResumedLifecycleOwner()
    val features: AppFeatures get() = graph.features
    val memosState: MemosState get() = features.memos.state.value

    /** The syncs that started, also those that still wait for their answer. */
    val syncs: Int get() = fakes.calls.count { it.startsWith("sync") }

    /** The fake engine does not store what it brings. */
    fun serve(
      memos: List<Memo>,
      conflicts: List<SyncConflict> = emptyList(),
    ) {
      fakes.repository.cachedMemosResult = memos
      fakes.engine.performSyncResult = SyncResult.Success(memos, conflicts)
    }
  }
}
