package space.be1ski.vibits.feature.habits.presentation.action

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.feature.habits.domain.model.DailyMemo
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class OpenDayActionTest {
  private val timeline =
    ExtractHabitsConfigUseCase(
      listOf(
        Memo(
          name = "memos/c1",
          content = "#habits/config\n\nExercise | #habits/exercise | #4CAF50",
          createTime = Instant.parse("2026-11-01T12:00:00Z"),
        ),
        Memo(
          name = "memos/c30",
          content = "#habits/config\n\nExercise | #habits/exercise | #4CAF50\nWater | #habits/water | #2196F3",
          createTime = Instant.parse("2026-11-30T12:00:00Z"),
        ),
      ),
      TimeZone.UTC,
    )

  @Test
  fun `when the date has a set and a memo then opens the set with the marks of the memo`() {
    val memo = DailyMemo("memos/d30", "#habits/daily 2026-11-30\n- [x] #habits/exercise\n- [ ] #habits/water")

    val action = openDayAction(timeline, LocalDate(2026, 11, 30), memo)

    assertEquals(LocalDate(2026, 11, 30), action?.day?.date)
    assertEquals(listOf("#habits/exercise", "#habits/water"), action?.config?.map { it.tag })
    assertEquals("memos/d30", action?.day?.dailyMemo?.name)
    assertEquals(listOf("#habits/exercise" to true, "#habits/water" to false), action?.day?.habitStatuses?.map { it.tag to it.done })
  }

  @Test
  fun `when the date is before a config change then opens the set of the date`() {
    val action = openDayAction(timeline, LocalDate(2026, 11, 29), dailyMemo = null)

    assertEquals(listOf("#habits/exercise"), action?.config?.map { it.tag })
    assertEquals(listOf("#habits/exercise" to false), action?.day?.habitStatuses?.map { it.tag to it.done })
  }

  @Test
  fun `when the date has no set then opens the tags of the memo`() {
    val memo = DailyMemo("memos/d1", "#habits/daily 2026-10-01\n\n#habits/morning_run\n- [ ] #habits/gym\n")

    val action = openDayAction(timeline, LocalDate(2026, 10, 1), memo)

    assertEquals(listOf("#habits/morning_run" to "morning run", "#habits/gym" to "gym"), action?.config?.map { it.tag to it.label })
    assertEquals(listOf("#habits/morning_run" to true, "#habits/gym" to false), action?.day?.habitStatuses?.map { it.tag to it.done })
  }

  @Test
  fun `when the date has no set and the memo has no tags then opens the memo without habits`() {
    val action = openDayAction(timeline, LocalDate(2026, 10, 1), DailyMemo("memos/d1", "#habits/daily 2026-10-01\n\nknee hurts\n"))

    assertEquals("memos/d1", action?.day?.dailyMemo?.name)
    assertEquals(emptyList(), action?.config)
  }

  @Test
  fun `when the date has neither a set nor a memo then nothing opens`() {
    assertNull(openDayAction(timeline, LocalDate(2026, 10, 1), dailyMemo = null))
  }
}
