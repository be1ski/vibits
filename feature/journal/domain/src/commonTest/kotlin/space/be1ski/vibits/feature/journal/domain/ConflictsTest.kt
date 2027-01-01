package space.be1ski.vibits.feature.journal.domain

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConflictsTest {
  private val standing = habitList("2027-01-05T06:30:00Z", "reading" to "Reading")
  private val base = standing.habits
  private val wanted = habitList("2027-01-05T06:30:00Z", "water" to "Drink water").habits
  private val other = habitList("2027-01-05T06:30:00Z", "walking" to "Walking").habits

  @Test
  fun `when a thought is written then its base or the wanted text has to stand there`() {
    fun put(base: String?) = PutThought("command", "thought", "wanted", moment("2027-01-05T08:00:00Z"), base)

    assertEquals(listOf(true, false, false, true), listOf(null, "base", "wanted", "other").map { conflictsOver(it, put("base")) })
    assertEquals(listOf(false, false, true), listOf(null, "wanted", "other").map { conflictsOver(it, put(base = null)) })
  }

  @Test
  fun `when a thought is deleted then its base or nothing has to stand there`() {
    val delete = DeleteThought("command", "thought", "base")

    assertEquals(listOf(false, false, true), listOf(null, "base", "other").map { conflictsOver(it, delete) })
  }

  @Test
  fun `when a list is edited then its base or the wanted habits have to stand there`() {
    val edit = PutHabitList("command", standing.id, since = null, wanted, base)

    assertEquals(listOf(true, false, false, true), listOf(null, base, wanted, other).map { conflictsOver(it, edit) })
    assertTrue(conflicts(journal(lists = listOf(standing.copy(id = "another list"))), edit))
  }

  @Test
  fun `when a list is deleted then its base or nothing has to stand there`() {
    val delete = DeleteHabitList("command", standing.id, base)

    assertEquals(listOf(false, false, true), listOf(null, base, other).map { conflictsOver(it, delete) })
  }

  @Test
  fun `when a list is new then the newest list has to be its base or the wanted one`() {
    assertEquals(
      listOf(true, false, false, true),
      listOf(null, base, wanted, other).map { conflictsOver(it, newList("2027-01-06T07:00:00Z")) },
    )
    assertEquals(
      listOf(false, false, true),
      listOf(null, wanted, other).map { conflictsOver(it, newList("2027-01-06T07:00:00Z", base = null)) },
    )
  }

  @Test
  fun `when a list is new then it has to be later than the newest unless that has its habits`() {
    val earlierEqualLater = listOf("2027-01-05T06:30:01Z", "2027-01-05T06:30:00Z", "2027-01-05T06:29:59Z")

    assertEquals(listOf(false, true, true), earlierEqualLater.map { conflictsOver(base, newList(it)) })
    assertEquals(listOf(false, false, false), earlierEqualLater.map { conflictsOver(wanted, newList(it)) })
  }

  @Test
  fun `when a new list is there already then the newer one behind it does not matter`() {
    val made = HabitList("new", moment("2027-01-04T07:00:00Z"), wanted)

    assertFalse(conflicts(journal(lists = listOf(made, standing)), newList("2027-01-04T07:00:00Z")))
    assertFalse(conflicts(journal(lists = listOf(made.copy(habits = base), standing)), newList("2027-01-04T07:00:00Z")))
  }

  @Test
  fun `when another list has the id of a new one then the newest is asked`() {
    val another = HabitList("new", moment("2027-01-04T07:00:00Z"), wanted)

    assertTrue(conflicts(journal(lists = listOf(another, standing.copy(habits = other))), newList("2027-01-06T07:00:00Z")))
  }

  @Test
  fun `when marks are set then nothing is asked`() {
    assertFalse(conflicts(emptyJournal, SetMarks("command", LocalDate(2027, 1, 5), listOf(Mark("water", done = true)))))
  }

  private fun newList(
    since: String,
    base: List<Habit>? = this.base,
  ) = PutHabitList("command", "new", moment(since), wanted, base)

  /** Another thought stands before the one with [text]. */
  private fun conflictsOver(
    text: String?,
    command: Command,
  ): Boolean {
    val asked = text?.let { thought(it, "2027-01-05T08:00:00Z", id = "thought") }
    return conflicts(journal(thoughts = listOfNotNull(thought("another", "2027-01-05T07:00:00Z"), asked)), command)
  }

  private fun conflictsOver(
    habits: List<Habit>?,
    command: PutHabitList,
  ) = conflicts(journal(lists = listOfNotNull(habits?.let { standing.copy(habits = it) })), command)

  private fun conflictsOver(
    habits: List<Habit>?,
    command: DeleteHabitList,
  ) = conflicts(journal(lists = listOfNotNull(habits?.let { standing.copy(habits = it) })), command)
}
