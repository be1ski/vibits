package space.be1ski.vibits.contract

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class ReadingTest {
  private val date = LocalDate(2027, 1, 5)
  private val reading = Habit("reading", "Reading", "#4CAF50")
  private val water = Habit("water", "Drink water", "#2196F3")

  private fun list(
    id: String,
    since: String,
    habits: List<Habit> = listOf(reading, water),
  ) = HabitList(id, Moment(Instant.parse(since)), habits)

  private fun day(vararg marks: Pair<String, Boolean>) = Day(date, marks.map { (habit, done) -> Mark(habit, done) })

  @Test
  fun `when a list is made shortly before midnight then the zone of the reader decides from which day it counts`() {
    val lists = listOf(list("first", "2026-12-01T07:00:00Z"), list("late", "2027-01-04T22:30:00Z"))

    assertEquals("late", lists.listOn(LocalDate(2027, 1, 4), UtcOffset(hours = 1).asTimeZone())?.id)
    assertEquals("first", lists.listOn(LocalDate(2027, 1, 4), UtcOffset(hours = 2).asTimeZone())?.id)
    assertEquals("late", lists.listOn(LocalDate(2027, 1, 5), UtcOffset(hours = 2).asTimeZone())?.id)
  }

  @Test
  fun `when a date has several lists then the last one counts for the whole day and those of one second go by id`() {
    val morning = list("z", "2027-01-05T06:00:00Z")
    val evening = list("a", "2027-01-05T20:00:00Z")
    val sameSecond = list("b", "2027-01-05T20:00:00Z")

    assertEquals("a", listOf(morning, evening).listOn(date, TimeZone.UTC)?.id)
    assertEquals("b", listOf(sameSecond, evening, morning).listOn(date, TimeZone.UTC)?.id)
  }

  @Test
  fun `when a date is before the first list then it has none and later dates keep the last one`() {
    val lists = listOf(list("first", "2027-01-05T06:00:00Z"))

    assertNull(lists.listOn(LocalDate(2027, 1, 4), TimeZone.UTC))
    assertNull(emptyList<HabitList>().listOn(date, TimeZone.UTC))
    assertEquals("first", lists.listOn(LocalDate(2028, 2, 29), TimeZone.UTC)?.id)
  }

  @Test
  fun `when a date has a list then its habits are shown in their order and done marks outside it are extra in the order of the day`() {
    val day = day("running" to true, "water" to true, "stretching" to false, "cycling" to true, "reading" to false)

    assertEquals(
      ShownDay(
        date = date,
        done = 1,
        of = 2,
        extra = listOf("running", "cycling"),
        habits = listOf(ShownHabit("reading", "Reading", false), ShownHabit("water", "Drink water", true)),
      ),
      shownDay(date, list("list", "2027-01-05T06:00:00Z"), day),
    )
  }

  @Test
  fun `when a date with a list has no marks then nothing of it is done`() {
    assertEquals(
      ShownDay(
        date = date,
        done = 0,
        of = 2,
        extra = emptyList(),
        habits = listOf(ShownHabit("reading", "Reading", false), ShownHabit("water", "Drink water", false)),
      ),
      shownDay(date, list("list", "2027-01-05T06:00:00Z"), null),
    )
  }

  @Test
  fun `when a date has no list or an empty one then it shows its own marks and is not counted`() {
    listOf(null, list("empty", "2027-01-05T06:00:00Z", habits = emptyList())).forEach { list ->
      assertEquals(
        ShownDay(
          date = date,
          done = 0,
          of = 0,
          extra = emptyList(),
          habits = listOf(ShownHabit("drink_more_water", "drink more water", true), ShownHabit("reading", "reading", false)),
        ),
        shownDay(date, list, day("drink_more_water" to true, "reading" to false)),
      )
      assertEquals(ShownDay(date, 0, 0, emptyList(), emptyList()), shownDay(date, list, null))
    }
  }

  @Test
  fun `when a percentage is worked out then it is a 32-bit quotient cut to a whole number`() {
    assertNull(percent(0, 0))
    listOf(
      Triple(0, 7, 0),
      Triple(1, 3, 33),
      Triple(2, 3, 66),
      Triple(3, 4, 75),
      Triple(53, 100, 52),
      Triple(59, 100, 58),
      Triple(7, 7, 100),
    ).forEach { (done, of, expected) -> assertEquals(expected, percent(done, of), "$done of $of") }
  }
}
