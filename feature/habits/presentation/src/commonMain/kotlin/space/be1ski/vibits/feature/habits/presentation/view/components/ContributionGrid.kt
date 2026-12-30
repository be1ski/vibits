@file:Suppress("TooManyFunctions")

package space.be1ski.vibits.feature.habits.presentation.view.components
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.day_fri
import space.be1ski.vibits.core.strings.generated.day_mon
import space.be1ski.vibits.core.strings.generated.day_sat
import space.be1ski.vibits.core.strings.generated.day_sun
import space.be1ski.vibits.core.strings.generated.day_thu
import space.be1ski.vibits.core.strings.generated.day_tue
import space.be1ski.vibits.core.strings.generated.day_wed
import space.be1ski.vibits.core.strings.generated.format_tooltip_habits
import space.be1ski.vibits.core.strings.generated.format_tooltip_memos
import space.be1ski.vibits.core.strings.generated.title_create_day
import space.be1ski.vibits.core.strings.generated.title_edit_day
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.ui.date.DateFormatter
import space.be1ski.vibits.core.ui.platform.hoverAware
import space.be1ski.vibits.core.ui.theme.AppColors
import space.be1ski.vibits.core.ui.theme.resolve
import space.be1ski.vibits.core.utils.date.DAYS_IN_WEEK
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.ActivityWeek
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay

internal object ChartDimens {
  val legendWidth = LEGEND_WIDTH_DP.dp

  fun spacing(compact: Boolean): Dp = if (compact) COMPACT_SPACING_DP.dp else REGULAR_SPACING_DP.dp

  fun minCell(compact: Boolean): Dp = if (compact) COMPACT_CELL_DP.dp else REGULAR_CELL_DP.dp
}

private const val LEGEND_WIDTH_DP = 26
private const val COMPACT_SPACING_DP = 1
private const val REGULAR_SPACING_DP = 2
private const val COMPACT_CELL_DP = 4
private const val REGULAR_CELL_DP = 10
private const val MAX_CALENDAR_CELL_HEIGHT_DP = 44
private const val MIN_MONTH_NAME_SP = 8

private const val HABIT_COLOR_LIGHT_RATIO = 0.3f
private const val CELL_BORDER_ANIMATION_MS = 140
private const val CELL_FILL_ANIMATION_MS = 220

/**
 * Renders GitHub-style daily activity grid for the provided [state].
 */
@Composable
fun ContributionGrid(
  state: ContributionGridState,
  dateFormatter: DateFormatter,
  onDaySelected: (ContributionDay) -> Unit,
  onClearSelection: () -> Unit,
  onOpenDay: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val interaction = remember { ContributionGridInteractionState() }
  Column(modifier = modifier) {
    ContributionGridLayout(state, dateFormatter, onDaySelected, onClearSelection, interaction)
    ContributionGridTooltip(state, dateFormatter, interaction, onOpenDay)
  }
}

private class ContributionGridInteractionState {
  var tooltipAnchor by mutableStateOf<TooltipAnchor?>(null)
  var hoveredDate by mutableStateOf<LocalDate?>(null)
}

private data class ContributionGridLayoutState(
  val layout: ChartLayout,
  val cellHeight: Dp,
  val spacing: Dp,
  val legendWidth: Dp,
  val timelineLabels: List<String>,
  val headerLabels: List<String> = emptyList(),
)

@Composable
private fun ContributionGridLayout(
  state: ContributionGridState,
  dateFormatter: DateFormatter,
  onDaySelected: (ContributionDay) -> Unit,
  onClearSelection: () -> Unit,
  interaction: ContributionGridInteractionState,
) {
  BoxWithConstraints(
    modifier =
      Modifier
        .fillMaxWidth()
        .pointerInput(Unit) {
          detectTapGestures(
            onTap = {
              interaction.tooltipAnchor = null
              interaction.hoveredDate = null
              onClearSelection()
            },
          )
        },
  ) {
    if (state.calendarLayout) {
      CalendarGridLayout(state, dateFormatter, onDaySelected, interaction, constraints.maxWidth)
    } else {
      ContributionGridContent(state, dateFormatter, onDaySelected, interaction, constraints.maxWidth)
    }
  }
}

