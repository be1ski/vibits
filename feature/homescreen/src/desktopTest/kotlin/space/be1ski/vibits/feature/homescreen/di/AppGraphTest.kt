package space.be1ski.vibits.feature.homescreen.di

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import space.be1ski.vibits.core.platform.app.DesktopStoragePaths
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.homescreen.TestHome
import space.be1ski.vibits.feature.homescreen.beginThought
import space.be1ski.vibits.feature.homescreen.onMainThread
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

class AppGraphTest {
  private val home = TestHome("app-graph")

  @AfterTest
  fun tearDown() {
    runBlocking { AppGraph.endGraph() }
    home.close()
  }

  @Test
  fun `when the app starts then the stores of 1_9_0 are gone before it opens its own`() {
    home.putOldStores()

    AppGraph.getGraph()
    assertEquals(emptyList(), home.names())

    AppGraph.createAppDependencies()
    assertEquals(listOf("vibits-app-graph"), home.names())
  }

  @Test
  fun `when the app ends during a write then endGraph returns only after the write`() =
    runBlocking {
      val scope = AppGraph.getGraph().appCoroutineScope
      val file = File(home.folder, "queue.json")
      val writeBegan = CountDownLatch(1)
      val diskAnswers = CountDownLatch(1)
      scope.launch {
        withContext(Dispatchers.IO) {
          writeBegan.countDown()
          diskAnswers.await()
          file.writeText("written")
        }
      }
      withContext(Dispatchers.IO) { writeBegan.await() }

      val ending = async(Dispatchers.Default) { AppGraph.endGraph() }
      Thread.sleep(200)
      assertFalse(ending.isCompleted)
      diskAnswers.countDown()
      ending.await()

      assertEquals("written", file.readText())
    }

  @Test
  fun `when the app ends after a reset while a screen still writes its first habit then endGraph returns only after the write`() {
    assertEndsAfterTheWrite(AppMode.OFFLINE, "offline.json") {
      val onboarding = AppGraph.createAppDependencies().onboardingDependencies
      launch(start = CoroutineStart.UNDISPATCHED) { onboarding.createFirstHabit("Written", DefaultHabitColor) }.cancel()
    }
  }

  @Test
  fun `when the app ends after a reset while a thought is still written in Online then endGraph returns only after the write`() {
    assertEndsAfterTheWrite(AppMode.ONLINE, "queue.json") { features -> features.beginThought("Written") }
  }

  private suspend fun enter(mode: AppMode): AppFeatures {
    AppGraph.createAppDependencies().modeSelectionDependencies.saveAppMode(mode)
    AppGraph.getFeaturesHolder().release()
    return AppGraph.getFeaturesHolder().current(savedDrafts = null).also { features -> features.feed.state.first { it.initialDataLoaded } }
  }

  private fun assertEndsAfterTheWrite(
    mode: AppMode,
    file: String,
    begin: suspend CoroutineScope.(AppFeatures) -> Unit,
  ) = onMainThread {
    home.putOnlineCopy()
    // Both journals have read what there is, so endGraph waits for no reading
    listOf(AppMode.ONLINE, AppMode.OFFLINE).forEach { enter(it) }
    val features = enter(mode)
    // All the threads the disk is written from are taken
    val diskAnswers = CountDownLatch(1)
    repeat(maxOf(64, Runtime.getRuntime().availableProcessors())) { launch(Dispatchers.IO) { diskAnswers.await() } }
    try {
      begin(features)

      AppGraph.resetGraph()
      val ending = launch { AppGraph.endGraph() }
      delay(200)
      val isEarly = ending.isCompleted
      diskAnswers.countDown()
      ending.join()

      assertFalse(isEarly)
    } finally {
      diskAnswers.countDown()
    }
    assertTrue("Written" in File(DesktopStoragePaths.appDataDir().toFile(), file).readText())
  }

  @Test
  fun `when the app has ended then its work is over and the next start has a graph of its own`() =
    runBlocking {
      val ended = AppGraph.getGraph()
      val work = ended.appCoroutineScope.launch { awaitCancellation() }

      AppGraph.endGraph()

      assertTrue(work.isCancelled)
      assertNotSame(ended, AppGraph.getGraph())
    }

  @Test
  fun `when no app runs then endGraph returns at once`() = runBlocking { AppGraph.endGraph() }
}
