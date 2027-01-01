package space.be1ski.vibits.feature.journal.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import kotlinx.serialization.json.Json
import space.be1ski.vibits.contract.isNewDailyHabitId
import space.be1ski.vibits.feature.journal.domain.Journal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class DemoDataTest {
  private val today = LocalDate(2027, 1, 5)
  private val zone = TimeZoneContext.System.get("Asia/Tokyo")
  private val journal = demoJournal(today, zone)

  private val ids =
    listOf("exercise", "reading", "meditation", "water", "learning", "walking", "no_sugar", "early_sleep")

  @Test
  fun `when the journal is made then it has the eight habits in order`() {
    val habits = journal.lists.single().habits

    assertEquals(ids, habits.map { it.id })
    assertTrue(habits.all { isNewDailyHabitId(it.id) })
  }

  @Test
  fun `when the journal is made then habits have readable labels and hex colors`() {
    val habits = journal.lists.single().habits

    assertEquals(
      listOf("exercise", "reading", "meditation", "water", "learning", "walking", "no sugar", "early sleep"),
      habits.map { it.label },
    )
    assertTrue(habits.all { Regex("#[0-9A-F]{6}").matches(it.color) })
  }

  @Test
  fun `when the journal is made then the list begins 18 months ago at eight in the zone`() {
    val list = journal.lists.single()

    assertEquals("demo_list", list.id)
    assertEquals(Instant.parse("2025-07-04T23:00:00Z"), list.since.instant)
  }

  @Test
  fun `when the journal is made then days are ascending from the first day to today`() {
    val dates = journal.days.map { it.date }

    assertTrue(dates.all { it >= LocalDate(2025, 7, 5) && it <= today })
    assertTrue(dates.zipWithNext().all { (previous, next) -> previous < next })
  }

  @Test
  fun `when the journal is made then each day marks habits of the list once`() {
    journal.days.forEach { day ->
      val habits = day.marks.map { it.habit }

      assertTrue(habits.isNotEmpty())
      assertEquals(habits.distinct(), habits)
      assertTrue(ids.containsAll(habits))
      assertTrue(day.marks.all { it.done })
    }
  }

  @Test
  fun `when the journal is made then it has a long history`() {
    assertTrue(journal.days.size > 300)
    assertTrue(journal.thoughts.size > 40)
  }

  @Test
  fun `when the journal is made then thoughts are unique and ordered and before today`() {
    val thoughts = journal.thoughts
    val todayStart = Instant.parse("2027-01-04T15:00:00Z")

    assertEquals(thoughts.size, thoughts.map { it.id }.toSet().size)
    assertTrue(thoughts.zipWithNext().all { (previous, next) -> previous.writtenAt <= next.writtenAt })
    assertTrue(thoughts.all { it.writtenAt.instant < todayStart })
  }

  @Test
  fun `when the arguments are the same then the journals are equal`() {
    assertEquals(journal, demoJournal(today, zone))
  }

  @Test
  fun `when the journal is encoded and decoded then it stays the same`() {
    assertEquals(journal, Json.decodeFromString<Journal>(Json.encodeToString(journal)))
  }
}
