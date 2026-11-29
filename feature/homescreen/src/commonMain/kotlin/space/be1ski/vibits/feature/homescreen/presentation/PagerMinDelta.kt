package space.be1ski.vibits.feature.homescreen.presentation

import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateActivityRangeDeltaUseCase

private const val PAGER_CENTER_PAGE = 500

internal fun pagerMinDelta(
  minRange: ActivityRange?,
  currentRange: ActivityRange,
  selectedRange: ActivityRange,
): Int =
  minOf(
    minRange?.let { CalculateActivityRangeDeltaUseCase(currentRange, it) } ?: -PAGER_CENTER_PAGE,
    CalculateActivityRangeDeltaUseCase(currentRange, selectedRange),
    0,
  )
