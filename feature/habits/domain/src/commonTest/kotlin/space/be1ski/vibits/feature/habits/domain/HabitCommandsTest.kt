package space.be1ski.vibits.feature.habits.domain

import kotlinx.datetime.FixedOffsetTimeZone
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.isNewDailyHabitId
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HabitCommandsTest {
  private val newHabits = listOf(Habit("gym", "Gym", "#4CAF50"))
  private val now = moment("2027-01-05T08:00:00Z")

  // saveHabits

  @Test
  fun `when the newest list is from an earlier day then a new one is made on its habits`() {
    val newest = habitList("2027-01-04T23:59:59Z", "water" to "Water")

    assertEquals(newList(base = newest.habits), save(newest))
  }

  @Test
  fun `when there is no list then the first one is made on nothing`() {
    assertEquals(newList(base = null), save(newest = null))
  }

  @Test
  fun `when the newest list is from today then it is edited`() {
    val newest = habitList("2027-01-05T00:00:00Z", "water" to "Water")

    assertEquals(editOf(newest), save(newest))
  }

  @Test
  fun `when the newest list is from tomorrow then it is edited because a new one would lie behind it`() {
    val newest = habitList("2027-01-06T01:00:00Z", "water" to "Water")

    assertEquals(editOf(newest), save(newest))
  }

  @Test
  fun `when the list was made on the date of another zone then the date of this device counts`() {
    val newest = habitList("2027-01-05T02:00:00Z", "water" to "Water")

    assertEquals(editOf(newest), save(newest, TimeZone.UTC))
    assertEquals(newList(base = newest.habits), save(newest, FixedOffsetTimeZone(UtcOffset(hours = -5))))
  }

  private fun save(
    newest: HabitList?,
    zone: TimeZone = TimeZone.UTC,
  ): PutHabitList {
    var made = 0
    return saveHabits(newest, newHabits, now, zone, newId = { "id ${++made}" })
  }

  private fun newList(base: List<Habit>?) = PutHabitList(id = "id 1", list = "id 2", since = now, habits = newHabits, base = base)

  private fun editOf(list: HabitList) = PutHabitList(id = "id 1", list = list.id, since = null, habits = newHabits, base = list.habits)

  // newHabitId

  @Test
  fun `when a name has characters that separate habits then its id has an underscore for them`() {
    listOf(
      "gym" to "gym",
      "Бег" to "Бег",
      " morning run " to "morning_run",
      "morning \t\u00A0run" to "morning_run",
      "Gym | evening" to "Gym_evening",
      "No#1" to "No_1",
      "#habits/gym" to "_habits/gym",
      "#habits/" to "_habits/",
      "#" to "_",
      "|" to "_",
      "a_b" to "a_b",
    ).forEach { (name, id) -> assertEquals(id, newHabitId(name, taken = emptySet()), name) }
  }

  @Test
  fun `when an id is made from any name then the server takes it`() {
    val whitespace = Char.MIN_VALUE..Char.MAX_VALUE
    whitespace.filter { it.isWhitespace() || it in "#|" }.forEach { char ->
      listOf("a${char}b", "${char}a", "a$char", "$char|$char").forEach { name ->
        assertTrue(isNewDailyHabitId(newHabitId(name, taken = setOf("a", "a_b"))), "U+${char.code.toString(16)} in $name")
      }
    }
  }

  @Test
  fun `when an id is taken then the name gets the first free number`() {
    assertEquals("gym_2", newHabitId("gym", taken = setOf("gym")))
    assertEquals("gym_3", newHabitId("gym", taken = setOf("gym", "gym_2")))
    assertEquals("gym_2", newHabitId("gym", taken = setOf("gym", "gym_3")))
    assertEquals("gym_2_2", newHabitId("gym 2", taken = setOf("gym", "gym_2")))
  }

  // habitIds

  @Test
  fun `when a habit is in any list or only in a day then the journal knows its id`() {
    val journal =
      journal(
        lists =
          listOf(
            habitList("2027-01-01T08:00:00Z", "former" to "Former"),
            habitList("2027-01-04T08:00:00Z", "water" to "Water"),
          ),
        days = listOf(day("2027-01-02", "unlisted"), Day(now.dateIn(TimeZone.UTC), listOf(Mark("unchecked", done = false)))),
      )

    assertEquals(setOf("former", "water", "unlisted", "unchecked"), journal.habitIds())
  }
}
