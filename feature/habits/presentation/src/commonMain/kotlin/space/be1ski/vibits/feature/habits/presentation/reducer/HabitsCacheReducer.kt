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
import space.be1ski.vibits.feature.journal.domain.emptyJournal

/**
 * Sub-reducer for cache management. Prewarm is the only cache writer and runs one at a time:
 * a request that arrives while one runs, or repeats the last started inputs, is dropped.
 */
internal val cacheReducer: Reducer<HabitsAction.Cache, HabitsState, HabitsEffect, Nothing> =
  reducer { action, state ->
    when (action) {
      is HabitsAction.Cache.RequestPrewarmAllRanges -> {
        if (state.shouldStartPrewarm(action.inputs, hasRecords = action.journal != emptyJournal)) {
          state {
            state.copy(
              isInitialLoading = true,
              lastStartedPrewarm = action.inputs,
              lastFinishedPrewarm = null,
            )
          }
          command(HabitsEffect.RunPrewarmAllRanges(action.journal, action.inputs))
        }
      }

      is HabitsAction.Cache.PrewarmSucceeded -> {
        val otherModes = state.activityDataCache.filterKeys { it.appMode != action.inputs.appMode }
        val fresh =
          action.results.associate {
            ActivityCacheKey(it.range, it.mode, it.appMode) to CachedActivity(it.weekData, it.lists, it.successRate)
          }
        state {
          if (state.lastStartedPrewarm == action.inputs) {
            state.copy(
              activityDataCache = otherModes + fresh,
              lastFinishedPrewarm = PrewarmOutcome(action.inputs, failed = false),
              lastSucceededPrewarmRevision = action.inputs.journalRevision,
              isInitialLoading = false,
            )
          } else {
            state.withoutRun()
          }
        }
      }

      is HabitsAction.Cache.PrewarmFailed -> {
        state {
          if (state.lastStartedPrewarm == action.inputs) {
            state.copy(
              lastFinishedPrewarm = PrewarmOutcome(action.inputs, failed = true),
              isInitialLoading = false,
            )
          } else {
            state.withoutRun()
          }
        }
      }

      is HabitsAction.Cache.InvalidateAllCache -> {
        state {
          state.copy(
            activityDataCache = emptyMap(),
            lastStartedPrewarm = null,
            lastFinishedPrewarm = null,
          )
        }
      }
    }
  }

/** The cache was invalidated during the run: what came of it is about a journal that is no longer shown. */
private fun HabitsState.withoutRun(): HabitsState = copy(isInitialLoading = false)
