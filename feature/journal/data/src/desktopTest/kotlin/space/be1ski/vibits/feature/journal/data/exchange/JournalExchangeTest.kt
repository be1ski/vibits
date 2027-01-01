package space.be1ski.vibits.feature.journal.data.exchange

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.Assume.assumeTrue
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.core.platform.network.createHttpClient
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.journal.data.HttpVibitsApi
import space.be1ski.vibits.feature.journal.domain.Held
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.held
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import java.io.File
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Devices of the app and an agent over the server that `server/exchange/run.sh` starts. Without it the tests are skipped. */
class JournalExchangeTest {
  private val connection = Credentials(wanted("EXCHANGE_SERVER"), File(wanted("EXCHANGE_KEY_FILE")).readText().trim())
  private val account = wanted("EXCHANGE_ACCOUNT")
  private val client = createHttpClient()
  private val api = HttpVibitsApi(client, isHttpsOnly = false)
  private val agent = Agent(api, connection)
  private val clock = TestClock(moment("2026-12-05T08:00:00Z").instant)
  private val list = habitList("2026-12-01T07:00:00Z", "reading" to "Reading", "water" to "Water", id = newId())
  private val river = thought("The river was high.", "2026-12-04T17:20:00Z", id = newId())

  /** By commands, so that nothing here knows what stands behind the server. */
  @BeforeTest
  fun deleteWhatIsLeft() =
    runBlocking {
      check(agent.account() == account) { "This is not the server of exchange/run.sh" }
      val left = agent.reads()
      left.days.forEach { day -> agent.does(SetMarks(newId(), day.date, day.marks.map { it.copy(done = false) })) }
      left.lists.forEach { agent.does(DeleteHabitList(newId(), it.id, it.habits)) }
      left.thoughts.forEach { agent.does(DeleteThought(newId(), it.id, it.text)) }
      assertEquals(emptyJournal, agent.reads())
    }

  @AfterTest
  fun close() = client.close()

  @Test
  fun `when an agent has made a list and marks and a thought then a device shows them`() =
    runBlocking {
      fill()
      val device = device()

      device.synchronize()

      assertEquals(journal(listOf(list), listOf(day("2026-12-04", "water", "reading")), listOf(river)), device.view.journal)
    }

  @Test
  fun `when a device marks and edits and writes then the server and another device show the same`() =
    runBlocking {
      fill()
      val device = device()
      device.synchronize()
      val habits = listOf(Habit("water", "Drink water", "#2196F3"), Habit("walking", "Walking", "#FF9800"))
      val rain = thought("Rain", "2026-12-05T08:00:00Z", id = newId())

      device.send(PutHabitList(newId(), list.id, since = null, habits, base = list.habits))
      device.send(marks("2026-12-04", Mark("water", done = false), Mark("walking", done = true)))
      device.send(marks("2026-12-05", Mark("walking", done = true), Mark("water", done = true)))
      device.send(PutThought(newId(), rain.id, rain.text, rain.writtenAt, base = null))
      device.send(PutThought(newId(), rain.id, "Rain and wind", rain.writtenAt, base = rain.text))
      device.synchronize()
      assertEquals(emptyList(), device.view.unsent)
      val other = device()
      other.synchronize()

      val wanted =
        journal(
          lists = listOf(list.copy(habits = habits)),
          days = listOf(day("2026-12-04", "reading", "walking"), day("2026-12-05", "walking", "water")),
          thoughts = listOf(river, rain.copy(text = "Rain and wind")),
        )
      assertEquals(listOf(wanted, wanted, wanted), listOf(agent.reads(), device.view.journal, other.view.journal))
    }

  @Test
  fun `when two devices edit one thought then the later one keeps its own and both end with it`() =
    runBlocking {
      fill()
      val first = device()
      val second = device()
      first.synchronize()
      second.synchronize()
      val mine = PutThought(newId(), river.id, "Mine", river.writtenAt, base = river.text)

      first.isConnected = false
      first.send(mine)
      second.send(mine.copy(id = newId(), text = "Theirs"))
      second.synchronize()
      first.isConnected = true
      first.synchronize()

      val entry = first.view.unsent.single()
      assertEquals(mine, entry.command)
      assertEquals(Held.ThoughtChanged("Theirs"), entry.held())

      assertTrue(first.journal.replace(mine.id, mine.copy(id = newId(), base = "Theirs")))
      first.synchronize()
      second.synchronize()

      val wanted = agent.reads()
      assertEquals(listOf(river.copy(text = "Mine")), wanted.thoughts)
      assertEquals(listOf(wanted, wanted), listOf(first.view.journal, second.view.journal))
      assertEquals(emptyList(), first.view.unsent)
    }

  @Test
  fun `when devices and an agent act at random then all show the same and no change is lost`() =
    runBlocking {
      RandomExchange(Random(wanted("EXCHANGE_SEED").toInt()), agent, listOf(device(), device()), clock).run()
    }

  private suspend fun fill() {
    agent.does(PutHabitList(newId(), list.id, list.since, list.habits, base = null))
    agent.does(marks("2026-12-04", Mark("water", done = true), Mark("reading", done = true)))
    agent.does(PutThought(newId(), river.id, river.text, river.writtenAt, base = null))
  }

  private fun marks(
    date: String,
    vararg marks: Mark,
  ) = SetMarks(newId(), LocalDate.parse(date), marks.toList())

  private fun CoroutineScope.device() = Device(api, connection, this, clock)
}

private fun wanted(name: String): String = System.getenv(name).also { assumeTrue("Only exchange/run.sh starts a server", it != null) }
