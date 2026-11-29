package space.be1ski.vibits.feature.habits.presentation.reducer

import space.be1ski.vibits.core.elm.Reducer
import space.be1ski.vibits.core.elm.reducer
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmOutcome
import space.be1ski.vibits.feature.habits.presentation.state.shouldStartPrewarm

/**
 * Sub-reducer for cache management. Prewarm is the only cache writer and runs one at a time:
 * a request that arrives while one runs, or repeats the last started inputs, is dropped.
 */
internal val cacheReducer: Reducer<HabitsAction.Cache, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.Cache.RequestPrewarmAllRanges -> {
        if (state.shouldStartPrewarm(action.inputs, hasMemos = action.memos.isNotEmpty())) {
          state {
            state.copy(
              isInitialLoading = true,
              needsCacheRefresh = false,
              lastStartedPrewarm = action.inputs,
              lastFinishedPrewarm = null,
            )
          }
          command(HabitsEffect.RunPrewarmAllRanges(action.memos, action.inputs))
        }
      }

      is HabitsAction.Cache.PrewarmSucceeded -> {
        val otherModes = state.activityDataCache.filterKeys { it.appMode != action.inputs.appMode }
        val fresh =
          action.results.associate {
            ActivityCacheKey(it.range, it.mode, it.appMode) to CachedActivity(it.weekData, it.configTimeline, it.successRate)
          }
        state {
          state.copy(
            activityDataCache = otherModes + fresh,
            lastFinishedPrewarm = PrewarmOutcome(action.inputs, failed = false),
            lastSucceededPrewarmRevision = action.inputs.memosRevision,
            isInitialLoading = false,
          )
        }
      }

      is HabitsAction.Cache.PrewarmFailed -> {
        state {
          state.copy(
            lastFinishedPrewarm = PrewarmOutcome(action.inputs, failed = true),
            isInitialLoading = false,
          )
        }
      }

      is HabitsAction.Cache.InvalidateAllCache -> {
        state {
          state.copy(
            activityDataCache = emptyMap(),
            needsCacheRefresh = true,
            lastFinishedPrewarm = null,
          )
        }
      }
    }
  }
