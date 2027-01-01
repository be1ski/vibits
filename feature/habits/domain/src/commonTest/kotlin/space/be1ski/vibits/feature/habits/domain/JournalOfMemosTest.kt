package space.be1ski.vibits.feature.habits.domain

import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class JournalOfMemosTest {
  @Test
  fun `when there are no memos then the journal is empty`() {
    assertEquals(emptyJournal, journalOf(emptyList()))
  }

  @Test
  fun `when a moment has a part of a second then it is cut to whole seconds`() {
    val journal =
      journalOf(memo("list", "#habits/config\n\nWater", "2027-01-05T08:00:00.999Z"), memo("a", "Text", "2027-01-05T09:00:00.001Z"))

    assertEquals(moment("2027-01-05T08:00:00Z"), journal.lists.single().since)
    assertEquals(moment("2027-01-05T09:00:00Z"), journal.thoughts.single().writtenAt)
  }

  @Test
  fun `when a memo has no time of its creation then that of its last change counts`() {
    val changed = Instant.parse("2027-01-05T08:00:00Z")

    val journal =
      journalOf(listOf(Memo("memos/a", "#habits/config\n\nWater", updateTime = changed), Memo("memos/b", "Text", updateTime = changed)))

    assertEquals(moment("2027-01-05T08:00:00Z"), journal.lists.single().since)
    assertEquals(listOf(thought("Text", "2027-01-05T08:00:00Z", id = "b")), journal.thoughts)
  }

  @Test
  fun `when a list or a thought has no time at all then it is left out but a day stays`() {
    val journal =
      journalOf(
        listOf(
          Memo("memos/a", "#habits/config\n\nWater"),
          Memo("memos/b", "Text"),
          Memo("memos/c", "#habits/daily 2027-01-05\n\n#habits/water"),
        ),
      )

    assertEquals(Journal(lists = emptyList(), days = listOf(day("2027-01-05", "water")), thoughts = emptyList()), journal)
  }

  @Test
  fun `when a list has no time at all then it can still be opened as the oldest one`() {
    val list = habitListOf(Memo("memos/a", "#habits/config\n\nDrink water | #habits/water | #2196F3"))

    assertEquals(HabitList("a", moment("1970-01-01T00:00:00Z"), listOf(Habit("water", "Drink water", "#2196F3"))), list)
  }

  @Test
  fun `when memos and habits come into the journal then their ids have no prefix`() {
    val journal =
      journalOf(
        memo("list", "#habits/config\n\nDrink water | #habits/water | #2196F3", "2027-01-05T08:00:00Z"),
        memo("day", "#habits/daily 2027-01-05\n\n#habits/water\n#habit/old", "2027-01-05T09:00:00Z"),
        memo("text", "Text", "2027-01-05T10:00:00Z"),
      )

    assertEquals("list", journal.lists.single().id)
    assertEquals(listOf(Habit("water", "Drink water", "#2196F3")), journal.lists.single().habits)
    assertEquals(listOf(day("2027-01-05", "water", "old")), journal.days)
    assertEquals("text", journal.thoughts.single().id)
  }

  @Test
  fun `when a date has two memos then it is one day with the marks of the older one first`() {
    val older = memo("z", "#habits/daily 2027-01-05\n\n- [ ] #habits/gym\n- [x] #habits/read", "2027-01-05T08:00:00Z")
    val newer = memo("a", "#habits/daily 2027-01-05\n\n#habits/water\n#habits/gym\n- [ ] #habits/read", "2027-01-05T09:00:00Z")

    listOf(listOf(older, newer), listOf(newer, older)).forEach { memos ->
      assertEquals(listOf(day("2027-01-05", "gym", "read", "water")), journalOf(memos).days)
    }
  }

  @Test
  fun `when one of two memos of a date has only the time of its last change then that time puts it in order`() {
    val changedFirst =
      Memo("memos/z", "#habits/daily 2027-01-05\n\n#habits/gym", updateTime = Instant.parse("2027-01-05T08:00:00Z"))
    val createdLater = memo("a", "#habits/daily 2027-01-05\n\n#habits/water", "2027-01-05T09:00:00Z")
    val undated = Memo("memos/0", "#habits/daily 2027-01-05\n\n#habits/read")

    assertEquals(listOf(day("2027-01-05", "gym", "water", "read")), journalOf(undated, createdLater, changedFirst).days)
  }

  @Test
  fun `when a box is not checked then its mark stays as not done`() {
    val journal = journalOf(memo("a", "#habits/daily 2027-01-05\n\n- [ ] #habits/gym\n- [x] #habits/read", "2027-01-05T08:00:00Z"))

    assertEquals(listOf(Mark("gym", done = false), Mark("read", done = true)), journal.days.single().marks)
  }

  @Test
  fun `when a memo of a day names no habit then there is no such day`() {
    assertEquals(emptyJournal, journalOf(memo("a", "#daily 2027-01-05\nRain", "2027-01-05T08:00:00Z")))
  }

  @Test
  fun `when a color is in small letters or missing then it is in capitals or that of today`() {
    val journal =
      journalOf(memo("a", "#habits/config\n\nGym | #habits/gym | #ff9800\nRead | #habits/read\nWater", "2027-01-05T08:00:00Z"))

    assertEquals(
      listOf(Habit("gym", "Gym", "#FF9800"), Habit("read", "Read", "#4CAF50"), Habit("Water", "Water", "#4CAF50")),
      journal.lists.single().habits,
    )
  }

  @Test
  fun `when a memo is neither a list nor a day then it is a thought with its whole text`() {
    val journal =
      journalOf(
        memo("a", " Went to the #habits/gym\n", "2027-01-05T08:00:00Z"),
        memo("b", "#habits/daily tomorrow", "2027-01-05T09:00:00Z"),
      )

    assertEquals(
      listOf(
        thought(" Went to the #habits/gym\n", "2027-01-05T08:00:00Z", id = "a"),
        thought("#habits/daily tomorrow", "2027-01-05T09:00:00Z", id = "b"),
      ),
      journal.thoughts,
    )
  }

  @Test
  fun `when memos come in any order then the journal has the order of the reads`() {
    val memos =
      listOf(
        memo("text 2", "Later", "2027-01-06T08:00:00Z"),
        memo("day 2", "#habits/daily 2027-01-06\n\n#habits/gym", "2027-01-01T08:00:00Z"),
        memo("list b", "#habits/config\n\nGym", "2027-01-05T08:00:00.100Z"),
        memo("text b", "B", "2027-01-05T08:00:00.100Z"),
        memo("list a", "#habits/config\n\nGym", "2027-01-05T08:00:00.900Z"),
        memo("text a", "A", "2027-01-05T08:00:00.900Z"),
        memo("day 1", "#habits/daily 2027-01-05\n\n#habits/gym", "2027-01-06T08:00:00Z"),
        memo("list 0", "#habits/config\n\nGym", "2027-01-04T08:00:00Z"),
      )

    val journal = journalOf(memos)

    assertEquals(listOf("list 0", "list a", "list b"), journal.lists.map { it.id })
    assertEquals(listOf(day("2027-01-05", "gym"), day("2027-01-06", "gym")), journal.days)
    assertEquals(listOf("text a", "text b", "text 2"), journal.thoughts.map { it.id })
  }

  private fun journalOf(vararg memos: Memo): Journal = journalOf(memos.toList())

  private fun memo(
    id: String,
    content: String,
    createTime: String,
  ): Memo = Memo("memos/$id", content, createTime = Instant.parse(createTime), updateTime = Instant.parse("2027-02-01T00:00:00Z"))
}
