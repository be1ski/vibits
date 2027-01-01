package space.be1ski.vibits.exchange

import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.minus
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val ACTIONS = 300
private const val ROUNDS = 10

/**
 * One or two devices of the released app and a client of the server act at random, one action at a time. The seed decides
 * everything but the ids and the times that the released app makes.
 */
class RandomExchangeTest {
  private val seed = environment("EXCHANGE_SEED").toInt()
  private val exchange = Exchange()
  private val memos = exchange.remote()
  private val dice = Dice(Random(seed))
  private val ledger = Ledger()
  private val devices = List(1 + dice.upTo(2)) { Device(exchange, dice, ledger) }
  private var where = "start"

  @Test
  fun `when devices and the server act at random then all read the same and nothing is gone`() =
    runBlocking {
      exchange.clear()
      fill()
      devices.forEach { it.sync(isLast = false) }
      val client = ServerClient(exchange.server, dice, ledger)
      repeat(ACTIONS) { index ->
        where = "seed $seed, action $index"
        val device = requireNotNull(dice.oneOf(devices))
        when {
          dice.chance(40) -> actOnServer(client)
          dice.chance(75) -> device.act()
          else -> sync(device)
        }
      }
      settle()
      println("seed $seed: ${devices.size} devices, ${dice.outcomes}")
    }

  private suspend fun actOnServer(client: ServerClient) {
    client.act()
    ledger.assertHolds(readByServer(exchange.server), memos.all(), where)
  }

  /** @return whether nothing is left to send; then the two sides are compared */
  private suspend fun sync(
    device: Device,
    isLast: Boolean = false,
  ): Boolean = device.sync(isLast).also { isSettled -> if (isSettled) compare(device) }

  private suspend fun compare(device: Device) {
    val new = readByServer(exchange.server)
    assertEquals(emptyList(), differences(device.reading(), new, dice.zone), "$where: the app and the server read the same")
    ledger.assertHolds(new, memos.all(), where)
  }

  private suspend fun settle() {
    where = "seed $seed, the end"
    devices.forEach { it.goOnline() }
    val isSettled = (1..ROUNDS).any { devices.map { sync(it, isLast = true) }.all { it } }
    assertTrue(isSettled, "$where: queues are not empty after $ROUNDS rounds")
    devices.forEach { assertTrue(sync(it, isLast = true), where) }
    devices.forEach { compare(it) }
  }

  /** Records in older forms and by other hands. */
  private fun fill() {
    put("#habits/config\n\nReading | #habits/reading | #4caf50\nWater | #habits/water\n#habits/stretching\n", daysAgo = 30)
    put("#habits_config\nRunning | #habit/running | #FF2196F3\nPiano | #habits/piano | #FF9800\n", daysAgo = 9)
    put("#habits/daily DATE\n\n#habits/reading\n#habits/water\n", daysAgo = 1, "reading", "water")
    val withNote =
      put("#daily DATE\n- [x] #habits/reading\n- [ ] #habits/water\nA note between\n- #habit/running", daysAgo = 2, "reading", "running")
    ledger.note(withNote, "A note between")
    put("#habits/daily DATE\n\n#habits/reading\n", daysAgo = 3, "reading")
    put("#Habits/Daily DATE\r\n#habits/reading #habits/piano\r\n", daysAgo = 3, "piano")
    put("#habits/reading is going well", daysAgo = 4)
    put("The river was high.", daysAgo = 5)
  }

  private fun put(
    content: String,
    daysAgo: Int,
    vararg done: String,
  ): String {
    val date = dice.today().minus(DatePeriod(days = daysAgo))
    val text = content.replace("DATE", date.toString())
    val number = dice.nextNumber()
    exchange.put("filled-$number", text, "${date}T08:00:0${number}Z")
    ledger.arrived(textOf(text))
    done.forEach { ledger.mark(date, it, isDone = true) }
    return "memos/filled-$number"
  }
}
