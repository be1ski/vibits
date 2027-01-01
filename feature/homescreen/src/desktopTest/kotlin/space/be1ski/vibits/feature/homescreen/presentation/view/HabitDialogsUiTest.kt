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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.habits.domain.habitListOf
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class HabitDialogsUiTest {
  private val monday = LocalDate(2026, 12, 28)
  private val habits = listOf(HabitConfig("gym", "Gym"), HabitConfig("read", "Read"))
  private val day =
    ContributionDay(
      date = monday,
      count = 0,
      totalHabits = 2,
      completionRatio = 0f,
      habitStatuses = habits.map { HabitStatus(it.tag, it.label, done = false) },
      day = null,
      inRange = true,
    )
  private val configMemo =
    Memo("memos/config", "#habits/config\n\nGym | #habits/gym\nRead | #habits/read\n", createTime = Instant.parse("2026-12-20T12:00:00Z"))
  private val list = habitListOf(configMemo)

  private val openDay = HabitsAction.Editor.OpenEditor(day, habits, owner = "offline")
  private val daySave = listOf(openDay, HabitsAction.Editor.ToggleHabit("gym", true), HabitsAction.Editor.ConfirmEditor)
  private val openList = HabitsAction.Config.OpenConfigDialog(journal(lists = listOf(list)), owner = "offline", list)
  private val listSave =
    listOf(openList, HabitsAction.Config.SaveConfigDialog, HabitsAction.ConfigWarning.CreateNewConfigInstead)
  private val listDelete = listOf(openList, HabitsAction.ConfigDelete.RequestDeleteConfig, HabitsAction.ConfigDelete.ConfirmDeleteConfig)
  private val mark =
    listOf(
      HabitsAction.SingleToggle.RequestSingleHabitToggle(day, "gym", "Gym", habits, owner = "offline"),
      HabitsAction.SingleToggle.ConfirmSingleHabitToggle,
    )

  private val editor = AppShellTestTags.HABIT_EDITOR_DIALOG
  private val listDialog = StatsTestTags.HABITS_CONFIG_DIALOG
  private val markDialog = StatsTestTags.SINGLE_TOGGLE_DIALOG
  private val saves = mapOf(editor to daySave, listDialog to listSave, markDialog to mark)
  private val diskFull = IOException("No space left on device")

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
        "gym",
        longName,
        listOf(HabitConfig("gym", longName)),
        owner = "offline",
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
      mapOf(listDialog to listDelete),
      mapOf("en" to "Couldn't delete the memo. Try again.", "ru" to "Не удалось удалить воспоминание. Попробуйте ещё раз."),
    )

  @Test
  fun `when a new day is saved with nothing selected then the editor asks to select a habit`() =
    assertErrorInEach(
      mapOf(editor to listOf(openDay, HabitsAction.Editor.ConfirmEditor)),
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
      val name = hasText("Gym") and hasAnyAncestor(hasTestTag(listDialog))
      onNode(name).assert(SemanticsMatcher.expectValue(SemanticsProperties.IsEditable, true))

      send(graph, listSave.drop(1))

      onNode(name).assert(SemanticsMatcher.expectValue(SemanticsProperties.IsEditable, false))
    }

  @Test
  fun `when Save is clicked twice while the first save runs then one memo is written`() =
    realFeatures("en") { graph ->
      val write = CompletableDeferred<Unit>()
      graph.fakes.createMemoGate = write
      send(graph, listOf(openList.copy(list = null), HabitsAction.Config.UpdateHabitLabel("habit_0", "Weights")))

      repeat(2) { onNodeWithText("Save").performClick() }
      waitForIdle()
      runOnUiThread { write.complete(Unit) }
      waitForIdle()
      onNodeWithTag(listDialog).assertDoesNotExist()

      assertEquals(1, graph.fakes.enteredCreateMemoCalls)
      assertEquals(
        "#habits/config\n\nWeights | #habits/gym | #4CAF50\nRead | #habits/read | #4CAF50\n",
        graph.fakes.repository.lastCreatedContent,
      )
      val (command, owner) = graph.journal.sent.single()
      assertEquals("offline", owner)
      assertEquals(listOf("gym" to "Weights", "read" to "Read"), assertIs<PutHabitList>(command).habits.map { it.id to it.label })
    }

  @Test
  fun `when the account becomes known after the start then a dialog opened later names it`() =
    unknownAccountTest { graph, answer ->
      runOnUiThread { answer.complete(Unit) }
      waitForIdle()

      assertDialogNamesTheAccount(graph)
    }

  /** As a check of a new token does it that ends before the connection. */
  @Test
  fun `when the account becomes known in the settings and they are closed then a dialog opened later names it`() =
    unknownAccountTest { graph, _ ->
      runOnUiThread { graph.features.openSettings() }
      waitForIdle()
      graph.fakes.accounts.save(OnlineAccount("https://memos.example", graph.fakes.user))
      runOnUiThread { graph.features.settings.send(SettingsAction.Dialog.Dismiss) }
      waitForIdle()

      assertDialogNamesTheAccount(graph)
    }

  /** The app in Online when its first load and its statistics are finished and the server has not said yet whose data it is. */
  private fun unknownAccountTest(block: ComposeUiTest.(graph: TestFeaturesGraph, answer: CompletableDeferred<Unit>) -> Unit) =
    withEnglishLocale {
      runWideUiTest {
        val answer = CompletableDeferred<Unit>()
        val fakes = AppFakes(AppMode.ONLINE)
        fakes.repository.cachedMemosResult = listOf(configMemo)
        fakes.engine.performSyncResult = SyncResult.Success(listOf(configMemo), conflicts = emptyList())
        fakes.accounts.clear()
        fakes.connectionGate = answer
        val graph = TestFeaturesGraph(fakes)
        try {
          setContent { VibitsTheme(wideLayout = true) { TestAppRoot(graph) } }
          waitUntil(timeoutMillis = 10_000) {
            graph.features.habits.state.value.lastSucceededPrewarmRevision == graph.features.memos.state.value.memosRevision
          }
          waitForIdle()
          block(graph, answer)
        } finally {
          graph.close()
        }
      }
    }

  private fun ComposeUiTest.assertDialogNamesTheAccount(graph: TestFeaturesGraph) {
    onNodeWithContentDescription("Habits config").performClick()
    waitForIdle()

    val owner = graph.features.habits.state.value.dialogOwner
    assertEquals(graph.journal.ownerIn(AppMode.ONLINE), owner)
    assertTrue(owner.orEmpty().contains("users/alice"), "$owner")
  }

  @Test
  fun `when the warning about an existing list is shown then it lies above the list and takes the clicks`() =
    shownState(HabitsState(showConfigDialog = true, showEditConfigWarning = true, openedList = list)) { recorded ->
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

  @Test
  fun `when the details do not fit into a low window then the line about the newest list is still visible`() =
    shownState(HabitsState(showEditConfigWarning = true, replacedListDate = monday), height = 330) {
      val inWarning = hasAnyAncestor(hasTestTag(StatsTestTags.EDIT_CONFIG_WARNING_DIALOG))
      onNode(hasText("Details") and inWarning).performClick()

      val line = onNodeWithText("The newest config is from Dec 28, 2026: this one replaces it.").fetchSemanticsNode()
      assertEquals(line.size.height.toFloat(), line.boundsInRoot.height, "the visible height of the line")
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
      val graph = TestFeaturesGraph(AppFakes(AppMode.OFFLINE).apply { repository.cachedMemosResult = listOf(configMemo) })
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
    height: Int = 700,
    block: ComposeUiTest.(recorded: () -> List<HabitsAction>) -> Unit,
  ) = withEnglishLocale {
    runDesktopComposeUiTest(width = 900, height = height) {
      val appState = AppState(appMode = AppMode.OFFLINE, selectedScreen = screen, periodStartDate = monday)
      val features = testFeatures(appState, MemosState(initialDataLoaded = true), habitsState)
      setVibitsAppForTest(features, today = { monday }, clock = { monday }, wideLayout = true)
      waitForIdle()
      block { (features.habits as RecordingFeature).actions }
    }
  }
}
