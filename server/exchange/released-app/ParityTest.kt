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
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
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
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

/** Memos takes 600 requests a minute from all clients of an account together. This leaves them half, the calls at the start counted. */
private val TIME_OF_A_CALL = 250.milliseconds
private const val YEARS = 10
private const val PERCENT = 100
private const val ACCOUNT_LENGTH = 16

/**
 * Compares everything that the released app and the server make of the same records: what both read, each day as it is shown, and
 * the totals of each week, month and year. It only reads, and it reports counts and dates, never a text, as the records may be
 * real ones. `PARITY_SETTINGS` names a file with the settings of `parity.sh`.
 */
class ParityTest {
  private val settingsFile = File(environment("PARITY_SETTINGS"))
  private val settings = Json.parseToJsonElement(settingsFile.readText()).jsonObject

  private fun part(name: String) = settings.getValue(name).jsonObject

  /** What stands in the file that [part] names in [field], seen from the settings. */
  private fun secret(
    part: JsonObject,
    field: String,
  ) = secretIn(settingsFile.resolveSibling(part.text(field)).path)

  private val server = part("server").let { Http(it.text("url"), secret(it, "keyFile")) }
  private val memos = part("memos").let { RealMemos(it.text("url"), secret(it, "tokenFile")) }

  @Test
  fun `when the released app and the server read the same records then nothing differs`() =
    try {
      runBlocking { compareAll() }
    } catch (e: Exception) {
      // A message can quote a record or a key, so only the kind and the place of an exception get out.
      fail(
        "The comparison stopped with ${e.javaClass.name} at ${e.stackTrace.firstOrNull { it.className.startsWith(javaClass.packageName) }}",
      )
    }

  private suspend fun compareAll() {
    // The released app takes the zone of its device.
    java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(ZoneId.of(settings.text("zone"))))
    assertSameAccount()
    val records = memos.all()
    // A read of the server takes a call for each page of records and one for the owner of the token. The records may grow by a page.
    val pause = TIME_OF_A_CALL * (memos.pages + 2)
    delay(pause * 2)
    val prefix = part("elapsed").text("prefix")
    val old = readByReleasedApp(records, otherHeaders = setOf("#$prefix/config", "#$prefix/log"))
    val app = ReleasedApp(records)

    val periods = app.periods(since = old.dates(app).minOrNull() ?: app.today)
    val found =
      differences(old, readByServer(server), app.zone) +
        periods.flatMap { period ->
          delay(pause)
          compare(app, period)
        }

    val tooOld = old.dates(app).count { it < app.oldest }
    File(environment("PARITY_REPORT")).writeText(report(app, old, periods, found, tooOld))
    assertEquals(0, found.size, "differences")
    assertEquals(0, tooOld, "lists and days older than $YEARS years")
  }

  /** A Memos that is open to the public answers a wrong token, too. The server names the account by the time it was made. */
  private fun assertSameAccount() {
    val user =
      part("memos")
        .let { Http(it.text("url"), secret(it, "tokenFile")) }
        .get("/api/auth/me")
        .getValue("user")
        .jsonObject
    val digest = MessageDigest.getInstance("SHA-256").digest(user.text("createTime").encodeToByteArray()).toHexString()
    // Without the values: who knows what has answered.
    assertTrue(
      server.get("/api/v1/meta").text("account") == digest.take(ACCOUNT_LENGTH),
      "The token is of another account than that of the server",
    )
  }

  private fun Reading.dates(app: ReleasedApp) = lists.map { it.since.toLocalDateTime(app.zone).date } + days.map { it.date }

  private fun Reading.firstList(app: ReleasedApp) = lists.minOfOrNull { it.since.toLocalDateTime(app.zone).date }

  private fun Reading.firstThought(app: ReleasedApp) = thoughts.minOfOrNull { it.writtenAt.toLocalDateTime(app.zone).date }

  private fun report(
    app: ReleasedApp,
    old: Reading,
    periods: List<ActivityRange>,
    found: List<Difference>,
    tooOld: Int,
  ): String {
    fun daysBefore(vararg dates: LocalDate?) = old.days.count { day -> dates.filterNotNull().all { day.date < it } }
    return """
      |Lists ${old.lists.size}, days ${old.days.size}, thoughts ${old.thoughts.size}, periods ${periods.size}
      |Days older than the first list: ${daysBefore(old.firstList(app))}
      |Days older than the first list and the first thought: ${daysBefore(old.firstList(app), old.firstThought(app))}
      |Days in the future, not compared as they are shown: ${old.days.count { it.date > app.today }}
      |Lists and days older than $YEARS years, not compared as they are shown: $tooOld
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
    val last = minOf(bounds.end, app.today)
    val zone = URLEncoder.encode(app.zone.id, Charsets.UTF_8)
    val summary = server.get("/api/v1/habits/daily/summary?from=${bounds.start}&to=$last&zone=$zone")
    val activity = app.activity(period)

    val total = summary.getValue("total").jsonObject
    val percent = if (total.getValue("percent") == JsonNull) null else total.number("percent")
    return between(
      "total until $last from",
      listOf(app.total(activity)),
      listOf(ShownTotal(total.number("done"), total.number("of"), percent)),
      keyOf = {},
      dateOf = { bounds.start },
    ) +
      between(
        "shown day",
        bounds.start.until(last).map { app.shownDay(activity, it) },
        summary.objects("days").map { it.toShownDay() },
        keyOf = { it.date },
        dateOf = { it.date },
      )
  }

  private fun JsonObject.toShownDay() =
    ShownDay(
      date = LocalDate.parse(text("date")),
      habits = objects("habits").map { ShownHabit(it.text("id"), it.text("label"), it.getValue("done").jsonPrimitive.boolean) },
      done = number("done"),
      of = number("of"),
    )

  private fun JsonObject.number(field: String): Int {
    val number = getValue(field).jsonPrimitive
    check(!number.isString)
    return number.int
  }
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

/** [percent] is null when there was nothing to do. */
private data class ShownTotal(
  val done: Int,
  val of: Int,
  val percent: Int?,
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

  /** A date with a typo in its year must not make centuries of periods. */
  val oldest = today.minus(DatePeriod(years = YEARS))

  /** The weeks, months and years since then until today. */
  fun periods(since: LocalDate): List<ActivityRange> {
    val start = maxOf(since, oldest)
    val weeks = startOfWeek(start).until(today, DatePeriod(days = 7)).map { ActivityRange.Week(it) }
    val months = LocalDate(start.year, start.month, 1).until(today, DatePeriod(months = 1)).map { ActivityRange.Month(it.year, it.month) }
    return weeks + months + (start.year..today.year).map { ActivityRange.Year(it) }
  }

  fun activity(period: ActivityRange): CachedActivity = activityOf(period, ActivityMode.HABITS)

  fun total(activity: CachedActivity): ShownTotal =
    activity.successRate?.let { rate ->
      ShownTotal(rate.completed, rate.total, (rate.rate * PERCENT).toInt().takeIf { rate.total > 0 })
    } ?: ShownTotal(0, 0, null)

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