@Composable
private fun ContributionGridContent(
  state: ContributionGridState,
  dateFormatter: DateFormatter,
  onDaySelected: (ContributionDay) -> Unit,
  interaction: ContributionGridInteractionState,
  widthPx: Int,
) {
  val columns =
    state.weekData.weeks.size
      .coerceAtLeast(1)
  val spacing = ChartDimens.spacing(state.compactHeight)
  val minCell = ChartDimens.minCell(state.compactHeight)
  val legendWidth = if (state.showWeekdayLegend) ChartDimens.legendWidth else 0.dp
  val layout = LocalDensity.current.calculateLayout(widthPx, columns, minCell, spacing, legendWidth)
  val timelineLabels =
    remember(state.weekData.weeks, state.range, dateFormatter) {
      if (state.showTimeline) buildTimelineLabels(state.weekData.weeks, state.range, dateFormatter) else emptyList()
    }
  val headerLabels =
    remember(state.weekData.weeks, state.showWeekStartHeaders) {
      if (state.showWeekStartHeaders) {
        state.weekData.weeks.map { week ->
          val firstInRangeDay = week.days.firstOrNull { it.inRange }
          firstInRangeDay?.date?.day?.toString() ?: ""
        }
      } else {
        emptyList()
      }
    }
  val cellHeight = layout.columnSize.coerceAtMost(MAX_CALENDAR_CELL_HEIGHT_DP.dp)
  val layoutState =
    ContributionGridLayoutState(
      layout = layout,
      cellHeight = cellHeight,
      spacing = layout.spacing,
      legendWidth = legendWidth,
      timelineLabels = timelineLabels,
      headerLabels = headerLabels,
    )

  Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
    ContributionGridHeaderRow(state, layoutState)
    ContributionGridWeeks(state, dateFormatter, onDaySelected, interaction, layoutState)
    ContributionGridTimelineRow(state, layoutState)
  }
}

@Composable
private fun CalendarGridLayout(
  state: ContributionGridState,
  dateFormatter: DateFormatter,
  onDaySelected: (ContributionDay) -> Unit,
  interaction: ContributionGridInteractionState,
  widthPx: Int,
) {
  val spacing = ChartDimens.spacing(state.compactHeight)
  val minCell = ChartDimens.minCell(state.compactHeight)
  val layout = LocalDensity.current.calculateLayout(widthPx, DAYS_IN_WEEK, minCell, spacing, labelWidth = 0.dp)
  val cellSize = layout.columnSize
  val cellHeight = cellSize.coerceAtMost(MAX_CALENDAR_CELL_HEIGHT_DP.dp)

  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(spacing),
  ) {
    // Weekday header row
    CalendarWeekdayHeader(cellSize, cellHeight, spacing, state.weekendDays)

    // Week rows
    state.weekData.weeks.forEach { week ->
      Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
        week.days.forEach { day ->
          val isWeekend = day.date.dayOfWeek in state.weekendDays
          ContributionCell(
            state =
              ContributionCellState(
                day = day,
                maxCount = state.weekData.maxDaily,
                enabled = state.hasSomethingToShow(day),
                size = cellSize,
                height = cellHeight,
                isSelected = state.shownSelectedDay?.date == day.date,
                isHovered = interaction.hoveredDate == day.date,
                isWeekSelected = false,
                showDayNumber = day.inRange,
                isToday = state.today == day.date,
                isWeekend = isWeekend,
                habitColor = state.habitColor,
              ),
            dateFormatter = dateFormatter,
            onClick = { offset ->
              onDaySelected(day)
              interaction.tooltipAnchor = TooltipAnchor(day.date, offset)
            },
            onHoverChange = { hovering ->
              interaction.hoveredDate =
                if (hovering) {
                  day.date
                } else {
                  interaction.hoveredDate?.takeIf { it != day.date }
                }
            },
            modifier = Modifier,
          )
        }
      }
    }
  }
}

@Composable
private fun CalendarWeekdayHeader(
  cellWidth: Dp,
  cellHeight: Dp,
  spacing: Dp,
  weekendDays: Set<DayOfWeek>,
) {
  val weekdayLabels =
    listOf(
      stringResource(Res.string.day_mon),
      stringResource(Res.string.day_tue),
      stringResource(Res.string.day_wed),
      stringResource(Res.string.day_thu),
      stringResource(Res.string.day_fri),
      stringResource(Res.string.day_sat),
      stringResource(Res.string.day_sun),
    )
  val weekdays =
    listOf(
      DayOfWeek.MONDAY,
      DayOfWeek.TUESDAY,
      DayOfWeek.WEDNESDAY,
      DayOfWeek.THURSDAY,
      DayOfWeek.FRIDAY,
      DayOfWeek.SATURDAY,
      DayOfWeek.SUNDAY,
    )

  Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
    weekdays.forEachIndexed { index, dayOfWeek ->
      val isWeekend = dayOfWeek in weekendDays
      Box(
        modifier = Modifier.size(width = cellWidth, height = cellHeight),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          weekdayLabels[index],
          style = MaterialTheme.typography.labelSmall,
          color =
            if (isWeekend) {
              MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = WEEKEND_LABEL_ALPHA)
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
      }
    }
  }
}

