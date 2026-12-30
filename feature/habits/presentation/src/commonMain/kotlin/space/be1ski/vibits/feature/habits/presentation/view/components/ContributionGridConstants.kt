package space.be1ski.vibits.feature.habits.presentation.view.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.feature.habits.domain.model.HabitsConfigEntry
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo

/**
 * Memoized builder for habits config timeline.
 */
@Composable
fun rememberHabitsConfigTimeline(memos: List<Memo>): List<HabitsConfigEntry> {
  val timeZone = remember { TimeZoneContext.System.currentTimeZone() }
  return remember(memos, timeZone) {
    ExtractHabitsConfigUseCase(memos, timeZone)
  }
}

/**
 * Calculates layout sizes in whole pixels, so the label column, its gap and the columns placed by Compose fit into [widthPx].
 * The minimum rounds down: a column a fraction of a pixel narrower is better than a scroll nobody sees.
 */
internal fun Density.calculateLayout(
  widthPx: Int,
  columns: Int,
  minColumnSize: Dp,
  spacing: Dp,
  labelWidth: Dp,
): ChartLayout {
  val safeColumns = columns.coerceAtLeast(1)
  val gapPx = spacing.roundToPx()
  val labelPx = if (labelWidth > 0.dp) labelWidth.roundToPx() + gapPx else 0
  val totalGapPx = gapPx * (safeColumns - 1)
  val fitPx = (widthPx - labelPx - totalGapPx) / safeColumns
  val minPx = minColumnSize.toPx().toInt()
  val useScroll = fitPx < minPx
  val columnPx = if (useScroll) minPx else fitPx
  return ChartLayout(
    columnSize = columnPx.toDp(),
    spacing = gapPx.toDp(),
    contentWidth = (columnPx * safeColumns + totalGapPx).toDp(),
    useScroll = useScroll,
  )
}
