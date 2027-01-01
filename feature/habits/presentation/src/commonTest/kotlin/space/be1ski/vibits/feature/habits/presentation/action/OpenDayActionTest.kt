package space.be1ski.vibits.feature.habits.presentation.action

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OpenDayActionTest {
  private val lists =
    listOf(
      habitList("2026-11-01T12:00:00Z", "exercise" to "Exercise"),
      habitList("2026-11-30T12:00:00Z", "exercise" to "Exercise", "water" to "Water"),
    )

  @Test
  fun `when the date has a set and a day then opens the set with the marks of the day`() {
    val marked = Day(LocalDate(2026, 11, 30), listOf(Mark("exercise", done = true), Mark("water", done = false)))

    val action = openDayAction(journal(lists, listOf(marked)), "offline", LocalDate(2026, 11, 30), TimeZone.UTC)

    assertEquals(LocalDate(2026, 11, 30), action?.day?.date)
    assertEquals("offline", action?.owner)
    assertEquals(listOf("exercise", "water"), action?.config?.map { it.tag })
    assertEquals(listOf("exercise" to true, "water" to false), action?.day?.habitStatuses?.map { it.tag to it.done })
  }

  @Test
  fun `when the date is before a config change then opens the set of the date`() {
    val action = openDayAction(journal(lists), "offline", LocalDate(2026, 11, 29), TimeZone.UTC)

    assertEquals(listOf("exercise"), action?.config?.map { it.tag })
    assertEquals(listOf("exercise" to false), action?.day?.habitStatuses?.map { it.tag to it.done })
  }

  @Test
  fun `when the date has no set then opens the tags of the day`() {
    val marked = Day(LocalDate(2026, 10, 1), listOf(Mark("morning_run", done = true), Mark("gym", done = false)))

    val action = openDayAction(journal(lists, listOf(marked)), "offline", LocalDate(2026, 10, 1), TimeZone.UTC)

    assertEquals(listOf("morning_run" to "morning run", "gym" to "gym"), action?.config?.map { it.tag to it.label })
    assertEquals(listOf("morning_run" to true, "gym" to false), action?.day?.habitStatuses?.map { it.tag to it.done })
  }

  @Test
  fun `when the date has neither a set nor a day then nothing opens`() {
    assertNull(openDayAction(journal(lists), "offline", LocalDate(2026, 10, 1), TimeZone.UTC))
  }
}
