package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.toInstant
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals

class TodayHabitsTest {
  private val fixture = ClickDateFixture(TimeZone.UTC)

  @Test
  fun `when today has a memo but no habit set then its tags do not count as today's habits`() {
    val daily = noonUtcMemo("memos/d1001", "#habits/daily 2026-10-01\n\n#habits/exercise", LocalDate(2026, 10, 1))

    val today = buildTodayHabits(fixture.timeline, fixture.memos + daily, LocalDate(2026, 10, 1))

    assertEquals(emptyList(), today.config)
    assertEquals(0, today.day?.totalHabits)
  }

  @Test
  fun `when today has two memos then the marks of both are done`() {
    val water = noonUtcMemo("memos/d31", "#habits/daily 2026-11-30\n\n#habits/water", LocalDate(2026, 12, 1))

    val today = buildTodayHabits(fixture.timeline, fixture.memos + water, LocalDate(2026, 11, 30))

    assertEquals(listOf("#habits/exercise" to true, "#habits/water" to true), today.day?.habitStatuses?.map { it.tag to it.done })
  }

  @Test
  fun `when the habit set is of an earlier day then today has its habits but no config memo`() {
    val configDay = buildTodayHabits(fixture.timeline, fixture.memos, LocalDate(2026, 11, 30))
    val nextDay = buildTodayHabits(fixture.timeline, fixture.memos, LocalDate(2026, 12, 1))

    assertEquals("memos/c30", configDay.configMemo?.name)
    assertEquals(configDay.config, nextDay.config)
    assertEquals(null, nextDay.configMemo)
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
): Memo =
  Memo(
    name = name,
    content = content,
    createTime = LocalDateTime(created, LocalTime(12, 0)).toInstant(timeZone, TransitionHandler.USE_OFFSET_BEFORE),
  )
