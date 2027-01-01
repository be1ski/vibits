package space.be1ski.vibits.server.elapsed

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.ElapsedHabitNumbers
import space.be1ski.vibits.contract.ElapsedHabits
import space.be1ski.vibits.contract.ElapsedPeriod
import space.be1ski.vibits.contract.Event
import space.be1ski.vibits.contract.Problem
import space.be1ski.vibits.server.ElapsedSettings
import space.be1ski.vibits.server.Query
import space.be1ski.vibits.server.Read
import space.be1ski.vibits.server.Record
import space.be1ski.vibits.server.elapsedSettings
import space.be1ski.vibits.server.record
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ElapsedNumbersTest {
  private val habits = habits(HAIRCUT)

  private fun read(
    records: List<Record>,
    from: LocalDate? = null,
    to: LocalDate? = null,
    settings: ElapsedSettings = elapsedSettings,
  ): ElapsedHabits = assertIs<ElapsedHabits>(readElapsed(Read.Elapsed(from, to), settings, now).answer(records))

  private fun numbers(
    records: List<Record>,
    from: LocalDate? = null,
    to: LocalDate? = null,
  ): ElapsedHabitNumbers = read(records, from, to).habits.single()

  @Test
  fun `when elapsed habits are read then every record with a tag of the prefix is asked for`() {
    val query = readElapsed(Read.Elapsed(null, null), threeHoursAhead, now).query

    assertEquals(Query.Everything("""tags.exists(t, t.startsWith("other/"))"""), query)
  }

  @Test
  fun `when there are no records then there are no habits and no problems`() {
    assertEquals(ElapsedHabits("UTC", null, null, emptyList(), emptyList()), read(emptyList()))
  }

  @Test
  fun `when a habit has no events then its lengths are the time since the start`() {
    assertEquals(
      ElapsedHabitNumbers(
        id = "haircut",
        label = "Haircut",
        color = "#607D8B",
        startedAt = moment("2026-11-01T12:00:00Z"),
        sinceLast = 65.25,
        total = 0,
        longest = 65.25,
        average = 65.25,
        period = ElapsedPeriod(emptyList(), null, null),
      ),
      numbers(listOf(habits)),
    )
  }

  @Test
  fun `when the open interval is the longest then it counts for longest and not for average`() {
    val numbers = numbers(listOf(habits, events("2026-11", "haircut 2026-11-11T12:00:00", "haircut 2026-11-02T12:00:00")))

    assertEquals(listOf(55.25, 55.25, 5.0), listOf(numbers.sinceLast, numbers.longest, numbers.average))
    assertEquals(2, numbers.total)
  }

  @Test
  fun `when a length is no whole number then it has three decimals`() {
    val numbers = numbers(listOf(habits, events("2026-11", "haircut 2026-11-01T12:01:00", "haircut 2026-11-01T12:03:00")))

    assertEquals(listOf(65.248, 65.248, 0.001), listOf(numbers.sinceLast, numbers.longest, numbers.average))
  }

  @Test
  fun `when the last event is ahead of the clock then nothing has passed since`() {
    val numbers = numbers(listOf(habits, events("2027-01", "haircut 2027-01-05T18:01:00")))

    assertEquals(0.0, numbers.sinceLast)
    assertEquals(65.251, numbers.longest)
  }

  @Test
  fun `when a period is asked for then both its dates count in the zone of the records`() {
    val records =
      listOf(
        record("habits", "#other/config\n\nHaircut | #other/haircut | #607D8B | 2026-11-01T12:00:00\n", now),
        record(
          "2026-12",
          "#other/log 2026-12\n\n" +
            "#other/haircut 2026-12-01T00:00:00\n#other/haircut 2026-12-10T23:59:59 short\n#other/haircut 2026-12-11T00:00:00\n",
          now,
        ),
        record("2026-11", "#other/log 2026-11\n\n#other/haircut 2026-11-30T23:59:59\n", now),
      )
    val answer = read(records, LocalDate(2026, 12, 1), LocalDate(2026, 12, 10), threeHoursAhead)

    assertEquals("+03:00", answer.zone)
    assertEquals(LocalDate(2026, 12, 1) to LocalDate(2026, 12, 10), answer.from to answer.to)
    val habit = answer.habits.single()
    assertEquals("2026-11-01T12:00:00+03:00", habit.startedAt.toString())
    assertEquals(4, habit.total)
    assertEquals(
      ElapsedPeriod(
        listOf(Event(moment("2026-12-01T00:00:00+03:00"), null), Event(moment("2026-12-10T23:59:59+03:00"), "short")),
        longest = 10.0,
        average = 5.0,
      ),
      habit.period,
    )
    assertEquals(
      listOf("2026-12-01T00:00:00+03:00", "2026-12-10T23:59:59+03:00"),
      habit.period.events.map { it.at.toString() },
    )
  }

  @Test
  fun `when a side of the period is not given then it is open and an interval counts where it ends`() {
    val records = listOf(habits, events("2026-11", "haircut 2026-11-11T12:00:00"), events("2026-12", "haircut 2026-12-01T12:00:00"))

    fun lengths(
      from: LocalDate?,
      to: LocalDate?,
    ) = numbers(records, from, to).period.let { Triple(it.events.size, it.longest, it.average) }

    assertEquals(Triple(2, 20.0, 15.0), lengths(null, null))
    assertEquals(Triple(1, 20.0, 20.0), lengths(LocalDate(2026, 12, 1), null))
    assertEquals(Triple(1, 10.0, 10.0), lengths(null, LocalDate(2026, 11, 30)))
    assertEquals(Triple(0, null, null), lengths(LocalDate(2027, 1, 1), null))
  }

  @Test
  fun `when one of the records is damaged then there are no numbers and the problem names it`() {
    val answer = read(listOf(habits, events("2027-01", "haircut 2027-01-04T12:00")))

    assertEquals(emptyList(), answer.habits)
    assertEquals(listOf(Problem("2027-01", "line 3 is not an event of the month")), answer.problems)
  }

  @Test
  fun `when a thought only has the tag then it is a problem and the numbers stay`() {
    val answer = read(listOf(habits, record("note", "Went for a #elapsed/haircut", now)))

    assertEquals(listOf("haircut"), answer.habits.map { it.id })
    assertEquals(listOf("note"), answer.problems.map { it.record })
  }

  @Test
  fun `when events are left over from a habit that is gone then they are not shown`() {
    val answer = read(listOf(habits, events("2026-12", "plants 2026-12-20T12:00:00")))

    assertEquals(listOf("haircut" to 0), answer.habits.map { it.id to it.total })
    assertEquals(emptyList(), answer.problems)
  }
}
