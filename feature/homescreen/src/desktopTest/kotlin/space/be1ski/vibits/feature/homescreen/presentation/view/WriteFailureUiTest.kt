package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import kotlinx.coroutines.CompletableDeferred
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class WriteFailureUiTest {
  private val milk = thought("Buy milk", "2026-11-30T12:00:00Z")

  @Test
  fun `when a delete fails then the line is translated`() =
    mapOf(
      "en" to "Couldn't delete the memo. Try again.",
      "ru" to "Не удалось удалить воспоминание. Попробуйте ещё раз.",
    ).forEach { (language, line) ->
      writeTest(language) { graph, journal ->
        journal.isWritten = false

        send(graph, FeedAction.Crud.DeleteThought(milk, OFFLINE_OWNER))

        onNodeWithText(line).assertExists()
      }
    }

  @Test
  fun `when a save fails after its dialog was closed then the line says so`() =
    writeTest("en") { graph, journal ->
      val gate = CompletableDeferred<Unit>()
      journal.gate = gate
      journal.isWritten = false
      send(graph, FeedAction.CreateDialog.ShowCreateDialog)
      send(graph, FeedAction.CreateDialog.UpdateCreateContent("Call mom"))
      send(graph, FeedAction.CreateDialog.ConfirmCreateDialog)
      send(graph, FeedAction.CreateDialog.DismissCreateDialog)
      onNodeWithText("Create").assertDoesNotExist()

      runOnUiThread { gate.complete(Unit) }
      waitForIdle()

      onNodeWithText("Create").assertDoesNotExist()
      onNodeWithText("Couldn't save the memo. Try again.").assertExists()
    }

  @Test
  fun `when a failed delete is repeated without a server and works then the line is gone`() =
    writeTest("en") { graph, journal ->
      journal.isWritten = false
      send(graph, FeedAction.Crud.DeleteThought(milk, OFFLINE_OWNER))
      onNodeWithText("Couldn't delete the memo. Try again.").assertExists()

      journal.isWritten = true
      send(graph, FeedAction.Crud.DeleteThought(milk, OFFLINE_OWNER))

      onNodeWithText("Couldn't delete the memo. Try again.").assertDoesNotExist()
    }

  private fun ComposeUiTest.send(
    graph: TestFeaturesGraph,
    action: FeedAction,
  ) {
    runOnUiThread { graph.features.feed.send(action) }
    waitForIdle()
  }

  private fun writeTest(
    language: String,
    block: ComposeUiTest.(TestFeaturesGraph, FakeJournalRepository) -> Unit,
  ) = withLocale(language) {
    runWideUiTest {
      val graph = TestFeaturesGraph(AppFakes(AppMode.OFFLINE))
      val journal = graph.fakes.journals.of(AppMode.OFFLINE)
      graph.fakes.show(AppMode.OFFLINE, journal(thoughts = listOf(milk)))
      try {
        setContent { VibitsTheme(wideLayout = true) { TestAppRoot(graph) } }
        waitForIdle()
        block(graph, journal)
      } finally {
        graph.close()
      }
    }
  }
}
