package space.be1ski.vibits.exchange

import kotlinx.coroutines.delay
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

private const val DAYS = 14
private const val FEW = 4
private const val PERCENT = 100
private const val TOO_LONG = 9000
private val STEP = 50.milliseconds

internal val HABITS = listOf("reading", "water", "stretching", "running", "piano", "sleep_early")

/** What the seed decides, for the devices and for the client of the server alike. */
internal class Dice(
  private val random: Random,
) {
  val zone = TimeZoneContext.System.currentTimeZone()
  val dates = (0 until DAYS).map { today().minus(DatePeriod(days = it)) }

  /** How often something happened that the random test is made for. */
  val outcomes = mutableMapOf<String, Int>()
  private var counter = 0
  private var lastListSecond = 0L

  fun today(): LocalDate =
    Clock.System
      .now()
      .toLocalDateTime(zone)
      .date

  fun upTo(limit: Int) = random.nextInt(limit)

  fun chance(percent: Int) = random.nextInt(PERCENT) < percent

  fun <T> oneOf(things: List<T>): T? = things.randomOrNull(random)

  /** Of the last [things] only, so that the two sides meet. */
  fun <T> oneOfLast(things: List<T>): T? = oneOf(things.takeLast(FEW))

  fun <T> some(things: List<T>): List<T> = things.shuffled(random).take(1 + upTo(FEW))

  fun someHabits(): List<String> = some(HABITS)

  fun nextNumber() = ++counter

  fun newText() = "Text ${nextNumber()}"

  fun tooLongText() = newText() + "x".repeat(TOO_LONG)

  /** One habit has a label of its own, so that no two lists are the same; few of them are empty. */
  fun newHabits(): List<ReadHabit> {
    if (chance(3)) return emptyList()
    return someHabits().mapIndexed { index, id -> ReadHabit(id, if (index == 0) "Habit ${nextNumber()}" else id, "#4CAF50") }
  }

  fun count(outcome: String) {
    outcomes[outcome] = outcomes.getOrElse(outcome) { 0 } + 1
  }

  /** The two sides order lists of one second differently. */
  suspend fun waitForNextList() {
    while (Clock.System.now().epochSeconds <= lastListSecond) delay(STEP)
    lastListSecond = Clock.System.now().epochSeconds
  }
}
