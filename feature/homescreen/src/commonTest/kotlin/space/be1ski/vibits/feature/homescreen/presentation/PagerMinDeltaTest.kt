package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import kotlin.test.Test
import kotlin.test.assertEquals

class PagerMinDeltaTest {
  private val currentWeek = ActivityRange.Week(LocalDate(2026, 11, 30))

  @Test
  fun `when the earliest record is after today then the pager keeps one page`() {
    assertEquals(0, pagerMinDelta(ActivityRange.Week(LocalDate(2026, 12, 7)), currentWeek, currentWeek))
  }

  @Test
  fun `when there are no records then the pager reaches 500 pages back`() {
    assertEquals(-500, pagerMinDelta(null, currentWeek, currentWeek))
  }

  @Test
  fun `when the selected week is older than the empty-account bound then the pager reaches it`() {
    val selected = ActivityRange.Week(LocalDate(2026, 11, 30).minus(DatePeriod(days = 501 * 7)))

    assertEquals(-501, pagerMinDelta(null, currentWeek, selected))
  }

  @Test
  fun `when the earliest record was deleted from the selected week then the pager still reaches it`() {
    assertEquals(
      -4,
      pagerMinDelta(ActivityRange.Week(LocalDate(2026, 11, 9)), currentWeek, ActivityRange.Week(LocalDate(2026, 11, 2))),
    )
  }
}
