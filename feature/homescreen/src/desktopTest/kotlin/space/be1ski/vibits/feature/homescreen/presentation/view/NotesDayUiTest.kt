package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateActivityDataUseCase
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.activityRangeForAppState
import space.be1ski.vibits.feature.homescreen.presentation.noonMemo
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class NotesDayUiTest {
  private val today = LocalDate(2026, 11, 26)
  private val yesterday = LocalDate(2026, 11, 25)
  private val october10 = LocalDate(2026, 10, 10)
  private val timeZone = TimeZoneContext.System.currentTimeZone()
  private val inStats = hasAnyAncestor(hasTestTag(StatsTestTags.STATS_SCREEN))
  private val twoHabitsDoneToday =
    journal(
      lists = listOf(habitList(noon("2026-11-01"), "exercise" to "Exercise", "water" to "Water", id = "c1")),
      days = listOf(day("2026-11-26", "exercise", "water")),
    )
  private val twoNotesOfToday =
    journal(
      thoughts =
        listOf(
          thought("Morning walk notes", noon("2026-11-26"), id = "p1"),
          thought("Back to #habits/gym", noon("2026-11-26"), id = "p2"),
        ),
    )

  @Test
  fun `when habits are done and no note is written today then no memos today`() =
    inBothLayouts { wideLayout ->
      val lunch = thought("Lunch idea", noon("2026-11-25"), id = "p1")
      val feed = loadedFeed(twoHabitsDoneToday.copy(thoughts = listOf(lunch)), AppMode.OFFLINE)
      startNotes(feed, TimeRangeTab.WEEKS, today, wideLayout)

      onNode(hasText("1 memo") and inStats).assertExists()
      onNode(hasText("today", substring = true) and inStats).assertDoesNotExist()
    }

  @Test
  fun `when two notes are written today then the week of today shows them`() =
    inBothLayouts { wideLayout ->
      startNotes(loadedFeed(twoNotesOfToday, AppMode.OFFLINE), TimeRangeTab.WEEKS, today, wideLayout)

      onNode(hasText("2 memos today") and inStats).assertExists()
    }

  @Test
  fun `when two notes are written today then a month without today shows them too`() =
    inBothLayouts { wideLayout ->
      startNotes(loadedFeed(twoNotesOfToday, AppMode.OFFLINE), TimeRangeTab.MONTHS, october10, wideLayout)

      onNode(hasText("0 memos") and inStats).assertExists()
      onNode(hasText("2 memos today") and inStats).assertExists()
    }

  @Test
  fun `when a note of last month is edited today then it is not a note of today`() =
    inBothLayouts { wideLayout ->
      val writtenToday = noonMemo("memos/p1", "Morning walk notes", today, timeZone)
      val editedToday = noonMemo("memos/p2", "Lunch idea", october10, timeZone).copy(updateTime = writtenToday.createTime)
      startNotes(MemosState(memos = listOf(writtenToday, editedToday), initialDataLoaded = true), TimeRangeTab.WEEKS, today, wideLayout)

      onNode(hasText("1 memo today") and inStats).assertExists()
    }

  @Test
  fun `when a note mentions a habit tag then the week heatmap counts it`() =
    inBothLayouts { wideLayout ->
      startNotes(loadedFeed(twoNotesOfToday, AppMode.OFFLINE), TimeRangeTab.WEEKS, today, wideLayout)

      onNode(hasText("2") and inStats).assertExists()
    }

  @Test
  fun `when a note has no createTime then the feed shows its updateTime`() =
    inBothLayouts { wideLayout ->
      val written = noonMemo("memos/p1", "Morning walk notes", today, timeZone)
      startFeed(written.copy(createTime = null, updateTime = written.createTime), wideLayout)

      onNodeWithText("Nov 26, 2026 12:00").assertExists()
    }

  @Test
  fun `when an old daily memo was edited later then the feed shows when it was written`() =
    inBothLayouts { wideLayout ->
      val editedToday = noonMemo("memos/p1", "Lunch idea", today, timeZone).createTime
      startFeed(noonMemo("memos/d1", "#daily 2024-05-01\n\nGym", yesterday, timeZone).copy(updateTime = editedToday), wideLayout)

      onNodeWithText("Nov 25, 2026 12:00").assertExists()
    }

  private fun ComposeUiTest.startFeed(
    memo: Memo,
    wideLayout: Boolean,
  ) = startApp(
    AppState(appMode = AppMode.OFFLINE, selectedScreen = Screen.FEED, periodStartDate = today),
    MemosState(memos = listOf(memo), initialDataLoaded = true),
    wideLayout,
  )

  private fun ComposeUiTest.startNotes(
    feed: MemosState,
    tab: TimeRangeTab,
    periodStart: LocalDate,
    wideLayout: Boolean,
  ) = startApp(
    AppState(
      appMode = AppMode.OFFLINE,
      selectedScreen = Screen.STATS,
      postsTimeRangeTab = tab,
      periodStartDate = periodStart,
    ),
    feed,
    wideLayout,
  )

  private fun ComposeUiTest.startApp(
    appState: AppState,
    feed: MemosState,
    wideLayout: Boolean,
  ) {
    val range = activityRangeForAppState(appState, today)
    val activity =
      CalculateActivityDataUseCase(BuildActivityDataUseCase(BuildDayDataUseCase()))(feed.journal, today)(range, ActivityMode.POSTS)
    val habitsState = HabitsState(activityDataCache = mapOf(ActivityCacheKey(range, ActivityMode.POSTS, appState.appMode) to activity))
    val features = testFeatures(appState, feed, habitsState)
    setVibitsAppForTest(features, today = { today }, clock = { today }, wideLayout = wideLayout)
    waitForIdle()
  }
}
