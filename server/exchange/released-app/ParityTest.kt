package space.be1ski.vibits.exchange

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import space.be1ski.vibits.core.utils.date.startOfWeek
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.GetRangeBoundsUseCase
import space.be1ski.vibits.feature.habits.presentation.action.openDayAction
import space.be1ski.vibits.feature.memos.domain.model.Memo
import java.io.File
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

/** Memos takes 600 requests a minute from all clients of an account together; this leaves them half of it. */
private val TIME_OF_A_CALL = 200.milliseconds
private const val MEMOS_IN_A_CALL = 1000
private const val YEARS = 10
private const val PERCENT = 100

/**
 * Compares everything that the released app and the server make of the same records: what both read, each day as it is shown, and
 * the totals of each week, month and year. It only reads, and it reports counts and dates, never a text, as the records may be
 * real ones. `PARITY_SETTINGS` names a file with the settings of `parity.sh`.
 */
class ParityTest {
  private val settings = Json.parseToJsonElement(File(environment("PARITY_SETTINGS")).readText()).jsonObject
  private val server = part("server").let { Http(it.text("url"), secretIn(it.text("keyFile"))) }
  private val memos = part("memos").let { RealMemos(it.text("url"), secretIn(it.text("tokenFile"))) }

  private fun part(name: String) = settings.getValue(name).jsonObject

  @Test
  fun `when the released app and the server read the same records then nothing differs`() =
    runBlocking {
      // The released app takes the zone of its device.
      java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(ZoneId.of(settings.text("zone"))))
      val prefix = part("elapsed").text("prefix")
      val records = memos.all()
      val old = readByReleasedApp(records, otherHeaders = setOf("#$prefix/config", "#$prefix/log"))
      val app = ReleasedApp(records)

      val periods = app.periods(since = listOfNotNull(old.firstList(app), old.days.minOfOrNull { it.date }).minOrNull() ?: app.today)
      val found =
        differences(old, readByServer(server), app.zone) +
          periods.flatMap { period ->
            // One call for each page of records and one for the owner of the token.
            delay(TIME_OF_A_CALL * (records.size / MEMOS_IN_A_CALL + 2))
            compare(app, period)
          }

      File(environment("PARITY_REPORT")).writeText(report(app, old, periods, found))
      assertEquals(0, found.size, "differences")
    }

  private fun Reading.firstList(app: ReleasedApp) = lists.minOfOrNull { it.since.toLocalDateTime(app.zone).date }

  private fun Reading.firstThought(app: ReleasedApp) = thoughts.minOfOrNull { it.writtenAt.toLocalDateTime(app.zone).date }

  private fun report(
    app: ReleasedApp,
    old: Reading,
    periods: List<ActivityRange>,
    found: List<Difference>,
  ): String {
    fun daysBefore(vararg dates: LocalDate?) = old.days.count { day -> dates.filterNotNull().all { day.date < it } }
    val compared = periods.map { GetRangeBoundsUseCase(it) }
    val notShown = old.days.count { day -> day.date > app.today || compared.none { day.date in it.start..it.end } }
    return """
      |Lists ${old.lists.size}, days ${old.days.size}, thoughts ${old.thoughts.size}, periods ${periods.size}
      |Days older than the first list: ${daysBefore(old.firstList(app))}
      |Days older than the first list and the first thought: ${daysBefore(old.firstList(app), old.firstThought(app))}
      |Days in the future or older than $YEARS years, not compared as they are shown: $notShown
      |Differences: ${found.size}
      |
      """.trimMargin() +
      found.joinToString("") {
        "${it.what} ${it.date}\n"
      }
  }

  private fun compare(
    app: ReleasedApp,
    period: ActivityRange,
  ): List<Difference> {
    val bounds = GetRangeBoundsUseCase(period)
    val summary = server.get("/api/v1/habits/daily/summary?from=${bounds.start}&to=${bounds.end}&zone=${app.zone.id}")
    val activity = app.activity(period)
    val dates = bounds.start.until(minOf(bounds.end, app.today))

    val total = summary.getValue("total").jsonObject
    val newTotal = ShownTotal(total.number("done"), total.number("of"), total.getValue("percent").jsonPrimitive.intOrNull ?: 0)
    val oldDays = dates.map { app.shownDay(activity, it) }.associateBy { it.date }
    val newDays = summary.objects("days").map { it.toShownDay() }.associateBy { it.date }
    return listOf(Triple("total until ${bounds.end} from", app.total(activity), newTotal))
      .filter { (_, old, new) -> old != new }
      .map { (what, old, new) -> Difference(what, bounds.start, old, new) } +
      (oldDays.keys + newDays.keys)
        .filter { oldDays[it] != newDays[it] }
        .map { Difference("shown day", it, oldDays[it], newDays[it]) }
  }

  private fun JsonObject.toShownDay() =
    ShownDay(
      date = LocalDate.parse(text("date")),
      habits = objects("habits").map { ShownHabit(it.text("id"), it.text("label"), it.getValue("done").jsonPrimitive.boolean) },
      done = number("done"),
      of = number("of"),
    )

  private fun JsonObject.number(field: String) = getValue(field).jsonPrimitive.int
}

