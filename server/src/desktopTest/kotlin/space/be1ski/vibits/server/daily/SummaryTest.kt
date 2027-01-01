package space.be1ski.vibits.server.daily

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.contract.DailySummary
import space.be1ski.vibits.contract.HabitTotal
import space.be1ski.vibits.contract.ShownDay
import space.be1ski.vibits.contract.ShownHabit
import space.be1ski.vibits.contract.Total
import space.be1ski.vibits.server.Read
import space.be1ski.vibits.server.Record
import space.be1ski.vibits.server.play
import space.be1ski.vibits.server.record
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

private val NOON = Instant.parse("2027-01-05T12:00:00Z")

class SummaryTest {
  private fun list(
    id: String,
    since: String,
    vararg habits: String,
  ) = record(id, "#habits/config\n\n" + habits.joinToString("\n"), Instant.parse(since))

  private fun day(
    date: String,
    vararg habits: String,
  ) = record("day-$date", "#habits/daily $date\n\n" + habits.joinToString("") { "#habits/$it\n" }, NOON)

  private fun summary(
    from: LocalDate,
    to: LocalDate,
    vararg records: Record,
    zone: TimeZone = TimeZone.UTC,
    now: Instant = NOON,
  ): DailySummary = assertIs<DailySummary>(readSummary(Read.Summary(from, to, zone), "elapsed", now).answer(records.toList()))

  @Test
  fun `when the example of the summary is played then the answer is that of the file`() = play("daily-summary")

  @Test
  fun `when a period ends after today then it is cut to today in the zone of the request`() {
    val late = Instant.parse("2027-01-05T22:30:00Z")
    val from = LocalDate(2027, 1, 4)
    val to = LocalDate(2027, 1, 9)

    val inUtc = summary(from, to, now = late)
    val inMoscow = summary(from, to, zone = TimeZoneContext.System.get("Europe/Moscow"), now = late)

    assertEquals(LocalDate(2027, 1, 5), inUtc.to)
    assertEquals(listOf(4, 5), inUtc.days.map { it.date.day })
    assertEquals(LocalDate(2027, 1, 6), inMoscow.to)
    assertEquals(listOf(4, 5, 6), inMoscow.days.map { it.date.day })
    assertEquals("Europe/Moscow", inMoscow.zone)
  }

  @Test
  fun `when a period lies in the future then it has no days and no percentage`() {
    val from = LocalDate(2027, 1, 7)

    assertEquals(
      DailySummary(from, LocalDate(2027, 1, 5), "UTC", emptyList(), Total(0, 0, null), emptyList()),
      summary(from, LocalDate(2027, 1, 9), list("a", "2026-12-01T07:00:00Z", "Reading | #habits/reading")),
    )
  }

  @Test
  fun `when summer time begins inside the period then no date is lost and lists keep their day`() {
    val answer =
      summary(
        LocalDate(2026, 3, 28),
        LocalDate(2026, 3, 30),
        list("winter", "2026-03-27T23:30:00Z", "Reading | #habits/reading"),
        list("summer", "2026-03-29T22:30:00Z", "Water | #habits/water"),
        zone = TimeZoneContext.System.get("Europe/Berlin"),
      )

    assertEquals(listOf(28, 29, 30), answer.days.map { it.date.day })
    assertEquals(listOf("reading", "reading", "water"), answer.days.map { it.habits.single().id })
  }

  @Test
  fun `when a date has no list or an empty one or no record then only dates with a list are counted`() {
    val answer =
      summary(
        LocalDate(2027, 1, 1),
        LocalDate(2027, 1, 4),
        day("2027-01-01", "drink_water"),
        list("first", "2027-01-02T07:00:00Z", "Reading | #habits/reading"),
        list("empty", "2027-01-03T07:00:00Z"),
        day("2027-01-03", "reading"),
        list("last", "2027-01-04T07:00:00Z", "Reading | #habits/reading"),
        day("2027-01-04", "reading", "running"),
      )

    assertEquals(
      listOf(
        ShownDay(LocalDate(2027, 1, 1), 0, 0, emptyList(), listOf(ShownHabit("drink_water", "drink water", true))),
        ShownDay(LocalDate(2027, 1, 2), 0, 1, emptyList(), listOf(ShownHabit("reading", "Reading", false))),
        ShownDay(LocalDate(2027, 1, 3), 0, 0, emptyList(), listOf(ShownHabit("reading", "reading", true))),
        ShownDay(LocalDate(2027, 1, 4), 1, 1, listOf("running"), listOf(ShownHabit("reading", "Reading", true))),
      ),
      answer.days,
    )
    assertEquals(Total(1, 2, 50), answer.total)
    assertEquals(listOf(HabitTotal("reading", "Reading", 1, 2)), answer.habits)
  }

  @Test
  fun `when a habit is renamed or leaves the list then it has its newest label and counts only its own days`() {
    val answer =
      summary(
        LocalDate(2027, 1, 1),
        LocalDate(2027, 1, 3),
        list("a", "2026-12-01T07:00:00Z", "Stretching | #habits/stretching", "Reading | #habits/reading"),
        list("b", "2027-01-02T07:00:00Z", "Walking | #habits/walking", "Reading a book | #habits/reading"),
        list("later", "2027-01-04T07:00:00Z", "Books | #habits/reading"),
        day("2027-01-01", "stretching", "reading"),
        day("2027-01-03", "reading", "stretching"),
      )

    assertEquals(
      listOf(
        HabitTotal("stretching", "Stretching", 1, 1),
        HabitTotal("reading", "Reading a book", 2, 3),
        HabitTotal("walking", "Walking", 0, 2),
      ),
      answer.habits,
    )
    assertEquals(Total(3, 6, 50), answer.total)
  }
}
