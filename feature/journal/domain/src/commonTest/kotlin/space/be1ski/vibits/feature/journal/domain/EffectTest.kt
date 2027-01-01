package space.be1ski.vibits.feature.journal.domain

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.DeleteEvent
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.EventFields
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import kotlin.test.Test
import kotlin.test.assertEquals

private val DATE = LocalDate(2027, 1, 5)

class EffectTest {
  private val december = habitList("2026-12-01T07:00:00Z", "reading" to "Reading")
  private val january = habitList("2027-01-05T06:30:00Z", "reading" to "Reading", "water" to "Drink water")
  private val walking = habitList("2027-01-02T09:00:00Z", "walking" to "Walking")
  private val morning = thought("The river was high.", "2027-01-05T08:00:00Z")
  private val evening = thought("The river was low.", "2027-01-05T20:00:00Z")
  private val full =
    journal(
      lists = listOf(december, january),
      days = listOf(day("2027-01-03", "reading"), day("2027-01-07", "water")),
      thoughts = listOf(morning, evening),
    )

  @Test
  fun `when marks are set then those of the day keep the order of its record`() {
    val cases =
      listOf(
        "water" to "-reading water -stretching running",
        "-water" to "-reading -stretching running",
        "reading" to "water -stretching running reading",
        "-reading" to "-reading water -stretching running",
        "-walking" to "-reading water -stretching running",
        "walking" to "-reading water -stretching running walking",
        "walking reading" to "water -stretching running walking reading",
        "-running walking -water stretching" to "-reading walking stretching",
      )

    val results =
      cases.map { (command, _) ->
        val before = journal(days = listOf(Day(DATE, marks("-reading water -stretching running"))))
        command to changedTo(before, setMarks(command)).days
      }

    assertEquals(cases.map { (command, after) -> command to listOf(Day(DATE, marks(after))) }, results)
  }

  @Test
  fun `when the only mark of a day is taken away then the day is gone`() {
    val before = journal(days = listOf(day("2027-01-03", "reading"), day("2027-01-05", "water"), day("2027-01-07", "water")))

    assertEquals(journal(days = listOf(day("2027-01-03", "reading"), day("2027-01-07", "water"))), changedTo(before, setMarks("-water")))
  }

  @Test
  fun `when only an unchecked box is left then the day stays`() {
    val before = journal(days = listOf(Day(DATE, marks("-reading water"))))

    assertEquals(journal(days = listOf(Day(DATE, marks("-reading")))), changedTo(before, setMarks("-water")))
  }

  @Test
  fun `when a date has no day then a mark makes one at its place and a taken mark makes none`() {
    val days = listOf(day("2027-01-03", "reading"), day("2027-01-05", "water"), day("2027-01-07", "water"))

    assertEquals(full.copy(days = days), changedTo(full, setMarks("water -reading")))
    assertEquals(full, changedTo(full, setMarks("-water")))
  }

  @Test
  fun `when a new list is put then it stands at the place of its since`() {
    val later = habitList("2027-01-09T07:00:00Z", "walking" to "Walking")
    val sameSecond = habitList("2027-01-05T06:30:00Z", "walking" to "Walking", id = "an id before the other")

    assertEquals(full.copy(lists = listOf(december, january, later)), changedTo(full, newList(later)))
    assertEquals(full.copy(lists = listOf(december, walking, january)), changedTo(full, newList(walking)))
    assertEquals(full.copy(lists = listOf(december, sameSecond, january)), changedTo(full, newList(sameSecond)))
    assertEquals(journal(lists = listOf(walking)), changedTo(emptyJournal, newList(walking)))
  }

  @Test
  fun `when a new list has an id that is there then nothing changes`() {
    assertEquals(full, changedTo(full, newList(december.copy(habits = walking.habits))))
  }

  @Test
  fun `when a new list has the habits of the newest then nothing changes`() {
    assertEquals(full, changedTo(full, newList(january.copy(id = "another", since = moment("2027-01-09T07:00:00Z")))))
  }

