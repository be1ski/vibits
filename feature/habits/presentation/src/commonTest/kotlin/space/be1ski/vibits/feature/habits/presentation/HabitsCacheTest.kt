package space.be1ski.vibits.feature.habits.presentation
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.ActivitySummary
import space.be1ski.vibits.feature.habits.domain.model.ActivityWeek
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.reducer.habitsReducer
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.habits.presentation.state.shouldStartPrewarm
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Tests for TEA cache functionality (TC-01..TC-10).
 */
class HabitsCacheTest {
  private val reducer = habitsReducer

  @Test
  fun `TC-10 switching app mode should invalidate cache and trigger prewarm`() {
    // Given: Demo mode with cached data
    val week1Range = ActivityRange.Week(LocalDate(2026, 1, 20))
    val demoKey = ActivityCacheKey(week1Range, ActivityMode.HABITS, AppMode.DEMO)
    val demoData =
      CachedActivity(
        weekData =
          ActivitySummary(
            weeks = listOf(ActivityWeek(startDate = week1Range.startDate, days = emptyList(), weeklyCount = 0)),
            maxDaily = 0,
            maxWeekly = 0,
          ),
        configTimeline = emptyList(),
        successRate = null,
      )
    val inputs = PrewarmInputs(memosRevision = 1, appMode = AppMode.DEMO, today = LocalDate(2026, 1, 20))
    val initialState =
      HabitsState(
        activityDataCache = mapOf(demoKey to demoData),
        isInitialLoading = false,
        lastStartedPrewarm = inputs,
      )

    // When: InvalidateAllCache action dispatched (app shell does this on mode switch)
    val (newState, _) = reducer.invoke(HabitsAction.Cache.InvalidateAllCache, initialState)

    // Then: cache should be cleared and the same inputs start a run again
    assertTrue(newState.activityDataCache.isEmpty(), "Cache should be cleared on mode switch")
    assertTrue(newState.shouldStartPrewarm(inputs, hasMemos = true), "The same inputs should start a run again")
  }

  @Test
  fun `TC-06 memo operations should close editor and trigger refresh`() {
    val initialState = savingEditor
    val actions = listOf(HabitsAction.Response.MemoSaved(saveId = 1), HabitsAction.Response.MemoUnchanged(saveId = 1))

    actions.forEach { action ->
      val (newState, effects) = reducer.invoke(action, initialState)
      assertEquals(false, newState.isSaving, "Action $action should end the save")
      assertEquals(false, newState.isEditorOpen, "Action $action should close the editor")
      assertTrue(effects.commands.any { it is HabitsEffect.RefreshMemos }, "Action $action should trigger RefreshMemos")
    }
  }

  @Test
  fun `TC-07 memo update should not clear cache`() {
    // Given: cache with data
    val appMode = AppMode.DEMO
    val week1Range = ActivityRange.Week(LocalDate(2026, 1, 13))
    val week2Range = ActivityRange.Week(LocalDate(2026, 1, 20))
    val week1Key = ActivityCacheKey(week1Range, ActivityMode.HABITS, appMode)
    val week2Key = ActivityCacheKey(week2Range, ActivityMode.HABITS, appMode)
    val cachedData =
      CachedActivity(
        weekData = ActivitySummary(weeks = emptyList(), maxDaily = 0, maxWeekly = 0),
        configTimeline = emptyList(),
        successRate = null,
      )
    val initialState =
      savingEditor.copy(
        activityDataCache = mapOf(week1Key to cachedData, week2Key to cachedData),
      )

    // When: the running save is answered, or a late answer arrives
    mapOf(savingEditor.runningSaveId to false, null to true).forEach { (runningSaveId, isEditorOpen) ->
      val (newState, effects) =
        reducer.invoke(HabitsAction.Response.MemoSaved(saveId = 1), initialState.copy(runningSaveId = runningSaveId))

      // Then: only the running save closes the editor, and the cache is never cleared
      assertEquals(isEditorOpen, newState.isEditorOpen, "Running save: $runningSaveId")
      assertEquals(initialState.activityDataCache, newState.activityDataCache, "Running save: $runningSaveId")
      assertEquals(listOf<HabitsEffect>(HabitsEffect.RefreshMemos), effects.commands, "Running save: $runningSaveId")
    }
  }

  private val savingEditor =
    HabitsState(
      editorDay =
        ContributionDay(
          date = LocalDate(2026, 1, 20),
          count = 0,
          totalHabits = 0,
          completionRatio = 0f,
          habitStatuses = emptyList(),
          dailyMemos = emptyList(),
          inRange = true,
        ),
      memoToDelete = Memo("memos/1", "content"),
      lastSaveId = 1,
      runningSaveId = 1,
    )
}
