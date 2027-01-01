package space.be1ski.vibits.feature.journal.domain

import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonObject
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DeleteEvent
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.EventFields
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.moment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QueueRulesTest {
  private val made = moment("2027-01-05T08:00:00Z")
  private val cached = habitList("2026-12-01T07:00:00Z", "reading" to "Reading", "water" to "Drink water")
  private val walking = habitList("2027-01-05T06:30:00Z", "reading" to "Reading", "walking" to "Walking")

  @Test
  fun `when nothing is held then the first entry is sent`() {
    assertEquals("1", next(marks("1", 5, "water"), marks("2", 5, "water")))
  }

  @Test
  fun `when nothing waits then nothing is sent`() {
    assertNull(next())
    assertNull(next(refused(marks("1", 5, "water")), refused(text("2", "river"))))
  }

  @Test
  fun `when a creation is held then its edit and its deletion are blocked and another thought is sent`() {
    assertNull(next(refused(text("1", "river")), edit("2", "river"), deletion("3", "river")))
    assertEquals("3", next(refused(text("1", "river")), edit("2", "river"), text("3", "bridge")))
  }

  @Test
  fun `when the edit of a thought is held then its deletion is blocked`() {
    assertNull(next(refused(edit("1", "river")), deletion("2", "river")))
  }

  @Test
  fun `when a mark is held then the same habit is blocked on that day alone`() {
    assertNull(next(refused(marks("1", 5, "water")), marks("2", 5, "water")))
    assertNull(next(refused(marks("1", 5, "water")), marks("2", 5, "-water")))
    assertNull(next(refused(marks("1", 5, "-water")), marks("2", 5, "water")))
    assertEquals("2", next(refused(marks("1", 5, "water")), marks("2", 6, "water")))
    assertEquals("2", next(refused(marks("1", 5, "water")), marks("2", 5, "reading")))
    assertEquals("2", next(refused(marks("1", 5, "in no list")), marks("2", 6, "in no list")))
  }

  @Test
  fun `when one of several marks is blocked then the others block what follows`() {
    assertNull(next(refused(marks("1", 5, "water")), marks("2", 5, "-water", "reading"), marks("3", 5, "-reading")))
    assertEquals("3", next(refused(marks("1", 5, "water")), marks("2", 5, "-water", "reading"), marks("3", 6, "-reading")))
  }

  @Test
  fun `when only a held list brings a habit then its marks are blocked until the cache has it`() {
    val queue = arrayOf(refused(newList("1", walking)), marks("2", 5, "walking"))

    assertNull(next(*queue))
    assertNull(next(refused(newList("1", walking)), marks("2", 5, "-walking")))
    assertEquals("2", next(*queue, lists = listOf(cached, walking)))
    assertEquals("2", next(refused(newList("1", walking)), marks("2", 5, "reading")))
  }

  @Test
  fun `when a held edit brings a habit then its marks are blocked too`() {
    val edit = waiting(PutHabitList("1", cached.id, since = null, walking.habits, cached.habits))

    assertNull(next(refused(edit), marks("2", 5, "walking")))
  }

  @Test
  fun `when a list is blocked then the marks of its habits are blocked with it`() {
    assertNull(next(refused(waiting(DeleteHabitList("1", cached.id, cached.habits))), newList("2", walking), marks("3", 5, "walking")))
  }

  @Test
  fun `when a list command is held then every other one is blocked`() {
    val delete = waiting(DeleteHabitList("1", "one list", cached.habits))
    val edit = waiting(PutHabitList("2", "another list", since = null, cached.habits, cached.habits))

    assertNull(next(refused(delete), edit))
    assertNull(next(refused(edit), delete))
    assertNull(next(refused(edit), newList("3", walking)))
    assertEquals("3", next(refused(delete), edit, text("3", "river")))
  }

  @Test
  fun `when a command is about elapsed habits then it blocks nothing and is not blocked`() {
    val delete = waiting(DeleteEvent("1", "water", made, EventFields(note = null)))

    assertEquals("2", next(refused(delete), marks("2", 5, "water")))
    assertEquals("1", next(refused(marks("2", 5, "water")), delete))
  }

  private fun next(
    vararg queue: Unsent,
    lists: List<HabitList> = listOf(cached),
  ): String? =
    queue
      .asList()
      .nextToSend(lists)
      ?.command
      ?.id

  private fun refused(entry: Unsent) = entry.copy(error = JsonObject(emptyMap()))

  private fun waiting(command: Command) = Unsent(command, made, error = null)

  /** `-water` takes the mark away. */
  private fun marks(
    id: String,
    day: Int,
    vararg habits: String,
  ) = waiting(SetMarks(id, LocalDate(2027, 1, day), habits.map { Mark(it.removePrefix("-"), done = !it.startsWith("-")) }))

  private fun text(
    id: String,
    thought: String,
  ) = waiting(PutThought(id, thought, "text", made, base = null))

  private fun edit(
    id: String,
    thought: String,
  ) = waiting(PutThought(id, thought, "new text", made, base = "text"))

  private fun deletion(
    id: String,
    thought: String,
  ) = waiting(DeleteThought(id, thought, base = "new text"))

  private fun newList(
    id: String,
    list: HabitList,
  ) = waiting(PutHabitList(id, list.id, list.since, list.habits, cached.habits))
}
