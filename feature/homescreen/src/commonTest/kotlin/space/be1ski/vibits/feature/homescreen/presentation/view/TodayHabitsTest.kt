package space.be1ski.vibits.feature.homescreen.presentation.view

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
  @Test
  fun `when the date changed before the source updated then the editor opens on the click date`() {
    val action = todayEditorAction(ClickDateFixture.timeline, ClickDateFixture.memos, TimeZone.UTC, LocalDate(2026, 11, 30))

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
    assertNull(todayEditorAction(ClickDateFixture.timeline, ClickDateFixture.memos, TimeZone.UTC, LocalDate(2026, 10, 1)))
  }
}

internal object ClickDateFixture {
  val memos: List<Memo> =
    listOf(
      noonUtcMemo("memos/c1", "#habits/config\n\nExercise | #habits/exercise | #4CAF50", LocalDate(2026, 11, 1)),
      noonUtcMemo(
        "memos/c30",
        "#habits/config\n\nExercise | #habits/exercise | #4CAF50\nWater | #habits/water | #2196F3",
        LocalDate(2026, 11, 30),
      ),
      noonUtcMemo("memos/d30", "#habits/daily 2026-11-30\n\n#habits/exercise", LocalDate(2026, 11, 30)),
    )
  val timeline = ExtractHabitsConfigUseCase(memos, TimeZone.UTC)
}

internal fun noonUtcMemo(
  name: String,
  content: String,
  created: LocalDate,
): Memo = Memo(name = name, content = content, createTime = LocalDateTime(created, LocalTime(12, 0)).toInstant(TimeZone.UTC))
