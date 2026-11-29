package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TodayHabitsTest {
  private val fixture = ClickDateFixture(TimeZone.UTC)

  @Test
  fun `when the date changed before the source updated then the editor opens on the click date`() {
    val action = todayEditorAction(fixture.timeline, fixture.memos, TimeZone.UTC, LocalDate(2026, 11, 30))

    assertEquals(LocalDate(2026, 11, 30), action?.day?.date)
    assertEquals(listOf("#habits/exercise", "#habits/water"), action?.config?.map { it.tag })
    assertEquals("memos/d30", action?.day?.dailyMemo?.name)
    assertEquals(
      listOf("#habits/exercise" to true, "#habits/water" to false),
      action?.day?.habitStatuses?.map { it.tag to it.done },
    )
  }

  @Test
  fun `when the click date has no config then no editor opens`() {
    assertNull(todayEditorAction(fixture.timeline, fixture.memos, TimeZone.UTC, LocalDate(2026, 10, 1)))
  }
}

internal class ClickDateFixture(
  timeZone: TimeZone,
) {
  val memos: List<Memo> =
    listOf(
      noonMemo("memos/c1", "#habits/config\n\nExercise | #habits/exercise | #4CAF50", LocalDate(2026, 11, 1), timeZone),
      noonMemo(
        "memos/c30",
        "#habits/config\n\nExercise | #habits/exercise | #4CAF50\nWater | #habits/water | #2196F3",
        LocalDate(2026, 11, 30),
        timeZone,
      ),
      noonMemo("memos/d30", "#habits/daily 2026-11-30\n\n#habits/exercise", LocalDate(2026, 11, 30), timeZone),
    )
  val timeline = ExtractHabitsConfigUseCase(memos, timeZone)
}

internal fun noonUtcMemo(
  name: String,
  content: String,
  created: LocalDate,
): Memo = noonMemo(name, content, created, TimeZone.UTC)

internal fun noonMemo(
  name: String,
  content: String,
  created: LocalDate,
  timeZone: TimeZone,
): Memo = Memo(name = name, content = content, createTime = LocalDateTime(created, LocalTime(12, 0)).toInstant(timeZone))
