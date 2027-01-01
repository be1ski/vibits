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
private val NUMBER = Regex("[0-9]+")
private val STEP = 50.milliseconds

/** What Memos takes for one memo. */
internal const val MOST_BYTES = 8192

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

  /**
   * Of the newest only, so that the two sides meet. Their order is that of the numbers in the texts, as ids and times are not the
   * same in two runs of one seed.
   */
  fun <T> oneOfNewest(
    things: List<T>,
    textOf: (T) -> String,
  ): T? = oneOf(things.sortedWith(compareBy({ NUMBER.find(textOf(it))?.value?.toInt() ?: 0 }, textOf)).takeLast(FEW))

  fun <T> some(things: List<T>): List<T> = things.shuffled(random).take(1 + upTo(FEW))

  fun someHabits(): List<String> = some(HABITS)

  fun nextNumber() = ++counter

  fun newText() = "Text ${nextNumber()}"

  fun tooLongText() = newText() + "x".repeat(MOST_BYTES)

  /** One habit has a label of its own, so that no two lists are the same; few of them are empty. */
  fun newHabits(): List<ReadHabit> {
    if (chance(3)) return emptyList()
    return someHabits().mapIndexed { index, id -> ReadHabit(id, if (index == 0) "Habit ${nextNumber()}" else id, "#4CAF50") }
  }

  fun count(outcome: String) {
    outcomes[outcome] = outcomes.getOrElse(outcome) { 0 } + 1
  }

  /** The two sides order lists of one second differently. A list gets its time a little after this. */
  suspend fun waitForNextList() {
    while (Clock.System.now().epochSeconds <= lastListSecond) delay(STEP)
    lastListSecond = (Clock.System.now() + STEP * 10).epochSeconds
  }
}
