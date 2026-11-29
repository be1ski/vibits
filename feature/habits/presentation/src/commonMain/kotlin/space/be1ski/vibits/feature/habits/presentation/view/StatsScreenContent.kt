@file:Suppress("TooManyFunctions")

package space.be1ski.vibits.feature.habits.presentation.view
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_configure_habits
import space.be1ski.vibits.core.strings.generated.action_hide_memos
import space.be1ski.vibits.core.strings.generated.action_show_memos
import space.be1ski.vibits.core.strings.generated.action_track
import space.be1ski.vibits.core.strings.generated.format_habits_progress
import space.be1ski.vibits.core.strings.generated.format_memos_count
import space.be1ski.vibits.core.strings.generated.format_memos_today
import space.be1ski.vibits.core.strings.generated.hint_add_habits_config
import space.be1ski.vibits.core.strings.generated.label_habits_config
import space.be1ski.vibits.core.strings.generated.label_summary
import space.be1ski.vibits.core.strings.generated.label_time_day
import space.be1ski.vibits.core.strings.generated.label_time_evening
import space.be1ski.vibits.core.strings.generated.label_time_morning
import space.be1ski.vibits.core.strings.generated.label_time_night
import space.be1ski.vibits.core.strings.generated.label_today
import space.be1ski.vibits.core.strings.generated.msg_no_habits_yet
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.ui.date.DateFormatter
import space.be1ski.vibits.core.ui.theme.AppColors
import space.be1ski.vibits.core.ui.theme.resolve
import space.be1ski.vibits.core.utils.date.DAYS_IN_WEEK
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.findDayByDate
import space.be1ski.vibits.feature.habits.domain.model.forHabit
import space.be1ski.vibits.feature.habits.domain.model.lastSevenDays
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.FilterPostsUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.view.components.ChartDimens
import space.be1ski.vibits.feature.habits.presentation.view.components.ContributionGrid
import space.be1ski.vibits.feature.habits.presentation.view.components.ContributionGridState
import space.be1ski.vibits.feature.habits.presentation.view.components.HabitColorDot
import space.be1ski.vibits.feature.habits.presentation.view.components.WeeklyBarChart
import space.be1ski.vibits.feature.habits.presentation.view.components.WeeklyBarChartState
import space.be1ski.vibits.feature.habits.presentation.view.components.calculateLayout
import space.be1ski.vibits.feature.habits.presentation.view.components.localizedLabel
import space.be1ski.vibits.feature.memos.domain.model.Memo

