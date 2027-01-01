package space.be1ski.vibits.feature.homescreen.di

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import space.be1ski.vibits.core.platform.test.useMemoryPreferences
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
  fun `when the app ends during a write then endGraph returns only after the write`() = assertEndWaitsForWrite(beforeEnd = {})

  @Test
  fun `when the app is reset during a write and ends then endGraph returns only after the write`() =
    assertEndWaitsForWrite(beforeEnd = AppGraph::resetGraph)

  private fun assertEndWaitsForWrite(beforeEnd: () -> Unit) =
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
      withContext(Dispatchers.Main) { beforeEnd() }

      val ending = async(Dispatchers.Default) { AppGraph.endGraph() }
      Thread.sleep(200)
      val isEarly = ending.isCompleted
      diskAnswers.countDown()
      ending.await()

      assertFalse(isEarly)
      assertEquals("written", file.readText())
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
