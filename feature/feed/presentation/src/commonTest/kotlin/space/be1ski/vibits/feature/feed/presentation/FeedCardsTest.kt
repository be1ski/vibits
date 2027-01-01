package space.be1ski.vibits.feature.feed.presentation

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.ShownDay
import space.be1ski.vibits.contract.ShownHabit
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import kotlin.test.Test
import kotlin.test.assertEquals

class FeedCardsTest {
  private val list = habitList("2027-01-04T08:00:00Z", "water" to "Water", "walk" to "Walk", id = "list")
  private val tracked = day("2027-01-05", "water")
  private val note = thought("Buy milk", "2027-01-04T09:00:00Z", id = "note")
  private val all = journal(lists = listOf(list), days = listOf(tracked), thoughts = listOf(note))

  private fun Journal.ids(
    filter: PostFilter = PostFilter.ALL,
    zone: TimeZone = TimeZone.UTC,
  ): List<String> =
    feedCards(this, filter, zone).map { card ->
      when (card) {
        is FeedCard.OfList -> card.list.id
        is FeedCard.OfDay -> card.day.date.toString()
        is FeedCard.OfThought -> card.thought.id
      }
    }

  private fun Journal.shownDay(
    date: String,
    zone: TimeZone = TimeZone.UTC,
  ): FeedCard.OfDay =
    feedCards(this, PostFilter.ALL, zone).filterIsInstance<FeedCard.OfDay>().single { it.day.date == LocalDate.parse(date) }

  @Test
  fun `when the feed shows everything then the newest card comes first`() {
    assertEquals(listOf("2027-01-05", "note", "list"), all.ids())
  }

  @Test
  fun `when a day and thoughts are close then the day stands at the start of its date in UTC wherever the reader is`() {
    val before = thought("Evening", "2027-01-04T23:59:59Z", id = "before")
    val after = thought("Night", "2027-01-05T00:00:01Z", id = "after")
    val journal = journal(days = listOf(tracked), thoughts = listOf(before, after))
    listOf(-11, 0, 12).forEach { hours ->
      assertEquals(listOf("after", "2027-01-05", "before"), journal.ids(zone = UtcOffset(hours = hours).asTimeZone()))
    }
  }

  @Test
  fun `when the cards have one moment then a list comes before a day and a day before a thought and the id decides the rest`() {
    val midnight = "2027-01-05T00:00:00Z"
    val journal =
      journal(
        lists = listOf(habitList(midnight, "water" to "Water", id = "list b"), habitList(midnight, "walk" to "Walk", id = "list a")),
        days = listOf(tracked),
        thoughts = listOf(thought("One", midnight, id = "b"), thought("Two", midnight, id = "a")),
      )

    assertEquals(listOf("list a", "list b", "2027-01-05", "a", "b"), journal.ids())
  }

  @Test
  fun `when a filter is chosen then only its kind is shown`() {
    assertEquals(listOf("list"), all.ids(PostFilter.CONFIG))
    assertEquals(listOf("2027-01-05"), all.ids(PostFilter.HABIT_TRACKING))
    assertEquals(listOf("note"), all.ids(PostFilter.REGULAR))
  }

  @Test
  fun `when the journal is empty then there are no cards`() {
    PostFilter.entries.forEach { assertEquals(emptyList(), emptyJournal.ids(it)) }
  }

  @Test
  fun `when a day has a list then its card counts the habits of that list`() {
    val marked = Day(LocalDate(2027, 1, 5), listOf(Mark("water", done = true), Mark("walk", done = false), Mark("old", done = true)))
    val card = all.copy(days = listOf(marked)).shownDay("2027-01-05")

    assertEquals(list, card.list)
    assertEquals(
      ShownDay(
        date = LocalDate(2027, 1, 5),
        done = 1,
        of = 2,
        extra = listOf("old"),
        habits = listOf(ShownHabit("water", "Water", done = true), ShownHabit("walk", "Walk", done = false)),
      ),
      card.shown,
    )
  }

  @Test
  fun `when a list is made late in the evening then it counts for the date of the reader`() {
    val late = habitList("2027-01-05T22:30:00Z", "water" to "Water", id = "late")
    val journal = all.copy(lists = listOf(list, late))

    assertEquals(late, journal.shownDay("2027-01-05").list)
    assertEquals(list, journal.shownDay("2027-01-05", UtcOffset(hours = 2).asTimeZone()).list)
  }

  @Test
  fun `when a day is older than every list then its card shows the marks by their ids and counts nothing`() {
    val marked = Day(LocalDate(2027, 1, 3), listOf(Mark("cold_water", done = true), Mark("walk", done = false)))
    val card = all.copy(days = listOf(marked)).shownDay("2027-01-03")

    assertEquals(null, card.list)
    assertEquals(0, card.shown.of)
    assertEquals(
      listOf(ShownHabit("cold_water", "cold water", done = true), ShownHabit("walk", "walk", done = false)),
      card.shown.habits,
    )
  }
}
