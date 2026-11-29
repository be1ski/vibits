package space.be1ski.vibits.feature.habits.presentation.view.components
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.ActivitySummary
import space.be1ski.vibits.feature.habits.domain.model.ActivityWeek
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitColor

/**
 * UI state for rendering the contribution grid.
 */
data class ContributionGridState(
  val weekData: ActivitySummary,
  val range: ActivityRange,
  val selectedDay: ContributionDay?,
  val selectedWeekStart: LocalDate?,
  val isActiveSelection: Boolean,
  val scrollState: ScrollState,
  val showWeekdayLegend: Boolean = false,
  val showAllWeekdayLabels: Boolean = false,
  val compactHeight: Boolean = false,
  val showTimeline: Boolean = false,
  val showWeekStartHeaders: Boolean = false,
  val showDayNumbers: Boolean = false,
  val calendarLayout: Boolean = false,
  val fitColumnsToPixels: Boolean = false,
  val weekendDays: Set<kotlinx.datetime.DayOfWeek> = DEFAULT_WEEKEND_DAYS,
  val today: LocalDate? = null,
  val habitColor: HabitColor? = null,
  val demoMode: Boolean = false,
)

private val DEFAULT_WEEKEND_DAYS =
  setOf(
    kotlinx.datetime.DayOfWeek.SATURDAY,
    kotlinx.datetime.DayOfWeek.SUNDAY,
  )

/**
 * UI state for rendering a weekly bar chart.
 */
data class WeeklyBarChartState(
  val weekData: ActivitySummary,
  val selectedWeek: ActivityWeek?,
  val scrollState: ScrollState,
  val showWeekdayLegend: Boolean,
  val compactHeight: Boolean,
  val modifier: Modifier = Modifier,
)

internal data class ContributionCellState(
  val day: ContributionDay,
  val maxCount: Int,
  val enabled: Boolean,
  val size: Dp,
  val isSelected: Boolean,
  val isHovered: Boolean,
  val isWeekSelected: Boolean,
  val showDayNumber: Boolean,
  val isToday: Boolean = false,
  val isWeekend: Boolean = false,
  val habitColor: HabitColor? = null,
  val height: Dp = size,
)
