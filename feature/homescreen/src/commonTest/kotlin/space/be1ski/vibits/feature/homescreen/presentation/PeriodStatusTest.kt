package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.ActivitySummary
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PeriodContent
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmOutcome
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.reducer.memosReducer
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class PeriodStatusTest {
  private val today = LocalDate(2026, 11, 30)
  private val inputs = PrewarmInputs(5, AppMode.ONLINE, today)
  private val key = ActivityCacheKey(ActivityRange.Week(today), ActivityMode.HABITS, AppMode.ONLINE)
  private val cached = CachedActivity(ActivitySummary(emptyList(), 0, 0), emptyList(), null)
  private val records = journal(thoughts = listOf(thought("", "2026-11-30T12:00:00Z", id = "1")))
  private val memos = MemosState(journal = records, initialDataLoaded = true)
  private val success = PrewarmOutcome(inputs, failed = false)
  private val failure = PrewarmOutcome(inputs, failed = true)

  private fun content(
    memosState: MemosState = memos,
    habits: HabitsState = HabitsState(),
    forInputs: PrewarmInputs = inputs,
    forKey: ActivityCacheKey = key,
  ) = resolvePeriodContent(forKey, memosState, habits, forInputs)

  private fun status(
    memosState: MemosState = memos,
    habits: HabitsState = HabitsState(),
    forInputs: PrewarmInputs = inputs,
  ) = resolveStatusLine(memosState, habits, forInputs)

  @Test
  fun `when the key is cached then data`() {
    assertEquals(PeriodContent.DATA, content(habits = HabitsState(activityDataCache = mapOf(key to cached))))
  }

  @Test
  fun `when the key is cached and the current prewarm failed then the old data stays`() {
    val habits = HabitsState(activityDataCache = mapOf(key to cached), lastFinishedPrewarm = failure)
    assertEquals(PeriodContent.DATA, content(habits = habits))
  }

  @Test
  fun `when the key is missing and no prewarm with current inputs finished then loading`() {
    assertEquals(PeriodContent.LOADING, content())
    val other = PrewarmOutcome(inputs.copy(memosRevision = 4), failed = false)
    assertEquals(PeriodContent.LOADING, content(habits = HabitsState(lastFinishedPrewarm = other)))
    AppMode.entries.filter { it != AppMode.ONLINE }.forEach { mode ->
      val modeInputs = inputs.copy(appMode = mode)
      assertEquals(
        PeriodContent.LOADING,
        content(forInputs = modeInputs, forKey = key.copy(appMode = mode)),
      )
    }
  }

  @Test
  fun `when the date moved to a new week before the prewarm then loading`() {
    val oldWeek = key.copy(range = ActivityRange.Week(LocalDate(2026, 11, 23)))
    val habits =
      HabitsState(
        activityDataCache = mapOf(oldWeek to cached),
        lastFinishedPrewarm = PrewarmOutcome(inputs.copy(today = LocalDate(2026, 11, 29)), failed = false),
      )
    assertEquals(PeriodContent.LOADING, content(habits = habits))
  }

  @Test
  fun `when a successful prewarm with current inputs lacks the key then empty`() {
    assertEquals(PeriodContent.EMPTY, content(habits = HabitsState(lastFinishedPrewarm = success)))
  }

  @Test
  fun `when the prewarm with current inputs failed and the key is missing then calc error`() {
    assertEquals(PeriodContent.CALC_ERROR, content(habits = HabitsState(lastFinishedPrewarm = failure)))
  }

  @Test
  fun `when memos are empty after loading then empty even with a stale cache`() {
    val habits = HabitsState(activityDataCache = mapOf(key to cached))
    assertEquals(PeriodContent.EMPTY, content(memosState = MemosState(initialDataLoaded = true), habits = habits))
  }

  @Test
  fun `when memos are empty before the first load then loading`() {
    assertEquals(PeriodContent.LOADING, content(memosState = MemosState(initialDataLoaded = false)))
  }

  @Test
  fun `when an online load is in flight then refreshing`() {
    val loading = memos.copy(remoteLoadsInFlight = 1)
    assertEquals(StatusLine(refreshing = true, calcFailed = false), status(memosState = loading))
    val settled = HabitsState(lastFinishedPrewarm = success, lastSucceededPrewarmRevision = 5)
    assertEquals(PeriodContent.EMPTY, content(memosState = loading, habits = settled))
    assertEquals(StatusLine(refreshing = true, calcFailed = false), status(memosState = loading, habits = settled))
  }

  @Test
  fun `when the response revision is not prewarmed yet then refreshing`() {
    val state = memos.copy(lastRemoteRevision = 5)
    val habits = HabitsState(lastSucceededPrewarmRevision = 4)
    assertEquals(StatusLine(refreshing = true, calcFailed = false), status(memosState = state, habits = habits))
  }

  @Test
  fun `when a load brings the shown memos while they are calculated then refreshing ends with the calculation`() {
    val shown = listOf(Memo(name = "memos/1", createTime = Instant.parse("2026-11-30T12:00:00Z")))
    val loading = MemosState(memos = shown, initialDataLoaded = true, memosRevision = 5, remoteLoadsInFlight = 1)
    val loaded = memosReducer(MemosAction.Loading.RemoteMemosLoaded(shown, emptyList()), loading).state
    val calculating = HabitsState(isInitialLoading = true, lastStartedPrewarm = inputs, lastSucceededPrewarmRevision = 4)
    val calculated = testHabitsReducer(HabitsAction.Cache.PrewarmSucceeded(inputs, emptyList()), calculating).state

    assertEquals(StatusLine(refreshing = true, calcFailed = false), status(memosState = loaded, habits = calculating))
    assertEquals(StatusLine(refreshing = false, calcFailed = false), status(memosState = loaded, habits = calculated))
  }

  @Test
  fun `when the server returned no memos and nothing is in flight then no refreshing`() {
    val state = MemosState(initialDataLoaded = true, lastRemoteRevision = 3)
    assertEquals(StatusLine(false, false), status(memosState = state, habits = HabitsState(lastSucceededPrewarmRevision = 0)))
  }

  @Test
  fun `when the prewarm of the response revision failed then only calc failed`() {
    val state = memos.copy(lastRemoteRevision = 5)
    val habits = HabitsState(lastSucceededPrewarmRevision = 4, lastFinishedPrewarm = failure)
    assertEquals(StatusLine(refreshing = false, calcFailed = true), status(memosState = state, habits = habits))
  }

  @Test
  fun `when rev 4 arrived then rev 5 edit failed to prewarm then only calc failed`() {
    val state = memos.copy(lastRemoteRevision = 4)
    val habits = HabitsState(lastSucceededPrewarmRevision = 3, lastFinishedPrewarm = failure)
    assertEquals(StatusLine(refreshing = false, calcFailed = true), status(memosState = state, habits = habits))
  }

  @Test
  fun `when the prewarm failed and a new load is in flight then both lines`() {
    val state = memos.copy(remoteLoadsInFlight = 1)
    assertEquals(
      StatusLine(refreshing = true, calcFailed = true),
      status(memosState = state, habits = HabitsState(lastFinishedPrewarm = failure)),
    )
  }

  @Test
  fun `when offline or demo with a load in flight then no refreshing`() {
    val state = memos.copy(remoteLoadsInFlight = 1)
    AppMode.entries.filter { it != AppMode.ONLINE }.forEach { mode ->
      val modeInputs = inputs.copy(appMode = mode)
      assertEquals(StatusLine(false, false), status(memosState = state, forInputs = modeInputs))
      val failed = HabitsState(lastFinishedPrewarm = PrewarmOutcome(modeInputs, failed = true))
      assertEquals(StatusLine(false, true), status(memosState = state, habits = failed, forInputs = modeInputs))
    }
  }

  @Test
  fun `when everything settled then no lines`() {
    val state = memos.copy(lastRemoteRevision = 5)
    val habits = HabitsState(lastSucceededPrewarmRevision = 5, lastFinishedPrewarm = success)
    assertEquals(StatusLine(false, false), status(memosState = state, habits = habits))
  }
}
