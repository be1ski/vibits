package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.feature.journal.domain.SyncState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ServerJournalTimeTest {
  private val server = PlayedServer(firstJournal)

  /** The seconds at which passes started. */
  private val starts = mutableListOf<Long>()

  @Test
  fun `when changes are sent in a row then one pass starts after the delay of the last one`() =
    runTest {
      val device = device(Answer.Done(goodMeta))
      device.journal.synchronize()
      listOf("one", "two", "three").forEach {
        delay(6.seconds)
        device.send(newThought(it, it))
      }
      device.sendDelay = 1.seconds
      delay(5.minutes)

      assertEquals(listOf<Long>(0, 28), starts)
      assertEquals(listOf("one", "two", "three"), server.commands.map { it.id })
    }

  @Test
  fun `when a pass starts earlier then the change does not bring a second one`() =
    runTest {
      val device = device(Answer.Done(goodMeta))
      device.journal.synchronize()
      device.send(newThought("one", "One"))
      delay(3.seconds)
      device.journal.synchronize()
      delay(5.minutes)

      assertEquals(listOf<Long>(0, 3), starts)
    }

  @Test
  fun `when a change is sent during a pass then its own start stays`() =
    runTest {
      val device = device(Answer.Done(goodMeta))
      device.journal.synchronize()
      val onThoughts = server.api.onThoughts
      server.api.onThoughts = {
        delay(4.seconds)
        onThoughts()
      }
      launch { device.journal.synchronize() }
      delay(1.seconds)
      device.send(newThought("one", "One"))
      delay(5.minutes)

      assertEquals(listOf<Long>(0, 0, 11), starts)
      assertEquals(listOf("one"), server.commands.map { it.id })
    }

  @Test
  fun `when a pass ends without a connection or a storage then it is tried again with growing pauses`() =
    runTest {
      for (answer in listOf(noAnswer, Answer.Done(Meta(1, "1.0.0", "busy", account = null, memos = null)))) {
        starts.clear()
        val begin = currentTime / 1_000
        val device = device(answer)
        device.journal.synchronize()
        delay(21.minutes)
        assertEquals(listOf<Long>(0, 5, 35, 155, 455, 755, 1055), starts.map { it - begin })

        server.api.onMeta = { Answer.Done(goodMeta) }
        device.journal.synchronize()
        play(noAnswer)
        starts.clear()
        device.journal.synchronize()
        delay(40.seconds)
        assertEquals(listOf<Long>(0, 5, 35), starts.map { it - starts.first() }, "after a pass that read everything")
        device.connection = null
        delay(5.minutes)
      }
    }

  @Test
  fun `when a pass starts earlier then it takes the place of the time that was set`() =
    runTest {
      val device = device(noAnswer)
      device.journal.synchronize()
      delay(2.seconds)
      device.journal.synchronize()
      delay(34.seconds)

      assertEquals(listOf<Long>(0, 2, 32), starts)
    }

  @Test
  fun `when a pass ends with the key or with other data then no time is set and one set before is gone`() =
    runTest {
      for (answer in listOf(Answer.Key, Answer.Done(goodMeta.copy(account = "account-2")))) {
        val documents = FakeDocuments()
        TestDevice(this, server.api.also { it.onMeta = { Answer.Done(goodMeta) } }, documents).journal.synchronize()
        val device = device(noAnswer, documents)
        device.journal.synchronize()
        delay(1.seconds)
        play(answer)
        device.journal.synchronize()
        starts.clear()
        delay(20.minutes)

        assertEquals(emptyList(), starts)
        device.journal.synchronize()
        assertEquals(1, starts.size)
      }
    }

  @Test
  fun `when there is no connection to use then nothing starts`() =
    runTest {
      val device = device(Answer.Done(goodMeta))
      device.connection = null
      device.journal.synchronize()
      assertEquals(false, device.view.loaded)

      device.connection = connection
      device.journal.synchronize()
      device.connection = null
      device.send(newThought("one", "One"))
      device.journal.synchronize()
      delay(5.minutes)

      assertEquals(listOf<Long>(0), starts)
      assertEquals(listOf("one"), device.view.unsent.map { it.command.id })
      assertEquals(SyncState.Idle, device.view.state)
    }

  @Test
  fun `when Online is left during a pass then it goes to its end and no other follows`() =
    runTest {
      val device = device(Answer.Done(goodMeta))
      val onThoughts = server.api.onThoughts
      server.api.onThoughts = {
        delay(1.seconds)
        onThoughts()
      }
      launch { device.journal.synchronize() }
      runCurrent()
      device.journal.let { launch { it.synchronize() } }
      runCurrent()
      device.connection = null
      delay(5.minutes)

      assertEquals(listOf<Long>(0), starts)
      assertEquals(firstJournal to SyncState.Idle, device.view.journal to device.view.state)
    }

  @Test
  fun `when the connection does not read then that is a pass without a connection and it is tried again with growing pauses`() =
    runTest {
      val device = device(Answer.Done(goodMeta))
      val looks = mutableListOf<Long>()
      device.beforeConnection = {
        looks += currentTime / 1_000
        check(looks.size > 3) { "The store does not answer" }
      }

      device.journal.synchronize()
      assertEquals(SyncState.NoConnection to startOfTest, device.view.state to device.view.passEndedAt)
      delay(2.seconds)
      device.journal.synchronize()
      delay(10.minutes)

      assertEquals(listOf<Long>(0, 2, 32, 152), looks)
      assertEquals(listOf<Long>(152), starts)
      assertEquals(firstJournal to SyncState.Idle, device.view.journal to device.view.state)
    }

  @Test
  fun `when the connection does not read before one more pass then that one is tried again and nobody waits for it`() =
    runTest {
      val device = device(Answer.Done(goodMeta))
      val onThoughts = server.api.onThoughts
      server.api.onThoughts = {
        val second = async { device.journal.synchronize() }
        delay(1.seconds)
        assertFalse(second.isCompleted)
        device.beforeConnection = { error("The store does not answer") }
        onThoughts()
      }
      device.journal.synchronize()
      assertEquals(listOf<Long>(0), starts)
      assertEquals(SyncState.NoConnection, device.view.state)

      device.beforeConnection = {}
      server.api.onThoughts = onThoughts
      delay(5.minutes)
      assertEquals(listOf<Long>(0, 6), starts)
      assertEquals(SyncState.Idle, device.view.state)
    }

  private fun TestScope.device(
    meta: Answer<Meta>,
    documents: Documents = FakeDocuments(),
  ): TestDevice {
    play(meta)
    return TestDevice(this, server.api, documents)
  }

  private fun TestScope.play(meta: Answer<Meta>) {
    server.api.onMeta = {
      starts += currentTime / 1_000
      meta
    }
  }
}
