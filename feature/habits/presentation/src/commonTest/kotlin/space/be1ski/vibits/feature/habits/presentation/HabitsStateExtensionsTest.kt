package space.be1ski.vibits.feature.habits.presentation
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.ActivitySummary
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmOutcome
import space.be1ski.vibits.feature.habits.presentation.state.getActivityData
import space.be1ski.vibits.feature.habits.presentation.state.isDataLoading
import space.be1ski.vibits.feature.habits.presentation.state.prewarmFailedFor
import space.be1ski.vibits.feature.habits.presentation.state.prewarmSucceededFor
import space.be1ski.vibits.feature.habits.presentation.state.shouldStartPrewarm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HabitsStateExtensionsTest {
  private val inputsA = PrewarmInputs(memosRevision = 5, appMode = AppMode.ONLINE, today = LocalDate(2026, 11, 30))
  private val inputsB = inputsA.copy(today = LocalDate(2026, 12, 1))

  @Test
  fun `when there are no memos then no prewarm`() {
    assertFalse(HabitsState().shouldStartPrewarm(inputsA, hasMemos = false))
  }

  @Test
  fun `when a prewarm runs then no prewarm`() {
    val state = HabitsState(isInitialLoading = true, lastStartedPrewarm = inputsA)

    assertFalse(state.shouldStartPrewarm(inputsB, hasMemos = true))
  }

  @Test
  fun `when inputs equal the last started then no prewarm`() {
    val state = HabitsState(lastStartedPrewarm = inputsA, lastFinishedPrewarm = PrewarmOutcome(inputsA, failed = false))

    assertFalse(state.shouldStartPrewarm(inputsA, hasMemos = true))
  }

  @Test
  fun `when the date changed then a prewarm starts`() {
    val state = HabitsState(lastStartedPrewarm = inputsA, lastFinishedPrewarm = PrewarmOutcome(inputsA, failed = false))

    assertTrue(state.shouldStartPrewarm(inputsB, hasMemos = true))
  }

  @Test
  fun `when the same inputs failed then no prewarm starts again`() {
    val state = HabitsState(lastStartedPrewarm = inputsA, lastFinishedPrewarm = PrewarmOutcome(inputsA, failed = true))

    assertFalse(state.shouldStartPrewarm(inputsA, hasMemos = true))
  }

  @Test
  fun `when the cache needs refresh then a prewarm starts with the same inputs`() {
    val state = HabitsState(lastStartedPrewarm = inputsA, needsCacheRefresh = true)

    assertTrue(state.shouldStartPrewarm(inputsA, hasMemos = true))
  }

  @Test
  fun `when the last prewarm with these inputs failed then only prewarmFailedFor them is true`() {
    val state = HabitsState(lastFinishedPrewarm = PrewarmOutcome(inputsA, failed = true))

    assertTrue(state.prewarmFailedFor(inputsA))
    assertFalse(state.prewarmFailedFor(inputsB))
    assertFalse(state.prewarmSucceededFor(inputsA))
  }

  @Test
  fun `when the last prewarm with these inputs succeeded then only prewarmSucceededFor them is true`() {
    val state = HabitsState(lastFinishedPrewarm = PrewarmOutcome(inputsA, failed = false))

    assertTrue(state.prewarmSucceededFor(inputsA))
    assertFalse(state.prewarmSucceededFor(inputsB))
    assertFalse(state.prewarmFailedFor(inputsA))
  }

  @Test
  fun `when isInitialLoading and key not in cache then isDataLoading returns true`() {
    val key = ActivityCacheKey(ActivityRange.Week(LocalDate(2026, 1, 20)), ActivityMode.HABITS, AppMode.ONLINE)
    val state = HabitsState(isInitialLoading = true, activityDataCache = emptyMap())

    assertTrue(state.isDataLoading(key))
  }

  @Test
  fun `when isInitialLoading but key is in cache then isDataLoading returns false`() {
    val key = ActivityCacheKey(ActivityRange.Week(LocalDate(2026, 1, 20)), ActivityMode.HABITS, AppMode.ONLINE)
    val data = CachedActivity(ActivitySummary(emptyList(), 0, 0), emptyList(), null)
    val state = HabitsState(isInitialLoading = true, activityDataCache = mapOf(key to data))

    assertFalse(state.isDataLoading(key))
  }

  @Test
  fun `when needsCacheRefresh and key not in cache then isDataLoading returns true`() {
    val key = ActivityCacheKey(ActivityRange.Week(LocalDate(2026, 1, 20)), ActivityMode.HABITS, AppMode.ONLINE)
    val state = HabitsState(needsCacheRefresh = true, activityDataCache = emptyMap())

    assertTrue(state.isDataLoading(key))
  }

  @Test
  fun `when needsCacheRefresh but key is in cache then isDataLoading returns false`() {
    val key = ActivityCacheKey(ActivityRange.Week(LocalDate(2026, 1, 20)), ActivityMode.HABITS, AppMode.ONLINE)
    val data = CachedActivity(ActivitySummary(emptyList(), 0, 0), emptyList(), null)
    val state = HabitsState(needsCacheRefresh = true, activityDataCache = mapOf(key to data))

    assertFalse(state.isDataLoading(key))
  }

  @Test
  fun `when not loading and key in cache then isDataLoading returns false`() {
    val key = ActivityCacheKey(ActivityRange.Week(LocalDate(2026, 1, 20)), ActivityMode.HABITS, AppMode.ONLINE)
    val data = CachedActivity(ActivitySummary(emptyList(), 0, 0), emptyList(), null)
    val state = HabitsState(isInitialLoading = false, activityDataCache = mapOf(key to data))

    assertFalse(state.isDataLoading(key))
  }

  @Test
  fun `when cached data present then getActivityData returns it`() {
    val range = ActivityRange.Week(LocalDate(2026, 1, 20))
    val mode = ActivityMode.HABITS
    val appMode = AppMode.ONLINE
    val key = ActivityCacheKey(range, mode, appMode)
    val data = CachedActivity(ActivitySummary(emptyList(), 0, 0), emptyList(), null)
    val state = HabitsState(activityDataCache = mapOf(key to data))

    val result = state.getActivityData(range, mode, appMode)

    assertNotNull(result)
    assertEquals(data, result)
  }

  @Test
  fun `when not cached then getActivityData returns null`() {
    val state = HabitsState(activityDataCache = emptyMap())

    val result = state.getActivityData(ActivityRange.Week(LocalDate(2026, 1, 20)), ActivityMode.HABITS, AppMode.ONLINE)

    assertNull(result)
  }

  @Test
  fun `when different range then getActivityData returns null`() {
    val range1 = ActivityRange.Week(LocalDate(2026, 1, 20))
    val range2 = ActivityRange.Week(LocalDate(2026, 1, 27))
    val key = ActivityCacheKey(range1, ActivityMode.HABITS, AppMode.ONLINE)
    val data = CachedActivity(ActivitySummary(emptyList(), 0, 0), emptyList(), null)
    val state = HabitsState(activityDataCache = mapOf(key to data))

    val result = state.getActivityData(range2, ActivityMode.HABITS, AppMode.ONLINE)

    assertNull(result)
  }

  @Test
  fun `when different mode then getActivityData returns null`() {
    val range = ActivityRange.Week(LocalDate(2026, 1, 20))
    val key = ActivityCacheKey(range, ActivityMode.HABITS, AppMode.ONLINE)
    val data = CachedActivity(ActivitySummary(emptyList(), 0, 0), emptyList(), null)
    val state = HabitsState(activityDataCache = mapOf(key to data))

    val result = state.getActivityData(range, ActivityMode.POSTS, AppMode.ONLINE)

    assertNull(result)
  }

  @Test
  fun `when different app mode then getActivityData returns null`() {
    val range = ActivityRange.Week(LocalDate(2026, 1, 20))
    val key = ActivityCacheKey(range, ActivityMode.HABITS, AppMode.ONLINE)
    val data = CachedActivity(ActivitySummary(emptyList(), 0, 0), emptyList(), null)
    val state = HabitsState(activityDataCache = mapOf(key to data))

    val result = state.getActivityData(range, ActivityMode.HABITS, AppMode.DEMO)

    assertNull(result)
  }
}