  @Test
  fun `when a new list has the habits of an older list then it is put`() {
    val again = december.copy(id = "again", since = moment("2027-01-09T07:00:00Z"))

    assertEquals(full.copy(lists = listOf(december, january, again)), changedTo(full, newList(again)))
  }

  @Test
  fun `when a list is edited then its habits are replaced and its place stays`() {
    val edited = december.copy(habits = walking.habits)

    assertEquals(full.copy(lists = listOf(edited, january)), changedTo(full, editOf(edited)))
  }

  @Test
  fun `when an edited list is gone then nothing changes`() {
    assertEquals(full, changedTo(full, editOf(walking)))
  }

  @Test
  fun `when a list is deleted then only the list is gone`() {
    val twin = december.copy(id = "twin", since = moment("2027-01-09T07:00:00Z"))

    assertEquals(full, changedTo(full.copy(lists = full.lists + twin), DeleteHabitList("command", twin.id, twin.habits)))
    assertEquals(full, changedTo(full, DeleteHabitList("command", walking.id, walking.habits)))
  }

  @Test
  fun `when a thought is new then it stands between the older and the newer`() {
    val noon = thought("The river was calm.", "2027-01-05T12:00:00Z", id = "an id before the others")
    val sameSecond = thought("The bridge was dry.", "2027-01-05T08:00:00Z", id = "an id before the other")

    assertEquals(
      full.copy(thoughts = listOf(morning, noon, evening)),
      changedTo(full, PutThought("command", noon.id, noon.text, noon.writtenAt, base = null)),
    )
    assertEquals(
      full.copy(thoughts = listOf(sameSecond, morning, evening)),
      changedTo(full, PutThought("command", sameSecond.id, sameSecond.text, sameSecond.writtenAt, base = null)),
    )
  }

  @Test
  fun `when a thought is edited then only its text changes`() {
    val withFile = morning.copy(hiddenContent = true)
    val edit = PutThought("command", morning.id, "The river was very high.", moment("2027-01-09T07:00:00Z"), morning.text)

    assertEquals(
      full.copy(thoughts = listOf(withFile.copy(text = "The river was very high."), evening)),
      changedTo(full.copy(thoughts = listOf(withFile, evening)), edit),
    )
  }

  @Test
  fun `when an edited thought is gone then it comes back at its place`() {
    val edit = PutThought("command", morning.id, "The river was very high.", morning.writtenAt, morning.text)

    assertEquals(
      full.copy(thoughts = listOf(morning.copy(text = "The river was very high."), evening)),
      changedTo(full.copy(thoughts = listOf(evening)), edit),
    )
  }

  @Test
  fun `when a thought is deleted then only the thought is gone`() {
    assertEquals(full.copy(thoughts = listOf(evening)), changedTo(full, DeleteThought("command", morning.id, morning.text)))
  }

  @Test
  fun `when a command is about elapsed habits then nothing changes`() {
    assertEquals(full, changedTo(full, DeleteEvent("command", "haircut", moment("2027-01-04T12:00:00Z"), EventFields(note = null))))
  }

  /** A crash can leave a command in the queue whose result is stored, so every result has to stay as it is the second time. */
  private fun changedTo(
    before: Journal,
    command: Command,
  ): Journal {
    val after = effect(before, command)
    assertEquals(after, effect(after, command), "$command once more")
    return after
  }

  private fun setMarks(marks: String) = SetMarks("command", DATE, marks(marks))

  private fun newList(list: HabitList) = PutHabitList("command", list.id, list.since, list.habits, january.habits)

  private fun editOf(list: HabitList) = PutHabitList("command", list.id, since = null, list.habits, base = january.habits)

  /** `-water` is a mark that is not done. */
  private fun marks(text: String): List<Mark> = text.split(" ").map { Mark(it.removePrefix("-"), done = !it.startsWith("-")) }
}
