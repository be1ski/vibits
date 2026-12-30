package space.be1ski.vibits.feature.habits.presentation.view

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val MAX_WEEK_LABEL_WIDTH = 200.dp
private const val MAX_WEEK_LABEL_SHARE = 0.4f

/** The label column leaves most of a narrow [weekWidth] to the seven days. */
internal fun weekLabelWidth(weekWidth: Dp): Dp = minOf(MAX_WEEK_LABEL_WIDTH, weekWidth * MAX_WEEK_LABEL_SHARE)