private const val WEEKEND_LABEL_ALPHA = 0.6f
private const val WEEKEND_CELL_ALPHA = 0.15f

@Composable
private fun ContributionGridWeeks(
  state: ContributionGridState,
  dateFormatter: DateFormatter,
  onDaySelected: (ContributionDay) -> Unit,
  interaction: ContributionGridInteractionState,
  layoutState: ContributionGridLayoutState,
) {
  val spacing = layoutState.spacing
  val layout = layoutState.layout
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(spacing),
  ) {
    if (state.showWeekdayLegend) {
      DayOfWeekLegend(
        cellSize = layoutState.cellHeight,
        spacing = spacing,
        showAllLabels = state.showAllWeekdayLabels,
      )
    }
    Row(
      modifier =
        Modifier
          .width(layout.contentWidth)
          .testTag(ContributionGridTestTags.WEEKS)
          .then(if (layout.useScroll) Modifier.horizontalScroll(state.scrollState) else Modifier),
      horizontalArrangement = Arrangement.spacedBy(spacing),
    ) {
      state.weekData.weeks.forEach { week ->
        WeekColumn(state, week, dateFormatter, onDaySelected, interaction, layoutState)
      }
    }
  }
}

@Composable
private fun WeekColumn(
  state: ContributionGridState,
  week: ActivityWeek,
  dateFormatter: DateFormatter,
  onDaySelected: (ContributionDay) -> Unit,
  interaction: ContributionGridInteractionState,
  layoutState: ContributionGridLayoutState,
) {
  val isWeekSelected = state.selectedWeekStart == week.startDate
  // No semantics on the column: the touch areas of the next weeks cover it, and Android would drop it with all its days.
  Column(verticalArrangement = Arrangement.spacedBy(layoutState.spacing)) {
    week.days.forEach { day ->
      ContributionCell(
        state =
          ContributionCellState(
            day = day,
            maxCount = state.weekData.maxDaily,
            enabled = state.hasSomethingToShow(day),
            size = layoutState.layout.columnSize,
            height = layoutState.cellHeight,
            isSelected = state.shownSelectedDay?.date == day.date,
            isHovered = interaction.hoveredDate == day.date,
            isWeekSelected = isWeekSelected,
            showDayNumber = state.showDayNumbers,
            isToday = state.today == day.date,
            habitColor = state.habitColor,
          ),
        dateFormatter = dateFormatter,
        onClick = { offset ->
          onDaySelected(day)
          interaction.tooltipAnchor = TooltipAnchor(day.date, offset)
        },
        onHoverChange = { hovering ->
          interaction.hoveredDate =
            if (hovering) {
              day.date
            } else {
              interaction.hoveredDate?.takeIf { it != day.date }
            }
        },
        modifier = if (day.date == week.startDate) Modifier.testTag(ContributionGridTestTags.week(week.startDate)) else Modifier,
      )
    }
  }
}

@Composable
private fun ContributionGridHeaderRow(
  state: ContributionGridState,
  layoutState: ContributionGridLayoutState,
) {
  if (!state.showWeekStartHeaders) {
    return
  }
  val layout = layoutState.layout
  TimelineRow(
    state =
      TimelineRowState(
        labels = layoutState.headerLabels,
        cellSize = layout.columnSize,
        cellHeight = layoutState.cellHeight,
        contentWidth = layout.contentWidth,
        spacing = layoutState.spacing,
        legendWidth = layoutState.legendWidth,
        useScroll = layout.useScroll,
        scrollState = state.scrollState,
        spanLabels = false,
      ),
  )
}

