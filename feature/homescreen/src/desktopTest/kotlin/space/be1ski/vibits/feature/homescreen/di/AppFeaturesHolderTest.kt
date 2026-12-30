package space.be1ski.vibits.feature.homescreen.di

import kotlinx.coroutines.cancel
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.saveDrafts
import javax.swing.SwingUtilities
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AppFeaturesHolderTest {
  private val graph = TestFeaturesGraph(AppFakes(AppMode.ONLINE))

  @AfterTest
  fun closeGraph() = graph.close()

  @Test
  fun `when the features are asked for again then they are the same`() = assertSame(currentFeatures(), currentFeatures())

  @Test
  fun `when the features are released then the old ones stop and the next ones are new`() {
    val old = currentFeatures()
    assertEquals(1, graph.fakes.runningMemosFeatures)

    onMainThread { graph.holder.release() }
    assertEquals(0, graph.fakes.runningMemosFeatures)

    val next = currentFeatures()
    assertEquals(1, graph.fakes.runningMemosFeatures)
    assertNotSame(old, next)
    assertFalse(old.opensNewMemoEditor())
    assertTrue(next.opensNewMemoEditor())
  }

  @Test
  fun `when the app scope is cancelled then the features stop`() {
    val features = currentFeatures()
    assertEquals(1, graph.fakes.runningMemosFeatures)

    onMainThread { graph.scope.cancel() }

    assertEquals(0, graph.fakes.runningMemosFeatures)
    assertFalse(features.opensNewMemoEditor())
  }

  @Test
  fun `when the graph is reset then its features stop`() {
    val features = currentFeatures()
    assertEquals(1, graph.fakes.runningMemosFeatures)

    onMainThread { graph.reset() }

    assertEquals(0, graph.fakes.runningMemosFeatures)
    assertFalse(features.opensNewMemoEditor())
  }

  @Test
  fun `when the first features are created with drafts then they have the text`() = assertEquals("a draft", newMemoText())

  @Test
  fun `when drafts are given to running features then they ignore the text`() {
    currentFeatures()

    assertEquals("", newMemoText())
  }

  @Test
  fun `when the features were released then the next ones ignore the drafts`() {
    onMainThread { graph.holder.release() }

    assertEquals("", newMemoText())
  }

  @Test
  fun `when the graph was reset then the next features ignore the drafts`() {
    onMainThread { graph.reset() }

    assertEquals("", newMemoText())
  }

  /** The text of the new-memo editor after the holder was asked for the features with a saved draft. */
  private fun newMemoText(): String {
    val drafts = assertNotNull(MemosState(showCreateDialog = true, createDialogContent = "a draft").saveDrafts())
    val state = currentFeatures(drafts).memos.state
    return state.value.createDialogContent
  }

  private fun currentFeatures(savedDrafts: String? = null): AppFeatures {
    lateinit var features: AppFeatures
    onMainThread { features = graph.holder.current(savedDrafts) }
    return features
  }

  private fun AppFeatures.opensNewMemoEditor(): Boolean {
    onMainThread { memos.send(MemosAction.CreateDialog.ShowCreateDialog) }
    return memos.state.value.showCreateDialog
  }

  /** What [block] left for later messages of the thread is done too when this returns. */
  private fun onMainThread(block: () -> Unit) {
    SwingUtilities.invokeAndWait(block)
    SwingUtilities.invokeAndWait {}
  }
}
