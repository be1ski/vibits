package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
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
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.Test
import kotlin.test.assertEquals

class PeriodStatusTest {
  private val today = LocalDate(2026, 11, 30)
  private val inputs = PrewarmInputs(5, AppMode.ONLINE, today)
  private val key = ActivityCacheKey(ActivityRange.Week(today), ActivityMode.HABITS, AppMode.ONLINE)
  private val cached = CachedActivity(ActivitySummary(emptyList(), 0, 0), emptyList(), null)
  private val records = journal(thoughts = listOf(thought("", "2026-11-30T12:00:00Z", id = "1")))
  private val readView = unreadView.copy(journal = records, owner = "alice", state = SyncState.Idle, loaded = true)
  private val feed = FeedState(view = readView)
  private val runningFeed = FeedState(view = readView.copy(state = SyncState.Running))
  private val emptyFeed = FeedState(view = readView.copy(journal = emptyJournal))
  private val success = PrewarmOutcome(inputs, failed = false)
  private val failure = PrewarmOutcome(inputs, failed = true)

  private fun content(
    feedState: FeedState = feed,
    habits: HabitsState = HabitsState(),
    forInputs: PrewarmInputs = inputs,
    forKey: ActivityCacheKey = key,
  ) = resolvePeriodContent(forKey, feedState, habits, forInputs)

  private fun status(
    feedState: FeedState = feed,
    habits: HabitsState = HabitsState(),
    forInputs: PrewarmInputs = inputs,
  ) = resolveStatusLine(feedState, habits, forInputs)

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
    val other = PrewarmOutcome(inputs.copy(journalRevision = 4), failed = false)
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
  fun `when the journal is empty after loading then empty even with a stale cache`() {
    val habits = HabitsState(activityDataCache = mapOf(key to cached))
    assertEquals(PeriodContent.EMPTY, content(feedState = emptyFeed, habits = habits))
  }

  @Test
  fun `when the journal is empty before the first load then loading`() {
    assertEquals(PeriodContent.LOADING, content(feedState = FeedState()))
  }

  @Test
  fun `when an online load is in flight then refreshing`() {
    assertEquals(StatusLine(refreshing = true, calcFailed = false), status(feedState = runningFeed))
    val settled = HabitsState(lastFinishedPrewarm = success, lastSucceededPrewarmRevision = 5)
    assertEquals(PeriodContent.EMPTY, content(feedState = runningFeed, habits = settled))
    assertEquals(StatusLine(refreshing = true, calcFailed = false), status(feedState = runningFeed, habits = settled))
  }

  @Test
  fun `when the response revision is not prewarmed yet then refreshing`() {
    val state = feed.copy(lastReadRevision = 5)
    val habits = HabitsState(lastSucceededPrewarmRevision = 4)
    assertEquals(StatusLine(refreshing = true, calcFailed = false), status(feedState = state, habits = habits))
  }

  @Test
  fun `when a load brings the shown journal while it is calculated then refreshing ends with the calculation`() {
    val loading = runningFeed.copy(journalRevision = 5)
    val loaded = loading.copy(view = readView, lastReadRevision = 5)
    val calculating = HabitsState(isInitialLoading = true, lastStartedPrewarm = inputs, lastSucceededPrewarmRevision = 4)
    val calculated = testHabitsReducer(HabitsAction.Cache.PrewarmSucceeded(inputs, emptyList()), calculating).state

    assertEquals(StatusLine(refreshing = true, calcFailed = false), status(feedState = loaded, habits = calculating))
    assertEquals(StatusLine(refreshing = false, calcFailed = false), status(feedState = loaded, habits = calculated))
  }

  @Test
  fun `when the server returned an empty journal and nothing is in flight then no refreshing`() {
    val state = emptyFeed.copy(lastReadRevision = 3)
    assertEquals(StatusLine(false, false), status(feedState = state, habits = HabitsState(lastSucceededPrewarmRevision = 0)))
  }

  @Test
  fun `when the prewarm of the response revision failed then only calc failed`() {
    val state = feed.copy(lastReadRevision = 5)
    val habits = HabitsState(lastSucceededPrewarmRevision = 4, lastFinishedPrewarm = failure)
    assertEquals(StatusLine(refreshing = false, calcFailed = true), status(feedState = state, habits = habits))
  }

  @Test
  fun `when rev 4 arrived then rev 5 edit failed to prewarm then only calc failed`() {
    val state = feed.copy(lastReadRevision = 4)
    val habits = HabitsState(lastSucceededPrewarmRevision = 3, lastFinishedPrewarm = failure)
    assertEquals(StatusLine(refreshing = false, calcFailed = true), status(feedState = state, habits = habits))
  }

  @Test
  fun `when the prewarm failed and a new load is in flight then both lines`() {
    val state = runningFeed
    assertEquals(
      StatusLine(refreshing = true, calcFailed = true),
      status(feedState = state, habits = HabitsState(lastFinishedPrewarm = failure)),
    )
  }

  @Test
  fun `when offline or demo with a load in flight then no refreshing`() {
    val state = runningFeed
    AppMode.entries.filter { it != AppMode.ONLINE }.forEach { mode ->
      val modeInputs = inputs.copy(appMode = mode)
      assertEquals(StatusLine(false, false), status(feedState = state, forInputs = modeInputs))
      val failed = HabitsState(lastFinishedPrewarm = PrewarmOutcome(modeInputs, failed = true))
      assertEquals(StatusLine(false, true), status(feedState = state, habits = failed, forInputs = modeInputs))
    }
  }

  @Test
  fun `when everything settled then no lines`() {
    val state = feed.copy(lastReadRevision = 5)
    val habits = HabitsState(lastSucceededPrewarmRevision = 5, lastFinishedPrewarm = success)
    assertEquals(StatusLine(false, false), status(feedState = state, habits = habits))
  }
}
