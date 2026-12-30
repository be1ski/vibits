package space.be1ski.vibits.feature.habits.presentation.view.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.feature.habits.domain.model.HabitsConfigEntry
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.math.floor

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
 * Calculates layout sizes for a fixed number of columns.
 */
internal fun calculateLayout(
  maxWidth: Dp,
  columns: Int,
  minColumnSize: Dp,
  spacing: Dp,
  maxColumnSize: Dp? = null,
): ChartLayout {
  val safeColumns = columns.coerceAtLeast(1)
  val totalSpacing = spacing * (safeColumns - 1)
  val calculated = (maxWidth - totalSpacing) / safeColumns
  val useScroll = calculated < minColumnSize
  val capped = maxColumnSize?.let { calculated.coerceAtMost(it) } ?: calculated
  val columnSize = if (useScroll) minColumnSize else capped
  val contentWidth = columnSize * safeColumns + totalSpacing
  return ChartLayout(columnSize = columnSize, spacing = spacing, contentWidth = contentWidth, useScroll = useScroll)
}

/**
 * Calculates layout sizes in whole pixels, so columns and gaps placed by Compose fit into [maxWidth].
 */
internal fun calculatePixelLayout(
  maxWidth: Dp,
  columns: Int,
  minColumnSize: Dp,
  spacing: Dp,
  density: Density,
): ChartLayout =
  with(density) {
    val safeColumns = columns.coerceAtLeast(1)
    val gapPx = spacing.roundToPx()
    val totalGapPx = gapPx * (safeColumns - 1)
    val fitPx = (floor(maxWidth.toPx()).toInt() - totalGapPx) / safeColumns
    val minPx = minColumnSize.roundToPx()
    val useScroll = fitPx < minPx
    val columnPx = if (useScroll) minPx else fitPx
    ChartLayout(
      columnSize = columnPx.toDp(),
      spacing = gapPx.toDp(),
      contentWidth = (columnPx * safeColumns + totalGapPx).toDp(),
      useScroll = useScroll,
    )
  }
