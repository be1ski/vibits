package space.be1ski.vibits.feature.habits.presentation.action

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant

class OpenDayActionTest {
  private val lists =
    listOf(
      habitList("2026-11-01T12:00:00Z", "exercise" to "Exercise"),
      habitList("2026-11-30T12:00:00Z", "exercise" to "Exercise", "water" to "Water"),
    )

  @Test
  fun `when the date has a set and a day then opens the set with the marks of the day`() {
    val marked = Day(LocalDate(2026, 11, 30), listOf(Mark("exercise", done = true), Mark("water", done = false)))

    val action = openDayAction(journal(lists, listOf(marked)), LocalDate(2026, 11, 30), TimeZone.UTC)

    assertEquals(LocalDate(2026, 11, 30), action?.day?.date)
    assertEquals(listOf("exercise", "water"), action?.config?.map { it.tag })
    assertEquals(listOf("exercise" to true, "water" to false), action?.day?.habitStatuses?.map { it.tag to it.done })
  }

  @Test
  fun `when the date has two memos then opens the marks of both`() {
    val older = Memo("memos/1", "#habits/daily 2026-11-30\n\n#habits/water\n", createTime = Instant.parse("2026-11-30T08:00:00Z"))
    val later = Memo("memos/2", "#habits/daily 2026-11-30\n\n#habits/exercise\n", createTime = Instant.parse("2026-11-30T09:00:00Z"))
    val journal = journalOf(listOf(later, older)).copy(lists = lists)

    val action = assertNotNull(openDayAction(journal, LocalDate(2026, 11, 30), TimeZone.UTC))

    assertEquals(listOf("exercise" to true, "water" to true), action.day.habitStatuses.map { it.tag to it.done })
  }

  @Test
  fun `when the date has no set and two memos then opens the tags of both once`() {
    val memos =
      listOf(
        Memo("memos/1", "#habits/daily 2026-10-01\n\n#habits/morning_run\n- [ ] #habits/gym\n"),
        Memo("memos/2", "#habits/daily 2026-10-01\n\n#habits/gym\n#habits/read\n"),
      )

    val action = openDayAction(journalOf(memos).copy(lists = lists), LocalDate(2026, 10, 1), TimeZone.UTC)

    assertEquals(listOf("morning_run", "gym", "read"), action?.config?.map { it.tag })
    assertEquals(listOf(true, true, true), action?.day?.habitStatuses?.map { it.done })
  }

  @Test
  fun `when the date is before a config change then opens the set of the date`() {
    val action = openDayAction(journal(lists), LocalDate(2026, 11, 29), TimeZone.UTC)

    assertEquals(listOf("exercise"), action?.config?.map { it.tag })
    assertEquals(listOf("exercise" to false), action?.day?.habitStatuses?.map { it.tag to it.done })
  }

  @Test
  fun `when the date has no set then opens the tags of the day`() {
    val marked = Day(LocalDate(2026, 10, 1), listOf(Mark("morning_run", done = true), Mark("gym", done = false)))

    val action = openDayAction(journal(lists, listOf(marked)), LocalDate(2026, 10, 1), TimeZone.UTC)

    assertEquals(listOf("morning_run" to "morning run", "gym" to "gym"), action?.config?.map { it.tag to it.label })
    assertEquals(listOf("morning_run" to true, "gym" to false), action?.day?.habitStatuses?.map { it.tag to it.done })
  }

  @Test
  fun `when the date has no set and its memo names no habit then nothing opens`() {
    val memos = listOf(Memo("memos/1", "#habits/daily 2026-10-01\n"))

    assertNull(openDayAction(journalOf(memos).copy(lists = lists), LocalDate(2026, 10, 1), TimeZone.UTC))
  }

  @Test
  fun `when the date has neither a set nor a day then nothing opens`() {
    assertNull(openDayAction(journal(lists), LocalDate(2026, 10, 1), TimeZone.UTC))
  }
}
