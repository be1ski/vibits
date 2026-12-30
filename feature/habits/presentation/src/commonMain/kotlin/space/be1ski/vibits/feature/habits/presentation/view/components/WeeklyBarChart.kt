package space.be1ski.vibits.feature.habits.presentation.view.components
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import space.be1ski.vibits.core.ui.date.DateFormatter
import space.be1ski.vibits.core.utils.date.DAYS_IN_WEEK
import space.be1ski.vibits.feature.habits.domain.model.ActivityWeek

private val WEEKLY_BAR_MAX_HEIGHT = 72.dp
private val WEEKLY_BAR_MIN_HEIGHT = 4.dp
private const val BAR_HEIGHT_ANIMATION_MS = 320
private const val BAR_COLOR_ANIMATION_MS = 180

/**
 * Tooltip payload for a selected week.
 */
private data class WeekTooltip(
  val week: ActivityWeek,
  val offset: IntOffset,
)

/**
 * Renders weekly activity bars for the provided [state].
 */
@Composable
fun WeeklyBarChart(
  state: WeeklyBarChartState,
  dateFormatter: DateFormatter,
  onWeekSelected: (ActivityWeek) -> Unit,
) {
  var tooltip by remember { mutableStateOf<WeekTooltip?>(null) }
  Column(modifier = state.modifier) {
    WeeklyBarChartBars(
      state = state,
      onWeekSelected = onWeekSelected,
      onTooltipChange = { tooltip = it },
    )
    WeeklyBarChartTooltip(tooltip, dateFormatter, state.today.year) { tooltip = null }
  }
}

@Composable
private fun WeeklyBarChartBars(
  state: WeeklyBarChartState,
  onWeekSelected: (ActivityWeek) -> Unit,
  onTooltipChange: (WeekTooltip?) -> Unit,
) {
  BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
    val columns =
      state.weekData.weeks.size
        .coerceAtLeast(1)
    val spacing = ChartDimens.spacing(state.compactHeight)
    val legendWidth = if (state.showWeekdayLegend) ChartDimens.legendWidth else 0.dp
    val minCell = ChartDimens.minCell(state.compactHeight)
    val layout = LocalDensity.current.calculateLayout(constraints.maxWidth, columns, minCell, spacing, legendWidth)

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(spacing),
      verticalAlignment = Alignment.Bottom,
    ) {
      if (state.showWeekdayLegend) {
        Spacer(modifier = Modifier.width(legendWidth))
      }
      Row(
        modifier =
          Modifier
            .width(layout.contentWidth)
            .testTag(ContributionGridTestTags.WEEKS)
            .then(if (layout.useScroll) Modifier.horizontalScroll(state.scrollState) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.Bottom,
      ) {
        state.weekData.weeks.forEach { week ->
          WeeklyBar(
            count = week.weeklyCount,
            maxCount = state.weekData.maxWeekly,
            width = layout.columnSize,
            isSelected = state.selectedWeek?.startDate == week.startDate,
            weekStart = week.startDate,
            onClick = { offset ->
              onWeekSelected(week)
              onTooltipChange(WeekTooltip(week, offset))
            },
          )
        }
      }
    }
  }
}

@Composable
private fun WeeklyBarChartTooltip(
  tooltip: WeekTooltip?,
  dateFormatter: DateFormatter,
  currentYear: Int,
  onDismiss: () -> Unit,
) {
  tooltip?.let { current ->
    val start = current.week.startDate
    Popup(
      alignment = Alignment.TopStart,
      offset = current.offset,
      onDismissRequest = onDismiss,
    ) {
      Column(
        modifier =
          Modifier
            .background(MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 6.dp),
      ) {
        Text(
          dateFormatter.weekRange(start, start.plus(DatePeriod(days = DAYS_IN_WEEK - 1)), currentYear),
          style = MaterialTheme.typography.labelMedium,
        )
      }
    }
  }
}

/**
 * Renders a weekly activity bar.
 */
@Composable
private fun WeeklyBar(
  count: Int,
  maxCount: Int,
  width: Dp,
  isSelected: Boolean,
  weekStart: LocalDate,
  onClick: (IntOffset) -> Unit,
) {
  var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
  val maxHeight = WEEKLY_BAR_MAX_HEIGHT
  val targetHeight =
    if (maxCount <= 0) {
      WEEKLY_BAR_MIN_HEIGHT
    } else {
      (maxHeight.value * (count.toFloat() / maxCount.toFloat())).dp
    }
  var animateIn by remember(weekStart) { mutableStateOf(false) }
  LaunchedEffect(weekStart) { animateIn = true }
  val height by animateDpAsState(
    targetValue = if (animateIn) targetHeight else WEEKLY_BAR_MIN_HEIGHT,
    animationSpec = tween(durationMillis = BAR_HEIGHT_ANIMATION_MS),
  )
  val targetColor =
    if (isSelected) {
      MaterialTheme.colorScheme.outline
    } else {
      MaterialTheme.colorScheme.outlineVariant
    }
  val color by animateColorAsState(
    targetValue = targetColor,
    animationSpec = tween(durationMillis = BAR_COLOR_ANIMATION_MS),
  )
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Bottom,
    modifier = Modifier.height(maxHeight),
  ) {
    Spacer(
      modifier =
        Modifier
          .testTag(ContributionGridTestTags.week(weekStart))
          .width(width)
          .height(height)
          .background(color, shape = MaterialTheme.shapes.extraSmall)
          .onGloballyPositioned { coordinates = it }
          .clickable {
            val coords = coordinates ?: return@clickable
            val position = coords.positionInRoot()
            onClick(IntOffset(position.x.toInt(), (position.y + coords.size.height).toInt()))
          },
    )
  }
}
