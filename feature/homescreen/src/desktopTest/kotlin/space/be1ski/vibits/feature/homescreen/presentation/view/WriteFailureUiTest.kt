package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import kotlinx.coroutines.CompletableDeferred
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import java.io.IOException
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class WriteFailureUiTest {
  private val memo = Memo(name = "memos/1", content = "Buy milk")
  private val diskFull = IOException("No space left on device")

  @Test
  fun `when a delete fails then the line is translated and the text of the exception is not shown`() =
    mapOf(
      "en" to "Couldn't delete the memo. Try again.",
      "ru" to "Не удалось удалить воспоминание. Попробуйте ещё раз.",
    ).forEach { (language, line) ->
      writeTest(language) { graph ->
        graph.fakes.repository.deleteMemoResult = Result.failure(diskFull)

        send(graph, MemosAction.Crud.DeleteMemo("memos/1"))

        onNodeWithText(line).assertExists()
        onNode(hasText("No space left on device", substring = true)).assertDoesNotExist()
      }
    }

  @Test
  fun `when a save fails after its dialog was closed then the line is translated and the text of the exception is not shown`() =
    writeTest("en") { graph ->
      val gate = CompletableDeferred<Unit>()
      graph.fakes.createMemoGate = gate
      graph.fakes.repository.createMemoResult = Result.failure(diskFull)
      send(graph, MemosAction.CreateDialog.ShowCreateDialog)
      send(graph, MemosAction.CreateDialog.UpdateCreateContent("Call mom"))
      send(graph, MemosAction.CreateDialog.ConfirmCreateDialog)
      send(graph, MemosAction.CreateDialog.DismissCreateDialog)
      onNodeWithText("Create").assertDoesNotExist()

      runOnUiThread { gate.complete(Unit) }
      waitForIdle()

      onNodeWithText("Create").assertDoesNotExist()
      onNodeWithText("Couldn't save the memo. Try again.").assertExists()
      onNode(hasText("No space left on device", substring = true)).assertDoesNotExist()
    }

  @Test
  fun `when a failed delete is repeated without a server and works then the line is gone`() =
    writeTest("en") { graph ->
      graph.fakes.repository.deleteMemoResult = Result.failure(diskFull)
      send(graph, MemosAction.Crud.DeleteMemo("memos/1"))
      onNodeWithText("Couldn't delete the memo. Try again.").assertExists()

      graph.fakes.repository.deleteMemoResult = Result.success(Unit)
      send(graph, MemosAction.Crud.DeleteMemo("memos/1"))

      onNodeWithText("Couldn't delete the memo. Try again.").assertDoesNotExist()
    }

  private fun ComposeUiTest.send(
    graph: TestFeaturesGraph,
    action: MemosAction,
  ) {
    runOnUiThread { graph.features.memos.send(action) }
    waitForIdle()
  }

  private fun writeTest(
    language: String,
    block: ComposeUiTest.(TestFeaturesGraph) -> Unit,
  ) = withLocale(language) {
    runWideUiTest {
      val graph = TestFeaturesGraph(AppFakes(AppMode.OFFLINE).apply { repository.cachedMemosResult = listOf(memo) })
      try {
        setContent { VibitsTheme(wideLayout = true) { TestAppRoot(graph) } }
        waitForIdle()
        block(graph)
      } finally {
        graph.close()
      }
    }
  }
}
