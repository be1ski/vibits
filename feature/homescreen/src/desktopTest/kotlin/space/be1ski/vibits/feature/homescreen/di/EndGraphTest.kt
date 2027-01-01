package space.be1ski.vibits.feature.homescreen.di

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.useMemoryPreferences
import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

class EndGraphTest {
  private val original = listOf("user.home", "vibits.env").associateWith { System.getProperty(it) }
  private val home = createTempDirectory("vibits-end-graph").toFile()

  @BeforeTest
  fun setUp() {
    useMemoryPreferences()
    System.setProperty("user.home", home.path)
    System.setProperty("vibits.env", "end-graph")
  }

  @AfterTest
  fun tearDown() {
    runBlocking { AppGraph.endGraph() }
    original.forEach { (name, value) -> if (value == null) System.clearProperty(name) else System.setProperty(name, value) }
    home.deleteRecursively()
  }

  @Test
  fun `when the app ends during a write then endGraph returns only after the write`() =
    runBlocking {
      val scope = AppGraph.getGraph().appCoroutineScope
      val file = File(home, "queue.json")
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
  fun `when the app ends after a reset while a screen still writes its first habit then endGraph returns only after the write`() =
    runBlocking(Dispatchers.Main) {
      val dependencies = AppGraph.createAppDependencies()
      dependencies.modeSelectionDependencies.saveAppMode(AppMode.OFFLINE)
      AppGraph.getFeaturesHolder().current(savedDrafts = null)
      assertTrue(dependencies.shouldShowOnboarding())
      // All the threads the disk is written from are taken
      val diskAnswers = CountDownLatch(1)
      repeat(maxOf(64, Runtime.getRuntime().availableProcessors())) { launch(Dispatchers.IO) { diskAnswers.await() } }
      try {
        launch(start = CoroutineStart.UNDISPATCHED) {
          dependencies.onboardingDependencies.createFirstHabit("Gym", DefaultHabitColor)
        }.cancel()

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
      assertTrue("Gym" in File(dependencies.loadAppDetails().offlineStorage).readText())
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