private data class ShownHabit(
  val id: String,
  val label: String,
  val isDone: Boolean,
)

private data class ShownDay(
  val date: LocalDate,
  val habits: List<ShownHabit>,
  val done: Int,
  val of: Int,
)

private data class ShownTotal(
  val done: Int,
  val of: Int,
  val percent: Int,
)

/** What the released app shows of [memos] today. */
private class ReleasedApp(
  private val memos: List<Memo>,
) {
  val zone = TimeZoneContext.System.currentTimeZone()
  val today =
    Clock.System
      .now()
      .toLocalDateTime(zone)
      .date
  private val timeline = ExtractHabitsConfigUseCase(memos, zone)
  private val activityOf = CalculateActivityDataUseCase(BuildActivityDataUseCase(BuildDayDataUseCase()))(memos, today)

  /** The weeks, months and years since then until today. A date with a typo in its year must not make centuries of them. */
  fun periods(since: LocalDate): List<ActivityRange> {
    val start = maxOf(since, today.minus(DatePeriod(years = YEARS)))
    val weeks = startOfWeek(start).until(today, DatePeriod(days = 7)).map { ActivityRange.Week(it) }
    val months = LocalDate(start.year, start.month, 1).until(today, DatePeriod(months = 1)).map { ActivityRange.Month(it.year, it.month) }
    return weeks + months + (start.year..today.year).map { ActivityRange.Year(it) }
  }

  fun activity(period: ActivityRange): CachedActivity = activityOf(period, ActivityMode.HABITS)

  fun total(activity: CachedActivity): ShownTotal =
    activity.successRate?.let { ShownTotal(it.completed, it.total, (it.rate * PERCENT).toInt()) } ?: ShownTotal(0, 0, 0)

  fun shownDay(
    activity: CachedActivity,
    date: LocalDate,
  ): ShownDay {
    val opened = openDayAction(timeline, date, memos, clickedMemo = null)
    val counted = activity.weekData.weeks.firstNotNullOf { week -> week.days.firstOrNull { it.date == date } }
    return ShownDay(
      date = date,
      habits =
        opened
          ?.day
          ?.habitStatuses
          .orEmpty()
          .map { ShownHabit(habitOf(it.tag), it.label, it.done) },
      done = counted.count,
      of = counted.totalHabits,
    )
  }
}

/** Empty when this is later than [last]. */
private fun LocalDate.until(
  last: LocalDate,
  step: DatePeriod = DatePeriod(days = 1),
): List<LocalDate> = generateSequence(this) { it.plus(step) }.takeWhile { it <= last }.toList()