@Composable
internal fun StatsInfoCard(
  derived: StatsScreenDerivedState,
  dispatch: (HabitsAction) -> Unit,
  onTrackToday: () -> Unit,
) {
  val state = derived.state
  val isHabitsMode = state.activityMode == ActivityMode.HABITS
  val hasTodayConfig = derived.todayConfig.isNotEmpty()

  if (!isHabitsMode || !hasTodayConfig || state.wideLayout) return

  val todayStatuses = derived.todayDay?.habitStatuses.orEmpty()
  val todayDone = todayStatuses.count { it.done }
  val todayTotal = todayStatuses.size

  if (todayTotal == 0) return

  StatsInfoCardLayout(
    primaryText = stringResource(Res.string.format_habits_progress, todayDone, todayTotal),
    actions = {
      IconButton(
        onClick = { dispatch(HabitsAction.Config.OpenConfigDialog(derived.currentHabitsConfig)) },
        modifier = Modifier.size(36.dp),
      ) {
        Icon(
          imageVector = Icons.Filled.Tune,
          contentDescription = stringResource(Res.string.label_habits_config),
          modifier = Modifier.size(20.dp),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (!state.wideLayout) {
        Button(onClick = onTrackToday) {
          Text(stringResource(Res.string.action_track))
        }
      }
    },
  )
}

@Composable
internal fun StatsHabitsEmptyState(
  derived: StatsScreenDerivedState,
  dispatch: (HabitsAction) -> Unit,
) {
  val state = derived.state
  if (state.activityMode != ActivityMode.HABITS || derived.currentHabitsConfig.isNotEmpty()) return
  OutlinedCard(modifier = Modifier.fillMaxWidth()) {
    Column(
      modifier = Modifier.padding(Indent.s),
      verticalArrangement = Arrangement.spacedBy(Indent.xs),
    ) {
      Text(stringResource(Res.string.msg_no_habits_yet), style = MaterialTheme.typography.titleSmall)
      Text(
        stringResource(Res.string.hint_add_habits_config),
        style = MaterialTheme.typography.bodySmall,
      )
      Button(onClick = { dispatch(HabitsAction.Config.OpenConfigDialog(emptyList())) }) {
        Text(stringResource(Res.string.action_configure_habits))
      }
    }
  }
}

@Composable
internal fun StatsPostsInfoCard(derived: StatsScreenDerivedState) {
  val state = derived.state
  if (state.activityMode != ActivityMode.POSTS) return

  val totalPosts = derived.weekData.weeks.sumOf { it.weeklyCount }
  val todayPosts = derived.todayDay?.count ?: 0

  if (totalPosts == 0 && todayPosts == 0) return

  val secondaryText =
    if (todayPosts > 0) {
      stringResource(Res.string.format_memos_today, todayPosts)
    } else {
      null
    }

  StatsInfoCardLayout(
    primaryText = stringResource(Res.string.format_memos_count, totalPosts),
    secondaryText = secondaryText,
  )
}

@Composable
private fun StatsInfoCardLayout(
  primaryText: String,
  secondaryText: String? = null,
  actions: @Composable RowScope.() -> Unit = {},
) {
  OutlinedCard(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier =
        Modifier
          .padding(Indent.s)
          .fillMaxWidth()
          .heightIn(min = INFO_CARD_MIN_HEIGHT),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(
        verticalArrangement = Arrangement.spacedBy(Indent.x2s),
        modifier = Modifier.weight(1f, fill = false),
      ) {
        Text(primaryText, style = MaterialTheme.typography.titleSmall)
        if (secondaryText != null) {
          Text(
            secondaryText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Row(
        horizontalArrangement = Arrangement.spacedBy(Indent.xs),
        verticalAlignment = Alignment.CenterVertically,
        content = actions,
      )
    }
  }
}

private val INFO_CARD_MIN_HEIGHT = 40.dp

private const val TIME_BLOCKS = 4
private const val HOURS_PER_BLOCK = 6
private const val INTENSITY_BASE = 0.3f
private const val INTENSITY_RANGE = 0.7f

@Composable
private fun WeeklyPostsHeatmap(
  memos: List<Memo>,
  weekStart: kotlinx.datetime.LocalDate,
  timeZone: TimeZone,
  compactHeight: Boolean,
  formatter: DateFormatter,
) {
  val weekEnd = weekStart.plus(DatePeriod(days = DAYS_IN_WEEK - 1))
  val countMatrix = rememberPostCountMatrix(memos, weekStart, weekEnd, timeZone)
  val maxCount = countMatrix.maxOfOrNull { row -> row.maxOrNull() ?: 0 } ?: 0

  val timeBlockLabels =
    listOf(
      stringResource(Res.string.label_time_night),
      stringResource(Res.string.label_time_morning),
      stringResource(Res.string.label_time_day),
      stringResource(Res.string.label_time_evening),
    )

  BoxWithConstraints {
    val labelWidth = HABIT_LABEL_WIDTH
    val spacing = ChartDimens.spacing(compactHeight)
    val availableWidth = (maxWidth - labelWidth - spacing).coerceAtLeast(0.dp)
    val layout =
      calculateLayout(
        maxWidth = availableWidth,
        columns = DAYS_IN_WEEK,
        minColumnSize = ChartDimens.minCell(compactHeight),
        spacing = spacing,
      )
    val cellSize = layout.columnSize

    Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
      HeatmapDayHeaders(weekStart, cellSize, labelWidth, spacing, formatter)
      HeatmapTimeBlocks(countMatrix, maxCount, timeBlockLabels, cellSize, labelWidth, spacing)
      HeatmapDayNumbers(weekStart, cellSize, labelWidth, spacing)
    }
  }
}

@Composable
private fun rememberPostCountMatrix(
  memos: List<Memo>,
  weekStart: kotlinx.datetime.LocalDate,
  weekEnd: kotlinx.datetime.LocalDate,
  timeZone: TimeZone,
): Array<IntArray> =
  remember(memos, weekStart, weekEnd, timeZone) {
    val matrix = Array(TIME_BLOCKS) { IntArray(DAYS_IN_WEEK) }
    memos.forEach { memo ->
      val instant = memo.createTime ?: memo.updateTime ?: return@forEach
      val dateTime = instant.toLocalDateTime(timeZone)
      val date = dateTime.date
      if (date !in weekStart..weekEnd) return@forEach

      val dayIndex = date.dayOfWeek.ordinal
      val blockIndex = dateTime.hour / HOURS_PER_BLOCK
      matrix[blockIndex][dayIndex]++
    }
    matrix
  }

@Composable
private fun HeatmapDayHeaders(
  weekStart: kotlinx.datetime.LocalDate,
  cellSize: androidx.compose.ui.unit.Dp,
  labelWidth: androidx.compose.ui.unit.Dp,
  spacing: androidx.compose.ui.unit.Dp,
  formatter: DateFormatter,
) {
  Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
    Spacer(modifier = Modifier.width(labelWidth))
    for (dayOffset in 0 until DAYS_IN_WEEK) {
      val date = weekStart.plus(DatePeriod(days = dayOffset))
      Box(modifier = Modifier.size(cellSize), contentAlignment = Alignment.Center) {
        Text(formatter.dayOfWeekShort(date.dayOfWeek), style = MaterialTheme.typography.labelSmall)
      }
    }
  }
}

@Composable
private fun HeatmapTimeBlocks(
  countMatrix: Array<IntArray>,
  maxCount: Int,
  timeBlockLabels: List<String>,
  cellSize: androidx.compose.ui.unit.Dp,
  labelWidth: androidx.compose.ui.unit.Dp,
  spacing: androidx.compose.ui.unit.Dp,
) {
  val activeColor = AppColors.habitBlue.resolve()
  val inactiveColor = AppColors.inactiveCell.resolve()

  timeBlockLabels.forEachIndexed { blockIndex, label ->
    Row(
      horizontalArrangement = Arrangement.spacedBy(spacing),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(text = label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(labelWidth))
      for (dayIndex in 0 until DAYS_IN_WEEK) {
        val count = countMatrix[blockIndex][dayIndex]
        val intensity = if (maxCount > 0) count.toFloat() / maxCount else 0f
        val cellColor =
          if (count > 0) {
            activeColor.copy(alpha = INTENSITY_BASE + intensity * INTENSITY_RANGE)
          } else {
            inactiveColor
          }
        Box(
          modifier =
            Modifier
              .size(cellSize)
              .background(cellColor, shape = MaterialTheme.shapes.extraSmall),
          contentAlignment = Alignment.Center,
        ) {
          if (count > 0) {
            Text(
              count.toString(),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun HeatmapDayNumbers(
  weekStart: kotlinx.datetime.LocalDate,
  cellSize: androidx.compose.ui.unit.Dp,
  labelWidth: androidx.compose.ui.unit.Dp,
  spacing: androidx.compose.ui.unit.Dp,
) {
  Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
    Spacer(modifier = Modifier.width(labelWidth))
    for (dayOffset in 0 until DAYS_IN_WEEK) {
      val date = weekStart.plus(DatePeriod(days = dayOffset))
      Box(modifier = Modifier.size(cellSize), contentAlignment = Alignment.Center) {
        Text(date.day.toString(), style = MaterialTheme.typography.labelSmall)
      }
    }
  }
}

@Composable
internal fun StatsCollapsiblePosts(
  derived: StatsScreenDerivedState,
  expanded: Boolean,
  onExpandedChange: (Boolean) -> Unit,
) {
  val state = derived.state
  if (state.activityMode != ActivityMode.POSTS) return

  val posts = derived.periodPosts
  if (posts.isEmpty()) return

  Column(verticalArrangement = Arrangement.spacedBy(Indent.xs)) {
    TextButton(onClick = { onExpandedChange(!expanded) }) {
      Text(
        if (expanded) {
          stringResource(Res.string.action_hide_memos)
        } else {
          stringResource(Res.string.action_show_memos)
        },
      )
    }
    AnimatedVisibility(
      visible = expanded,
      enter =
        fadeIn(animationSpec = tween(durationMillis = POSTS_LIST_ANIMATION_MS)) +
          expandVertically(animationSpec = tween(durationMillis = POSTS_LIST_ANIMATION_MS)),
      exit =
        fadeOut(animationSpec = tween(durationMillis = POSTS_LIST_ANIMATION_MS)) +
          shrinkVertically(animationSpec = tween(durationMillis = POSTS_LIST_ANIMATION_MS)),
    ) {
      Column(
        modifier =
          Modifier
            .heightIn(max = POSTS_LIST_MAX_HEIGHT)
            .verticalScroll(rememberScrollState()),
      ) {
        posts.forEachIndexed { index, memo ->
          CompactPostRow(memo = memo, timeZone = derived.timeZone, formatter = derived.dateFormatter)
          if (index < posts.lastIndex) {
            HorizontalDivider(
              modifier = Modifier.padding(vertical = Indent.x2s),
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = DIVIDER_ALPHA),
            )
          }
        }
      }
    }
  }
}

private val POSTS_LIST_MAX_HEIGHT = 200.dp
private const val DIVIDER_ALPHA = 0.5f
private const val DISABLED_CELL_ALPHA = 0.3f
private const val POSTS_LIST_ANIMATION_MS = 200

@Composable
private fun CompactPostRow(
  memo: Memo,
  timeZone: TimeZone,
  formatter: DateFormatter,
) {
  val instant = memo.createTime ?: memo.updateTime
  val dateLabel =
    instant?.let {
      formatter.compactDateTime(it.toLocalDateTime(timeZone))
    } ?: ""

  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = Indent.x2s),
    horizontalArrangement = Arrangement.spacedBy(Indent.s),
  ) {
    Text(
      dateLabel,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      memo.content
        .lines()
        .firstOrNull()
        ?.take(COMPACT_POST_MAX_LENGTH) ?: "",
      style = MaterialTheme.typography.bodySmall,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
  }
}

private const val COMPACT_POST_MAX_LENGTH = 50
private const val MATRIX_CELL_FILL_MS = 220
private const val MAX_MATRIX_CELL_HEIGHT_DP = 36

@Composable
internal fun StatsSummaryTitle() {
  Text(stringResource(Res.string.label_summary), style = MaterialTheme.typography.titleSmall)
}

@Composable
internal fun StatsMainChart(
  derived: StatsScreenDerivedState,
  dispatch: (HabitsAction) -> Unit,
) {
  val state = derived.state

  // For Posts/Week show time-of-day heatmap instead of contribution grid
  if (state.activityMode == ActivityMode.POSTS && state.range is ActivityRange.Week) {
    WeeklyPostsHeatmap(
      memos = FilterPostsUseCase(state.memos),
      weekStart = state.range.startDate,
      timeZone = derived.timeZone,
      compactHeight = derived.useCompactHeight,
      formatter = derived.dateFormatter,
    )
    return
  }

  val onDaySelected = rememberOnDaySelected(dispatch, state, derived)
  val onClearSelection = remember(dispatch) { { dispatch(HabitsAction.Selection.ClearSelection) } }
  val onEditRequested =
    remember(dispatch, derived.habitsConfigTimeline) {
      { day: ContributionDay ->
        val config = ExtractHabitsConfigUseCase.forDate(derived.habitsConfigTimeline, day.date)?.habits.orEmpty()
        dispatch(HabitsAction.Editor.OpenEditor(day = day, config = config))
      }
    }

  if (derived.showLast7DaysMatrix) {
    StatsMainChartMatrix(derived, dispatch)
  } else {
    StatsMainChartGrid(derived, onDaySelected, onClearSelection, onEditRequested)
  }
}

@Composable
private fun rememberOnDaySelected(
  dispatch: (HabitsAction) -> Unit,
  state: StatsScreenState,
  derived: StatsScreenDerivedState,
): (ContributionDay) -> Unit =
  remember(dispatch, state.activityMode, derived.weekData.weeks) {
    { day: ContributionDay ->
      dispatch(HabitsAction.Selection.SelectDay(day, "main"))
      if (state.activityMode == ActivityMode.POSTS) {
        val week =
          derived.weekData.weeks.firstOrNull { week ->
            week.days.any { it.date == day.date }
          }
        if (week != null) {
          dispatch(HabitsAction.Selection.SelectWeek(week))
        }
      }
    }
  }

@Composable
private fun StatsMainChartMatrix(
  derived: StatsScreenDerivedState,
  dispatch: (HabitsAction) -> Unit,
) {
  val onSingleHabitToggle =
    remember(dispatch, derived.currentHabitsConfig) {
      { day: ContributionDay, habitTag: String, habitLabel: String ->
        dispatch(HabitsAction.SingleToggle.RequestSingleHabitToggle(day, habitTag, habitLabel, derived.currentHabitsConfig))
      }
    }
  LastSevenDaysMatrix(
    days = derived.weekData.lastSevenDays(),
    habits = derived.currentHabitsConfig,
    compactHeight = derived.useCompactHeight,
    demoMode = derived.state.demoMode,
    formatter = derived.dateFormatter,
    today = derived.today,
    onHabitClick = onSingleHabitToggle,
  )
}

@Composable
private fun StatsMainChartGrid(
  derived: StatsScreenDerivedState,
  onDaySelected: (ContributionDay) -> Unit,
  onClearSelection: () -> Unit,
  onEditRequested: (ContributionDay) -> Unit,
) {
  val state = derived.state
  val habitsState = derived.habitsState
  val chartScrollState = rememberScrollState()
  val showTimeline = state.range is ActivityRange.Quarter || state.range is ActivityRange.Year
  val useCalendarLayout = state.range is ActivityRange.Month
  Box(Modifier.testTag(StatsTestTags.SUMMARY_MAP)) {
    ContributionGrid(
      state =
        ContributionGridState(
          weekData = derived.weekData,
          range = state.range,
          selectedDay = if (habitsState.activeSelectionId == "main") derived.selectedDay else null,
          selectedWeekStart =
            if (state.activityMode == ActivityMode.POSTS) habitsState.selectedWeek?.startDate else null,
          isActiveSelection = habitsState.activeSelectionId == "main",
          scrollState = chartScrollState,
          showWeekdayLegend = derived.showWeekdayLegend && !useCalendarLayout,
          showAllWeekdayLabels = true,
          compactHeight = derived.useCompactHeight,
          showTimeline = showTimeline,
          calendarLayout = useCalendarLayout,
          fitColumnsToPixels = derived.fitYearGridsToPixels,
          today = derived.today,
          demoMode = state.demoMode,
        ),
      dateFormatter = derived.dateFormatter,
      onDaySelected = onDaySelected,
      onClearSelection = onClearSelection,
      onEditRequested = onEditRequested,
      onCreateRequested = onEditRequested,
    )
  }
}

@Composable
internal fun StatsWeeklyChart(
  derived: StatsScreenDerivedState,
  dispatch: (HabitsAction) -> Unit,
) {
  val state = derived.state

  // Skip for non-Posts mode, Week view (only 1 bar), or Month view (calendar layout)
  if (state.activityMode != ActivityMode.POSTS ||
    state.range is ActivityRange.Week ||
    state.range is ActivityRange.Month
  ) {
    return
  }

  val habitsState = derived.habitsState
  val chartScrollState = rememberScrollState()
  WeeklyBarChart(
    state =
      WeeklyBarChartState(
        weekData = derived.weekData,
        selectedWeek = habitsState.selectedWeek,
        scrollState = chartScrollState,
        showWeekdayLegend = derived.showWeekdayLegend,
        compactHeight = derived.useCompactHeight,
      ),
    onWeekSelected = { week ->
      if (habitsState.selectedWeek?.startDate == week.startDate) {
        dispatch(HabitsAction.Selection.ClearSelection)
      } else {
        dispatch(HabitsAction.Selection.SelectWeek(week))
      }
    },
  )
}

@Composable
internal fun StatsHabitSections(
  derived: StatsScreenDerivedState,
  dispatch: (HabitsAction) -> Unit,
) {
  if (!derived.showHabitSections) {
    return
  }

  val habitsState = derived.habitsState
  val onClearSelection = remember(dispatch) { { dispatch(HabitsAction.Selection.ClearSelection) } }

  derived.currentHabitsConfig.forEach { habit ->
    val selectionId = "habit:${habit.tag}"
    val onDaySelected =
      remember(dispatch, selectionId) {
        { day: ContributionDay -> dispatch(HabitsAction.Selection.SelectDay(day, selectionId)) }
      }
    HabitActivitySection(
      state =
        HabitActivitySectionState(
          habit = habit,
          baseWeekData = derived.weekData,
          selectedDate = if (habitsState.activeSelectionId == selectionId) habitsState.selectedDate else null,
          isActiveSelection = habitsState.activeSelectionId == selectionId,
          showWeekdayLegend = derived.showWeekdayLegend,
          compactHeight = derived.useCompactHeight,
          fitColumnsToPixels = derived.fitYearGridsToPixels,
          range = derived.state.range,
          demoMode = derived.state.demoMode,
          today = derived.today,
          habitColor = habit.color,
        ),
      dateFormatter = derived.dateFormatter,
      onDaySelected = onDaySelected,
      onClearSelection = onClearSelection,
    )
  }
}

@Composable
private fun HabitActivitySection(
  state: HabitActivitySectionState,
  dateFormatter: DateFormatter,
  onDaySelected: (ContributionDay) -> Unit,
  onClearSelection: () -> Unit,
) {
  val habitWeekData =
    remember(state.baseWeekData, state.habit) {
      state.baseWeekData.forHabit(state.habit)
    }
  val selectedDay =
    remember(habitWeekData.weeks, state.habit, state.selectedDate) {
      state.selectedDate?.let { date -> habitWeekData.findDayByDate(date) }
    }
  val chartScrollState = rememberScrollState()

  Column(
    verticalArrangement = Arrangement.spacedBy(Indent.xs),
    modifier = Modifier.padding(top = Indent.s).testTag(StatsTestTags.habitMap(state.habit.tag)),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      HabitColorDot(state.habit.color, Modifier.testTag(StatsTestTags.habitDot(state.habit.tag)))
      Spacer(Modifier.width(Indent.xs))
      Text(state.habit.localizedLabel(state.demoMode), style = MaterialTheme.typography.titleSmall)
    }
    val showTimeline = state.range is ActivityRange.Quarter || state.range is ActivityRange.Year
    val useCalendarLayout = state.range is ActivityRange.Month
    ContributionGrid(
      state =
        ContributionGridState(
          weekData = habitWeekData,
          range = state.range,
          selectedDay = selectedDay,
          selectedWeekStart = null,
          isActiveSelection = state.isActiveSelection,
          scrollState = chartScrollState,
          showWeekdayLegend = state.showWeekdayLegend && !useCalendarLayout,
          showAllWeekdayLabels = true,
          compactHeight = state.compactHeight,
          showTimeline = showTimeline,
          calendarLayout = useCalendarLayout,
          fitColumnsToPixels = state.fitColumnsToPixels,
          today = state.today,
          habitColor = state.habitColor,
          demoMode = state.demoMode,
        ),
      dateFormatter = dateFormatter,
      onDaySelected = onDaySelected,
      onClearSelection = onClearSelection,
    )
  }
}

@Composable
internal fun StatsSelectedHabitChart(
  derived: StatsScreenDerivedState,
  dispatch: (HabitsAction) -> Unit,
  selectedHabitTag: String,
) {
  val habit = derived.currentHabitsConfig.firstOrNull { it.tag == selectedHabitTag } ?: return
  val selectionId = "habit:${habit.tag}"

  val onDaySelected =
    remember(dispatch, selectionId) {
      { day: ContributionDay -> dispatch(HabitsAction.Selection.SelectDay(day, selectionId)) }
    }
  val onClearSelection = remember(dispatch) { { dispatch(HabitsAction.Selection.ClearSelection) } }

  Box(Modifier.testTag(StatsTestTags.SELECTED_HABIT_CHART)) {
    if (derived.showLast7DaysMatrix) {
      val onSingleHabitToggle =
        remember(dispatch, derived.currentHabitsConfig) {
          { day: ContributionDay, habitTag: String, habitLabel: String ->
            dispatch(
              HabitsAction.SingleToggle.RequestSingleHabitToggle(day, habitTag, habitLabel, derived.currentHabitsConfig),
            )
          }
        }
      SingleHabitWeekStrip(
        days = derived.weekData.lastSevenDays(),
        habit = habit,
        compactHeight = derived.useCompactHeight,
        demoMode = derived.state.demoMode,
        formatter = derived.dateFormatter,
        onHabitClick = onSingleHabitToggle,
      )
    } else {
      SelectedHabitGrid(derived, habit, selectionId, onDaySelected, onClearSelection)
    }
  }
}

@Composable
private fun SelectedHabitGrid(
  derived: StatsScreenDerivedState,
  habit: HabitConfig,
  selectionId: String,
  onDaySelected: (ContributionDay) -> Unit,
  onClearSelection: () -> Unit,
) {
  val habitsState = derived.habitsState
  val habitWeekData =
    remember(derived.weekData, habit) {
      derived.weekData.forHabit(habit)
    }
  val selectedDay =
    remember(habitWeekData.weeks, habit, habitsState.selectedDate, habitsState.activeSelectionId) {
      if (habitsState.activeSelectionId == selectionId) {
        habitsState.selectedDate?.let { date -> habitWeekData.findDayByDate(date) }
      } else {
        null
      }
    }
  val chartScrollState = rememberScrollState()
  val showTimeline = derived.state.range is ActivityRange.Quarter || derived.state.range is ActivityRange.Year
  val useCalendarLayout = derived.state.range is ActivityRange.Month

  ContributionGrid(
    state =
      ContributionGridState(
        weekData = habitWeekData,
        range = derived.state.range,
        selectedDay = selectedDay,
        selectedWeekStart = null,
        isActiveSelection = habitsState.activeSelectionId == selectionId,
        scrollState = chartScrollState,
        showWeekdayLegend = derived.showWeekdayLegend && !useCalendarLayout,
        showAllWeekdayLabels = true,
        compactHeight = derived.useCompactHeight,
        showTimeline = showTimeline,
        calendarLayout = useCalendarLayout,
        today = derived.today,
        habitColor = habit.color,
        demoMode = derived.state.demoMode,
      ),
    dateFormatter = derived.dateFormatter,
    onDaySelected = onDaySelected,
    onClearSelection = onClearSelection,
  )
}

@Composable
private fun SingleHabitWeekStrip(
  days: List<ContributionDay>,
  habit: HabitConfig,
  compactHeight: Boolean,
  demoMode: Boolean,
  formatter: DateFormatter,
  onHabitClick: (day: ContributionDay, habitTag: String, habitLabel: String) -> Unit,
) {
  if (days.isEmpty()) return

  BoxWithConstraints {
    val labelWidth = HABIT_LABEL_WIDTH
    val spacing = ChartDimens.spacing(compactHeight)
    val availableWidth = (maxWidth - labelWidth - spacing).coerceAtLeast(0.dp)
    val layout =
      calculateLayout(
        maxWidth = availableWidth,
        columns = days.size.coerceAtLeast(1),
        minColumnSize = ChartDimens.minCell(compactHeight),
        spacing = spacing,
      )
    val cellWidth = layout.columnSize
    val cellHeight = cellWidth.coerceAtMost(MAX_MATRIX_CELL_HEIGHT_DP.dp)

    Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
      Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
        Spacer(modifier = Modifier.width(labelWidth))
        days.forEach { day ->
          Box(
            modifier = Modifier.size(width = cellWidth, height = cellHeight),
            contentAlignment = Alignment.Center,
          ) {
            Text(formatter.dayOfWeekShort(day.date.dayOfWeek), style = MaterialTheme.typography.labelSmall)
          }
        }
      }
      SingleHabitRow(
        days = days,
        habit = habit,
        demoMode = demoMode,
        dimensions = HabitRowDimensions(cellWidth, cellHeight, labelWidth, spacing),
        onHabitClick = onHabitClick,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
        Spacer(modifier = Modifier.width(labelWidth))
        days.forEach { day ->
          Box(
            modifier = Modifier.size(width = cellWidth, height = cellHeight),
            contentAlignment = Alignment.Center,
          ) {
            Text(day.date.day.toString(), style = MaterialTheme.typography.labelSmall)
          }
        }
      }
    }
  }
}

@Composable
private fun SingleHabitRow(
  days: List<ContributionDay>,
  habit: HabitConfig,
  demoMode: Boolean,
  dimensions: HabitRowDimensions,
  onHabitClick: (day: ContributionDay, habitTag: String, habitLabel: String) -> Unit,
) {
  val pendingColor = AppColors.inactiveCell.resolve()
  Row(
    horizontalArrangement = Arrangement.spacedBy(dimensions.spacing),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = habit.localizedLabel(demoMode),
      style = MaterialTheme.typography.bodySmall,
      modifier = Modifier.width(dimensions.labelWidth),
    )
    days.forEach { day ->
      val done = day.habitStatuses.firstOrNull { status -> status.tag == habit.tag }?.done == true
      val alpha = if (!day.isClickable) DISABLED_CELL_ALPHA else 1f
      val targetColor =
        if (done) {
          androidx.compose.ui.graphics
            .Color(habit.color.argb)
        } else {
          pendingColor
        }
      val cellColor by animateColorAsState(
        targetValue = targetColor.copy(alpha = alpha),
        animationSpec = tween(durationMillis = MATRIX_CELL_FILL_MS),
      )
      Box(
        modifier =
          Modifier
            .size(width = dimensions.cellWidth, height = dimensions.cellHeight)
            .background(cellColor, shape = MaterialTheme.shapes.extraSmall)
            .then(
              if (day.isClickable) {
                Modifier.clickable { onHabitClick(day, habit.tag, habit.label) }
              } else {
                Modifier
              },
            ),
      )
    }
  }
}

@Suppress("LongMethod")
@Composable
private fun LastSevenDaysMatrix(
  days: List<ContributionDay>,
  habits: List<HabitConfig>,
  compactHeight: Boolean,
  demoMode: Boolean,
  formatter: DateFormatter,
  today: LocalDate,
  onHabitClick: (day: ContributionDay, habitTag: String, habitLabel: String) -> Unit = { _, _, _ -> },
) {
  if (days.isEmpty() || habits.isEmpty()) {
    return
  }
  BoxWithConstraints(modifier = Modifier.testTag(StatsTestTags.WEEK_MATRIX)) {
    val labelWidth = HABIT_LABEL_WIDTH
    val spacing = ChartDimens.spacing(compactHeight)
    val availableWidth = (maxWidth - labelWidth - spacing).coerceAtLeast(0.dp)
    val layout =
      calculateLayout(
        maxWidth = availableWidth,
        columns = days.size.coerceAtLeast(1),
        minColumnSize = ChartDimens.minCell(compactHeight),
        spacing = spacing,
      )
    val cellWidth = layout.columnSize
    val cellHeight = cellWidth.coerceAtMost(MAX_MATRIX_CELL_HEIGHT_DP.dp)
    val todayLabel = stringResource(Res.string.label_today)
    Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
      Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
        Spacer(modifier = Modifier.width(labelWidth))
        days.forEach { day ->
          Box(
            modifier = Modifier.size(width = cellWidth, height = cellHeight),
            contentAlignment = Alignment.Center,
          ) {
            val isToday = day.date == today
            Text(
              formatter.dayOfWeekShort(day.date.dayOfWeek),
              style = MaterialTheme.typography.labelSmall,
              color = if (isToday) MaterialTheme.colorScheme.primary else Color.Unspecified,
              fontWeight = if (isToday) FontWeight.Bold else null,
              modifier = if (isToday) Modifier.semantics { stateDescription = todayLabel } else Modifier,
            )
          }
        }
      }
      val pendingColor = AppColors.inactiveCell.resolve()
      habits.forEach { habit ->
        Row(
          horizontalArrangement = Arrangement.spacedBy(spacing),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = habit.localizedLabel(demoMode),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(labelWidth),
          )
          days.forEach { day ->
            val done = day.habitStatuses.firstOrNull { status -> status.tag == habit.tag }?.done == true
            val alpha = if (!day.isClickable) DISABLED_CELL_ALPHA else 1f
            val targetColor =
              if (done) {
                androidx.compose.ui.graphics
                  .Color(habit.color.argb)
              } else {
                pendingColor
              }
            val cellColor by animateColorAsState(
              targetValue = targetColor.copy(alpha = alpha),
              animationSpec = tween(durationMillis = MATRIX_CELL_FILL_MS),
            )
            Box(
              modifier =
                Modifier
                  .size(width = cellWidth, height = cellHeight)
                  .background(cellColor, shape = MaterialTheme.shapes.extraSmall)
                  .then(
                    if (day.isClickable) {
                      Modifier.clickable { onHabitClick(day, habit.tag, habit.label) }
                    } else {
                      Modifier
                    },
                  ),
            )
          }
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
        Spacer(modifier = Modifier.width(labelWidth))
        days.forEach { day ->
          Box(
            modifier = Modifier.size(width = cellWidth, height = cellHeight),
            contentAlignment = Alignment.Center,
          ) {
            Text(day.date.day.toString(), style = MaterialTheme.typography.labelSmall)
          }
        }
      }
    }
  }
}
