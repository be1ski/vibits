package space.be1ski.vibits.feature.habits.presentation.state

import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity

fun HabitsState.shouldStartPrewarm(
  inputs: PrewarmInputs,
  hasMemos: Boolean,
): Boolean = hasMemos && !isInitialLoading && (needsCacheRefresh || inputs != lastStartedPrewarm)

fun HabitsState.prewarmFailedFor(inputs: PrewarmInputs): Boolean = lastFinishedPrewarm == PrewarmOutcome(inputs, failed = true)

fun HabitsState.prewarmSucceededFor(inputs: PrewarmInputs): Boolean = lastFinishedPrewarm == PrewarmOutcome(inputs, failed = false)

/**
 * Gets cached activity data for the given range, mode, and app mode.
 */
fun HabitsState.getActivityData(
  range: ActivityRange,
  mode: ActivityMode,
  appMode: AppMode,
): CachedActivity? = activityDataCache[ActivityCacheKey(range, mode, appMode)]
