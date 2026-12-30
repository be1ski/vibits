package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.DeleteConfirmation
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class HabitDialogsUiTest {
  private val monday = LocalDate(2026, 12, 28)
  private val habits = listOf(HabitConfig("#habits/gym", "Gym"), HabitConfig("#habits/read", "Read"))
  private val day =
    ContributionDay(
      date = monday,
      count = 0,
      totalHabits = 2,
      completionRatio = 0f,
      habitStatuses = habits.map { HabitStatus(it.tag, it.label, done = false) },
      dailyMemos = emptyList(),
      inRange = true,
    )
  private val dayMemo = Memo("memos/monday", "#habits/daily 2026-12-28\n\n")
  private val configMemo = Memo("memos/config", "#habits/config\n\nGym | #habits/gym\nRead | #habits/read\n")

  private val openDay = HabitsAction.Editor.OpenEditor(day, habits, dayMemo)
  private val daySave = listOf(openDay, HabitsAction.Editor.ToggleHabit("#habits/gym", true), HabitsAction.Editor.ConfirmEditor)
  private val dayDelete = listOf(openDay, HabitsAction.Editor.RequestDelete, HabitsAction.Editor.ConfirmDelete)
  private val openList = HabitsAction.Config.OpenConfigDialog(habits, todayConfigMemo = null, existingMemo = configMemo)
  private val listSave =
    listOf(openList, HabitsAction.Config.SaveConfigDialog, HabitsAction.ConfigWarning.CreateNewConfigInstead)
  private val listDelete = listOf(openList, HabitsAction.ConfigDelete.RequestDeleteConfig, HabitsAction.ConfigDelete.ConfirmDeleteConfig)
  private val mark =
    listOf(
      HabitsAction.SingleToggle.RequestSingleHabitToggle(day, "#habits/gym", "Gym", habits),
      HabitsAction.SingleToggle.ConfirmSingleHabitToggle,
    )

  private val editor = AppShellTestTags.HABIT_EDITOR_DIALOG
  private val listDialog = StatsTestTags.HABITS_CONFIG_DIALOG
  private val markDialog = StatsTestTags.SINGLE_TOGGLE_DIALOG
  private val saves = mapOf(editor to daySave, listDialog to listSave, markDialog to mark)
  private val diskFull = IOException("No space left on device")

  @Test
  fun `when a day is to be deleted then one dialog asks and says why`() =
    listOf(Screen.HABITS, Screen.STATS, Screen.FEED).forEach { screen ->
      mapOf(
        DeleteConfirmation.NOTHING_LEFT to "No habits selected. The daily entry will be deleted.",
        DeleteConfirmation.DELETE_REQUESTED to
          "Are you sure you want to delete this day's entry? This will permanently remove the tracking post from your memos.",
      ).forEach { (reason, text) ->
        shownState(HabitsState(editorDay = day, memoToDelete = dayMemo, deleteConfirmation = reason), screen) {
          onAllNodesWithText("Delete day?").assertCountEquals(1)
          onAllNodesWithText(text).assertCountEquals(1)
        }
      }
    }

  @Test
  fun `when a save fails then its dialog says it in the language of the app and does not show the exception`() =
    assertErrorInEach(
      saves,
      mapOf("en" to "Couldn't save. Try again.", "ru" to "Не удалось сохранить. Попробуйте ещё раз."),
    )

  @Test
  fun `when the question of the matrix does not fit into a low window then the error under it is still visible`() {
    val longName = List(80) { "stretching" }.joinToString(" ")
    val request =
      HabitsAction.SingleToggle.RequestSingleHabitToggle(
        day,
        "#habits/gym",
        longName,
        listOf(HabitConfig("#habits/gym", longName)),
      )
    realFeatures("en", height = 400) { graph ->
      graph.fakes.repository.createMemoResult = Result.failure(diskFull)

      send(graph, listOf(request, HabitsAction.SingleToggle.ConfirmSingleHabitToggle))

      assertOnlyErrorOf(markDialog, "Couldn't save. Try again.")
      onNode(hasText("Update") and hasAnyAncestor(hasTestTag(markDialog))).assertIsDisplayed()
    }
  }

  @Test
  fun `when a delete fails then its dialog says it in the language of the app and does not show the exception`() =
    assertErrorInEach(
      mapOf(editor to dayDelete, listDialog to listDelete),
      mapOf("en" to "Couldn't delete the memo. Try again.", "ru" to "Не удалось удалить воспоминание. Попробуйте ещё раз."),
    )

  @Test
  fun `when a new day is saved with nothing selected then the editor asks to select a habit`() =
    assertErrorInEach(
      mapOf(editor to listOf(openDay.copy(memoToDelete = null), HabitsAction.Editor.ConfirmEditor)),
      mapOf("en" to "Select at least one habit.", "ru" to "Выберите хотя бы одну привычку."),
    )

  @Test
  fun `when a save runs then only Cancel can be clicked in its dialog`() =
    saves.forEach { (dialog, actions) ->
      realFeatures("en") { graph ->
        val write = CompletableDeferred<Unit>()
        graph.fakes.createMemoGate = write

        send(graph, actions)

        assertEquals(listOf("Cancel"), clickableTexts(dialog), dialog)

        runOnUiThread { write.complete(Unit) }
        waitForIdle()

        onNodeWithTag(dialog).assertDoesNotExist()
      }
    }

  @Test
  fun `when the list of habits is being saved then its names cannot be edited`() =
    realFeatures("en") { graph ->
      graph.fakes.createMemoGate = CompletableDeferred()
      send(graph, listOf(openList))
      onNodeWithText("Gym").assert(SemanticsMatcher.expectValue(SemanticsProperties.IsEditable, true))

      send(graph, listSave.drop(1))

      onNodeWithText("Gym").assert(SemanticsMatcher.expectValue(SemanticsProperties.IsEditable, false))
    }

  @Test
  fun `when Save is clicked twice while the first save runs then one memo is written`() =
    realFeatures("en") { graph ->
      graph.fakes.createMemoGate = CompletableDeferred()
      send(graph, listOf(openList.copy(existingMemo = null), HabitsAction.Config.UpdateHabitLabel("habit_0", "Weights")))

      repeat(2) { onNodeWithText("Save").performClick() }
      waitForIdle()

      assertEquals(1, graph.fakes.enteredCreateMemoCalls)
    }

  @Test
  fun `when the warning about an existing list is shown then it lies above the list and takes the clicks`() =
    shownState(HabitsState(showConfigDialog = true, showEditConfigWarning = true, editingConfigMemo = configMemo)) { recorded ->
      onNodeWithTag(listDialog).assertExists()
      val inWarning = hasAnyAncestor(hasTestTag(StatsTestTags.EDIT_CONFIG_WARNING_DIALOG))

      listOf("Cancel", "Edit anyway", "Create new config (recommended)").forEach {
        onNode(hasText(it) and hasClickAction() and inWarning).performClick()
      }

      assertEquals(
        listOf(
          HabitsAction.ConfigWarning.DismissEditConfigWarning,
          HabitsAction.ConfigWarning.ConfirmEditExistingConfig,
          HabitsAction.ConfigWarning.CreateNewConfigInstead,
        ),
        recorded().filter { it is HabitsAction.ConfigWarning || it is HabitsAction.Config },
      )
    }

  /** Each of [dialogs] shows the line of the language after its actions, over a repository that can neither create nor delete. */
  private fun assertErrorInEach(
    dialogs: Map<String, List<HabitsAction>>,
    lines: Map<String, String>,
  ) = lines.forEach { (language, line) ->
    dialogs.forEach { (dialog, actions) ->
      realFeatures(language) { graph ->
        graph.fakes.repository.createMemoResult = Result.failure(diskFull)
        graph.fakes.repository.deleteMemoResult = Result.failure(diskFull)

        send(graph, actions)

        assertOnlyErrorOf(dialog, line)
      }
    }
  }

  private fun ComposeUiTest.assertOnlyErrorOf(
    dialog: String,
    line: String,
  ) {
    onNode(hasText(line) and hasAnyAncestor(hasTestTag(dialog))).assertIsDisplayed()
    onAllNodesWithText(line).assertCountEquals(1)
    onNode(hasText("No space left on device", substring = true)).assertDoesNotExist()
  }

  /** A read-only text field can still be clicked to select its text. */
  private fun ComposeUiTest.clickableTexts(dialog: String): List<String?> {
    val isTextField = SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)
    return onAllNodes(hasClickAction() and isEnabled() and !isTextField and hasAnyAncestor(hasTestTag(dialog)))
      .fetchSemanticsNodes()
      .map { node ->
        node.config
          .getOrElse(SemanticsProperties.Text) { emptyList() }
          .firstOrNull()
          ?.text
      }
  }

  private fun ComposeUiTest.send(
    graph: TestFeaturesGraph,
    actions: List<HabitsAction>,
  ) = actions.forEach { action ->
    runOnUiThread { graph.features.habits.send(action) }
    waitForIdle()
  }

  private fun realFeatures(
    language: String,
    height: Int = 700,
    block: ComposeUiTest.(TestFeaturesGraph) -> Unit,
  ) = withLocale(language) {
    runDesktopComposeUiTest(width = 900, height = height) {
      val graph = TestFeaturesGraph(AppFakes(AppMode.OFFLINE))
      try {
        setContent { VibitsTheme(wideLayout = true) { TestAppRoot(graph) } }
        waitForIdle()
        block(graph)
      } finally {
        graph.close()
      }
    }
  }

  private fun shownState(
    habitsState: HabitsState,
    screen: Screen = Screen.HABITS,
    block: ComposeUiTest.(recorded: () -> List<HabitsAction>) -> Unit,
  ) = withEnglishLocale {
    runWideUiTest {
      val appState = AppState(appMode = AppMode.OFFLINE, selectedScreen = screen, periodStartDate = monday)
      val features = testFeatures(appState, MemosState(initialDataLoaded = true), habitsState)
      setVibitsAppForTest(features, today = { monday }, clock = { monday }, wideLayout = true)
      waitForIdle()
      block { (features.habits as RecordingFeature).actions }
    }
  }
}
