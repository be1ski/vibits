package space.be1ski.vibits.feature.homescreen.di

import kotlinx.coroutines.cancel
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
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
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AppFeaturesHolderTest {
  private var graph = TestFeaturesGraph(AppFakes(AppMode.ONLINE))

  @AfterTest
  fun closeGraph() = graph.close()

  @Test
  fun `when the features are asked for again then they are the same`() = assertSame(currentFeatures(), currentFeatures())

  @Test
  fun `when no mode is stored then features without a mode stay`() {
    graph = TestFeaturesGraph(AppFakes(AppMode.NOT_SELECTED))

    assertSame(currentFeatures(), currentFeatures())
    assertFalse(graph.holder.isBehindStores())
  }

  @Test
  fun `when a mode is stored then features without a mode stop and the next ones have that mode`() {
    graph = TestFeaturesGraph(AppFakes(AppMode.NOT_SELECTED))
    val old = currentFeatures()

    graph.fakes.modes.saveMode(AppMode.OFFLINE)
    val next = currentFeatures()

    assertNotSame(old, next)
    assertEquals(1, graph.fakes.runningMemosFeatures)
    assertEquals(AppMode.OFFLINE, next.app.state.value.appMode)
    assertSame(next, currentFeatures())
    assertFalse(graph.holder.isBehindStores())
  }

  @Test
  fun `when another mode or none is stored then features with a mode stay and are behind the stores`() =
    listOf(
      AppMode.ONLINE to AppMode.OFFLINE,
      AppMode.OFFLINE to AppMode.ONLINE,
      AppMode.OFFLINE to AppMode.NOT_SELECTED,
    ).forEach { (mode, stored) ->
      assertFeaturesStay(mode, isBehind = true) { modes.saveMode(stored) }
    }

  @Test
  fun `when the stored address or token changes or cannot be read then the features stay and only those in Online are behind`() =
    listOf(
      Credentials("https://b.example", "token-1"),
      Credentials("https://memos.example", "token-2"),
      Credentials("", ""),
    ).forEach { stored ->
      assertFeaturesStay(AppMode.ONLINE, isBehind = true) { credentials.save(stored) }
      assertFeaturesStay(AppMode.OFFLINE, isBehind = false) { credentials.save(stored) }
    }

  private fun assertFeaturesStay(
    mode: AppMode,
    isBehind: Boolean,
    change: AppFakes.() -> Unit,
  ) {
    graph.close()
    graph = TestFeaturesGraph(AppFakes(mode))
    val features = currentFeatures()
    assertFalse(graph.holder.isBehindStores())

    graph.fakes.change()

    assertSame(features, currentFeatures())
    assertEquals(isBehind, graph.holder.isBehindStores(), "$mode")
  }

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
  fun `when the features of one graph save their drafts then the first features of the next graph have the text`() {
    val old = currentFeatures()
    assertTrue(old.opensNewMemoEditor())
    onMainThread { old.memos.send(MemosAction.CreateDialog.UpdateCreateContent("a draft")) }
    val drafts = assertNotNull(graph.holder.saveDrafts())

    graph.close()
    graph = TestFeaturesGraph(graph.fakes)
    currentFeatures(drafts)

    val next = currentFeatures().memos.state.value
    assertTrue(next.showCreateDialog)
    assertEquals("a draft", next.createDialogContent)
  }

  @Test
  fun `when no mode is stored then the first features ignore the drafts and save none, and so do the next ones with a mode`() {
    graph = TestFeaturesGraph(AppFakes(AppMode.NOT_SELECTED))

    assertEquals("", newMemoText())
    assertNull(graph.holder.saveDrafts())

    graph.fakes.modes.saveMode(AppMode.OFFLINE)
    assertEquals("", newMemoText())
  }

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
    val drafts = assertNotNull(MemosState(showCreateDialog = true, createDialogContent = "a draft").saveDrafts(user = null))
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