@Composable
private fun ContributionGridTimelineRow(
  state: ContributionGridState,
  layoutState: ContributionGridLayoutState,
) {
  if (!state.showTimeline) {
    return
  }
  val layout = layoutState.layout
  TimelineRow(
    state =
      TimelineRowState(
        labels = layoutState.timelineLabels,
        cellSize = layout.columnSize,
        cellHeight = layoutState.cellHeight,
        contentWidth = layout.contentWidth,
        spacing = layoutState.spacing,
        legendWidth = layoutState.legendWidth,
        useScroll = layout.useScroll,
        scrollState = state.scrollState,
        spanLabels = state.range is ActivityRange.Year,
      ),
  )
}

@Composable
private fun ContributionGridTooltip(
  state: ContributionGridState,
  dateFormatter: DateFormatter,
  interaction: ContributionGridInteractionState,
  onOpenDay: (() -> Unit)?,
) {
  val anchor = interaction.tooltipAnchor ?: return
  val day = state.shownSelectedDay?.takeIf { state.isActiveSelection && it.date == anchor.date } ?: return
  val positionProvider =
    remember(anchor.offset) {
      object : PopupPositionProvider {
        override fun calculatePosition(
          anchorBounds: IntRect,
          windowSize: IntSize,
          layoutDirection: LayoutDirection,
          popupContentSize: IntSize,
        ): IntOffset {
          val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
          val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
          val x = anchor.offset.x.coerceIn(0, maxX)
          val y = anchor.offset.y.coerceIn(0, maxY)
          return IntOffset(x, y)
        }
      }
    }
  Popup(
    popupPositionProvider = positionProvider,
    onDismissRequest = { interaction.tooltipAnchor = null },
  ) {
    TooltipContent(
      day = day,
      dateLabel = dateFormatter.monthDayYear(day.date),
      isFuture = state.today != null && day.date > state.today,
      demoMode = state.demoMode,
      onOpenDay = onOpenDay,
    )
  }
}

@Composable
private fun TooltipContent(
  day: ContributionDay,
  dateLabel: String,
  isFuture: Boolean,
  demoMode: Boolean,
  onOpenDay: (() -> Unit)?,
) {
  Column(
    modifier =
      Modifier
        .background(MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small)
        .padding(horizontal = 8.dp, vertical = 6.dp),
  ) {
    val tooltipText =
      if (day.totalHabits > 0) {
        stringResource(Res.string.format_tooltip_habits, dateLabel, day.count, day.totalHabits)
      } else {
        pluralStringResource(Res.plurals.format_tooltip_memos, day.count, dateLabel, day.count)
      }
    Text(tooltipText, style = MaterialTheme.typography.labelMedium)
    TooltipHabitStatuses(day)
    TooltipActionButtons(day, isFuture, demoMode, onOpenDay)
  }
}

