package space.be1ski.vibits.server.daily

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.server.Query
import space.be1ski.vibits.server.Read
import space.be1ski.vibits.server.Record
import space.be1ski.vibits.server.play
import space.be1ski.vibits.server.record
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

private val MORNING = Instant.parse("2027-01-05T07:10:00Z")
private val EVENING = Instant.parse("2027-01-05T20:30:00Z")

class DailyTest {
  private fun read(vararg records: Record): DailyHabits = assertIs<DailyHabits>(readDaily("elapsed").answer(records.toList()))

  /** The habits of a list that is the only record. */
  private fun habitsOf(content: String): List<Habit> = read(record("list", content, MORNING)).lists.single().habits

  private fun done(vararg habits: String) = habits.map { Mark(it, done = true) }

  @Test
  fun `when the example of the read is played then the answer is that of the file`() = play("daily")

  @Test
  fun `when daily habits are read then records with either marker are asked for`() {
    val query = Query.Own("content.contains(\"#habits\") || content.contains(\"#daily\")")
    val date = LocalDate(2027, 1, 5)

    assertEquals(query, readDaily("elapsed").query)
    assertEquals(query, readSummary(Read.Summary(date, date, TimeZone.UTC), "elapsed", MORNING).query)
  }

  @Test
  fun `when a tag in a day has no id then it is no mark`() {
    val answer = read(record("day", "#habits/daily 2027-01-05\n\n#habits/\u001C\n#habits/\n#habits/water\n", MORNING))

    assertEquals(done("water"), answer.days.single().marks)
  }

  @Test
  fun `when a date has several records then its day is their union in the order of the older one first`() {
    val answer =
      read(
        record("a", "#habits/daily 2027-01-05\n\n#habits/reading\n- [ ] #habits/water\n- [x] #habits/walking\n", EVENING),
        record("b", "#habits/daily 2027-01-05\n\n- [x] #habits/water\n- [ ] #habits/reading\n- [ ] #habits/stretching\n", MORNING),
      )

    val marks = listOf(Mark("water", true), Mark("reading", true), Mark("stretching", false), Mark("walking", true))
    assertEquals(listOf(Day(LocalDate(2027, 1, 5), marks)), answer.days)
  }

  @Test
  fun `when two records of a date are of one second then the smaller id comes first`() {
    val answer =
      read(
        record("b", "#habits/daily 2027-01-05\n\n#habits/reading\n", MORNING),
        record("a", "#habits/daily 2027-01-05\n\n#habits/water\n", MORNING),
      )

    assertEquals(done("water", "reading"), answer.days.single().marks)
  }

  @Test
  fun `when a day has an old header or old tags then it is read all the same`() {
    listOf(
      "#daily 2027-01-05\n\n- [x] #habit/reading\n",
      "\n\n#Habits/Daily 2027-01-05 a fine day\r\n#habits/reading\r\n",
      "#DAILY\u00A02027-01-05 #habits/reading",
    ).forEach { content ->
      assertEquals(listOf(Day(LocalDate(2027, 1, 5), done("reading"))), read(record("day", content, MORNING)).days, content)
    }
  }

  @Test
  fun `when days are read then they go by date and those that name no habit are left out`() {
    val answer =
      read(
        record("c", "#habits/daily 2027-01-05\n\n#habits/reading\n", MORNING),
        record("b", "#habits/daily 2027-01-06\n\nA quiet day\n", MORNING),
        record("a", "#habits/daily 2026-12-31\n\n- [ ] #habits/reading\n", EVENING),
      )

    assertEquals(listOf(LocalDate(2026, 12, 31), LocalDate(2027, 1, 5)), answer.days.map { it.date })
    assertEquals(listOf(Mark("reading", false)), answer.days.first().marks)
  }

  @Test
  fun `when a color is missing or written in another way then the list has the one in capitals that is shown`() {
    assertEquals(
      listOf(
        Habit("reading", "Reading", "#FF9800"),
        Habit("water", "Water", "#4CAF50"),
        Habit("walking", "Walking", "#4CAF50"),
        Habit("cycling", "Cycling", "#2196F3"),
      ),
      habitsOf(
        "#habits/config\n\nReading | #habits/reading | #ff9800\nWater | #habits/water\nWalking | #habits/walking | green\n" +
          "Cycling | #habits/cycling | #802196f3\n",
      ),
    )
  }

  @Test
  fun `when a list has a habit without an id or no habits at all then it is read as it is`() {
    assertEquals(listOf(Habit("", "Reading", "#FF9800")), habitsOf("#habits/config\n\nReading | #habits/ | #FF9800\n"))
    assertEquals(emptyList(), habitsOf("#habits/config"))
  }

  @Test
  fun `when a list has an old header or bare lines then its habits are read`() {
    listOf(
      "#habits/config\n- [ ] reading\n- [ ] water" to listOf("-_[_]_reading", "-_[_]_water"),
      "#habits_config\nReading | #habit/reading" to listOf("reading"),
      "#Habits_Config\nReading | #habits/reading" to listOf("reading"),
      "#habits/config\n#habits/config_backup" to listOf("config_backup"),
      "#habits/config\nreading\nreading\nwater" to listOf("reading", "water"),
    ).forEach { (content, ids) -> assertEquals(ids, habitsOf(content).map { it.id }, content) }
  }

  @Test
  fun `when a record is neither a list nor a day then it is in none of them`() {
    val answer =
      read(
        record("a", "Notes about #habits/config\nReading | #habits/reading", MORNING),
        record("b", "Notes about #habits/daily 2027-01-05\n#habits/reading", MORNING),
        record("c", "#habits/daily\n#habits/reading", MORNING),
        record("d", "#elapsed/config\n\n#habits/reading", MORNING),
      )

    assertEquals(DailyHabits(emptyList(), emptyList()), answer)
  }

  @Test
  fun `when lists are read then they go by their moment and those of one second by id`() {
    val answer =
      read(
        record("c", "#habits/config\n", MORNING),
        record("b", "#habits/config\n", EVENING),
        record("a", "#habits/config\n", EVENING),
        record("d", "#habits/config\n", Instant.parse("2026-12-01T07:00:00Z")),
      )

    assertEquals(listOf("d", "c", "a", "b"), answer.lists.map { it.id })
    assertEquals(listOf("2026-12-01T07:00:00Z", "2027-01-05T07:10:00Z"), answer.lists.take(2).map { it.since.toString() })
  }
}