@Composable
private fun TooltipHabitStatuses(day: ContributionDay) {
  if (day.totalHabits <= 0) return
  Column(modifier = Modifier.padding(top = 6.dp)) {
    day.habitStatuses.forEach { status ->
      val color = if (status.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
      val prefix = if (status.done) "\u2713 " else "\u2022 "
      Text("$prefix${status.label}", color = color, style = MaterialTheme.typography.labelSmall)
    }
  }
}

@Composable
private fun TooltipActionButtons(
  day: ContributionDay,
  isFuture: Boolean,
  demoMode: Boolean,
  onOpenDay: (() -> Unit)?,
) {
  if (isFuture || onOpenDay == null) return
  if (day.dailyMemos.isNotEmpty()) {
    TextButton(onClick = onOpenDay) {
      Text(stringResource(Res.string.title_edit_day))
    }
  } else if (day.totalHabits > 0 && day.inRange && !demoMode) {
    TextButton(onClick = onOpenDay) {
      Text(stringResource(Res.string.title_create_day))
    }
  }
}

@Composable
private fun DayOfWeekLegend(
  cellSize: Dp,
  spacing: Dp,
  showAllLabels: Boolean,
) {
  val labelWidth = 26.dp
  val order =
    listOf(
      DayOfWeek.MONDAY,
      DayOfWeek.TUESDAY,
      DayOfWeek.WEDNESDAY,
      DayOfWeek.THURSDAY,
      DayOfWeek.FRIDAY,
      DayOfWeek.SATURDAY,
      DayOfWeek.SUNDAY,
    )
  Column(
    verticalArrangement = Arrangement.spacedBy(spacing),
    modifier = Modifier.width(labelWidth),
  ) {
    order.forEach { day ->
      Box(
        modifier = Modifier.height(cellSize),
        contentAlignment = Alignment.CenterStart,
      ) {
        val label =
          when (day) {
            DayOfWeek.MONDAY -> stringResource(Res.string.day_mon)
            DayOfWeek.TUESDAY -> if (showAllLabels) stringResource(Res.string.day_tue) else null
            DayOfWeek.WEDNESDAY -> stringResource(Res.string.day_wed)
            DayOfWeek.THURSDAY -> if (showAllLabels) stringResource(Res.string.day_thu) else null
            DayOfWeek.FRIDAY -> stringResource(Res.string.day_fri)
            DayOfWeek.SATURDAY -> if (showAllLabels) stringResource(Res.string.day_sat) else null
            DayOfWeek.SUNDAY -> if (showAllLabels) stringResource(Res.string.day_sun) else null
          }
        if (label != null) {
          Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

private data class TimelineRowState(
  val labels: List<String>,
  val cellSize: Dp,
  val cellHeight: Dp,
  val contentWidth: Dp,
  val spacing: Dp,
  val legendWidth: Dp,
  val useScroll: Boolean,
  val scrollState: ScrollState,
  val spanLabels: Boolean,
)

@Composable
private fun TimelineRow(state: TimelineRowState) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(state.spacing),
  ) {
    if (state.legendWidth > 0.dp) {
      Spacer(modifier = Modifier.width(state.legendWidth))
    }
    Row(
      modifier =
        Modifier
          .width(state.contentWidth)
          .then(if (state.useScroll) Modifier.horizontalScroll(state.scrollState) else Modifier),
      horizontalArrangement = Arrangement.spacedBy(state.spacing),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (state.spanLabels) {
        TimelineSpans(state)
      } else {
        state.labels.forEachIndexed { index, label ->
          Box(
            modifier =
              Modifier
                .testTag(ContributionGridTestTags.label(index))
                .width(state.cellSize)
                .height(state.cellHeight + 4.dp),
            contentAlignment = Alignment.Center,
          ) {
            if (label.isNotBlank()) {
              Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
  }
}

/**
 * [calculateLayout] gives cells and gaps in whole pixels, so every label starts exactly on its week.
 */
@Composable
private fun TimelineSpans(state: TimelineRowState) {
  val minHeight = Modifier.heightIn(min = state.cellHeight + Indent.x3s)
  val style = MaterialTheme.typography.labelSmall
  val autoSize = TextAutoSize.StepBased(minFontSize = MIN_MONTH_NAME_SP.sp, maxFontSize = style.fontSize)
  val starts = state.labels.indices.filter { state.labels[it].isNotBlank() }
  repeat(starts.firstOrNull() ?: state.labels.size) {
    Spacer(modifier = Modifier.width(state.cellSize))
  }
  starts.forEachIndexed { position, start ->
    val columns = (starts.getOrNull(position + 1) ?: state.labels.size) - start
    val spanWidth = state.cellSize * columns + state.spacing * (columns - 1)
    Box(modifier = minHeight.width(spanWidth), contentAlignment = Alignment.CenterStart) {
      Text(
        state.labels[start],
        modifier = Modifier.testTag(ContributionGridTestTags.label(start)),
        style = style,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        autoSize = autoSize,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * Where the tooltip opens: the clicked [date] and the window position under its cell.
 */
private data class TooltipAnchor(
  val date: LocalDate,
  val offset: IntOffset,
)

/**
 * Resolved sizing parameters for chart layout.
 */
internal data class ChartLayout(
  val columnSize: Dp,
  val spacing: Dp,
  val contentWidth: Dp,
  val useScroll: Boolean,
)

/**
 * The map of one habit, the only one with a [ContributionGridState.habitColor], has nothing to show for a day whose set did not have it.
 */
private fun ContributionGridState.hasSomethingToShow(day: ContributionDay): Boolean =
  day.inRange && (habitColor == null || day.totalHabits > 0)

/** The set of habits can change after the tap and leave the selected day with nothing to show. */
private val ContributionGridState.shownSelectedDay: ContributionDay?
  get() = selectedDay?.takeIf { hasSomethingToShow(it) }

/**
 * Renders an individual activity cell.
 */
@Composable
private fun ContributionCell(
  state: ContributionCellState,
  dateFormatter: DateFormatter,
  onClick: ((IntOffset) -> Unit)?,
  onHoverChange: ((Boolean) -> Unit)?,
  modifier: Modifier,
) {
  val day = state.day
  var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
  val cellColor = rememberCellColor(state)
  val border = rememberCellBorder(state)

  Box(
    modifier =
      modifier
        .size(width = state.size, height = state.height)
        .background(color = cellColor, shape = MaterialTheme.shapes.extraSmall)
        .border(width = border.width.value, color = border.color.value, shape = MaterialTheme.shapes.extraSmall)
        .onGloballyPositioned { coordinates = it }
        .then(if (onHoverChange != null) Modifier.hoverAware(onHoverChange) else Modifier)
        .then(
          if (state.enabled) {
            // Built inside this block, the texts of the hundreds of cells of a year are not built again on every hover.
            cellClickModifier(onClick) { coordinates }.semantics {
              contentDescription = dateFormatter.monthDayYear(day.date)
              stateDescription = if (day.totalHabits > 0) "${day.count}/${day.totalHabits}" else day.count.toString()
            }
          } else {
            Modifier
          },
        ),
    contentAlignment = Alignment.Center,
  ) {
    if (state.showDayNumber) {
      Text(
        day.date.day.toString(),
        // Android would read the number after the date of the cell, and the number of a day with nothing to show alone.
        modifier = Modifier.semantics { hideFromAccessibility() },
        style = MaterialTheme.typography.labelSmall,
        color = if (state.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun rememberCellColor(state: ContributionCellState): Color {
  val defaultStartColor = AppColors.habitGradientStart.resolve()
  val defaultEndColor = AppColors.habitGradientEnd.resolve()
  val inactiveCellColor = AppColors.inactiveCell.resolve()
  val disabledCellColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
  val todayOverlay = AppColors.todayHighlight.resolve()
  val weekendOverlay = Color.Black.copy(alpha = WEEKEND_CELL_ALPHA)
  val (startColor, endColor) =
    remember(state.habitColor, defaultStartColor, defaultEndColor) {
      if (state.habitColor != null) {
        val base = Color(state.habitColor.argb)
        val light = lerp(Color.White, base, HABIT_COLOR_LIGHT_RATIO)
        light to base
      } else {
        defaultStartColor to defaultEndColor
      }
    }
  val targetRatio =
    when {
      !state.enabled -> 0f
      state.day.totalHabits > 0 -> state.day.completionRatio
      state.maxCount > 0 -> state.day.count.toFloat() / state.maxCount.toFloat()
      else -> 0f
    }
  val animatedRatio by animateFloatAsState(
    targetValue = targetRatio.coerceIn(0f, 1f),
    animationSpec = tween(durationMillis = CELL_FILL_ANIMATION_MS),
  )

  fun applyOverlays(color: Color): Color {
    val weekendApplied = if (state.isWeekend) color.compositeOver(weekendOverlay) else color
    return if (state.isToday) weekendApplied.compositeOver(todayOverlay) else weekendApplied
  }

  return when {
    !state.enabled -> disabledCellColor
    animatedRatio <= 0f -> applyOverlays(inactiveCellColor)
    else -> applyOverlays(lerp(startColor, endColor, animatedRatio))
  }
}

private data class CellBorderState(
  val color: State<Color>,
  val width: State<Dp>,
)

@Composable
private fun rememberCellBorder(state: ContributionCellState): CellBorderState {
  val borderColor =
    when {
      state.isSelected -> MaterialTheme.colorScheme.primary
      state.isHovered || state.isWeekSelected -> MaterialTheme.colorScheme.outlineVariant
      else -> Color.Transparent
    }
  val borderWidth =
    when {
      state.isSelected -> Indent.x4s
      state.isHovered || state.isWeekSelected -> Indent.x5s
      else -> 0.dp
    }
  val animatedColor = animateColorAsState(borderColor, tween(durationMillis = CELL_BORDER_ANIMATION_MS))
  val animatedWidth = animateDpAsState(borderWidth, tween(durationMillis = CELL_BORDER_ANIMATION_MS))
  return CellBorderState(animatedColor, animatedWidth)
}

private fun cellClickModifier(
  onClick: ((IntOffset) -> Unit)?,
  coordinates: () -> LayoutCoordinates?,
): Modifier =
  if (onClick != null) {
    Modifier.clickable {
      val coords = coordinates()
      if (coords != null) {
        val position = coords.positionInWindow()
        val offset = IntOffset(position.x.toInt(), (position.y + coords.size.height).toInt())
        onClick.invoke(offset)
      }
    }
  } else {
    Modifier
  }
