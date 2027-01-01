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
import space.be1ski.vibits.feature.habits.domain.journalOf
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
    listOf(
      noonMemo(
        "memos/c1",
        "#habits/config\n\nExercise | #habits/exercise | #4CAF50\nWater | #habits/water | #2196F3",
        LocalDate(2026, 11, 1),
        timeZone,
      ),
      noonMemo("memos/d26", "#habits/daily 2026-11-26\n\n#habits/exercise\n#habits/water", today, timeZone),
    )
  private val twoNotesOfToday =
    listOf(
      noonMemo("memos/p1", "Morning walk notes", today, timeZone),
      noonMemo("memos/p2", "Back to #habits/gym", today, timeZone),
    )

  @Test
  fun `when habits are done and no note is written today then no memos today`() =
    inBothLayouts { wideLayout ->
      startNotes(twoHabitsDoneToday + noonMemo("memos/p1", "Lunch idea", yesterday, timeZone), TimeRangeTab.WEEKS, today, wideLayout)

      onNode(hasText("1 memo") and inStats).assertExists()
      onNode(hasText("today", substring = true) and inStats).assertDoesNotExist()
    }

  @Test
  fun `when two notes are written today then the week of today shows them`() =
    inBothLayouts { wideLayout ->
      startNotes(twoNotesOfToday, TimeRangeTab.WEEKS, today, wideLayout)

      onNode(hasText("2 memos today") and inStats).assertExists()
    }

  @Test
  fun `when two notes are written today then a month without today shows them too`() =
    inBothLayouts { wideLayout ->
      startNotes(twoNotesOfToday, TimeRangeTab.MONTHS, october10, wideLayout)

      onNode(hasText("0 memos") and inStats).assertExists()
      onNode(hasText("2 memos today") and inStats).assertExists()
    }

  @Test
  fun `when a note of last month is edited today then it is not a note of today`() =
    inBothLayouts { wideLayout ->
      val writtenToday = noonMemo("memos/p1", "Morning walk notes", today, timeZone)
      val editedToday = noonMemo("memos/p2", "Lunch idea", october10, timeZone).copy(updateTime = writtenToday.createTime)
      startNotes(listOf(writtenToday, editedToday), TimeRangeTab.WEEKS, today, wideLayout)

      onNode(hasText("1 memo today") and inStats).assertExists()
    }

  @Test
  fun `when a note mentions a habit tag then the week heatmap counts it`() =
    inBothLayouts { wideLayout ->
      startNotes(twoNotesOfToday, TimeRangeTab.WEEKS, today, wideLayout)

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
  ) = startApp(AppState(appMode = AppMode.OFFLINE, selectedScreen = Screen.FEED, periodStartDate = today), listOf(memo), wideLayout)

  private fun ComposeUiTest.startNotes(
    memos: List<Memo>,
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
    memos,
    wideLayout,
  )

  private fun ComposeUiTest.startApp(
    appState: AppState,
    memos: List<Memo>,
    wideLayout: Boolean,
  ) {
    val range = activityRangeForAppState(appState, today)
    val activity =
      CalculateActivityDataUseCase(BuildActivityDataUseCase(BuildDayDataUseCase()))(journalOf(memos), today)(range, ActivityMode.POSTS)
    val habitsState = HabitsState(activityDataCache = mapOf(ActivityCacheKey(range, ActivityMode.POSTS, appState.appMode) to activity))
    val features = testFeatures(appState, MemosState(memos = memos, initialDataLoaded = true), habitsState)
    setVibitsAppForTest(features, today = { today }, clock = { today }, wideLayout = wideLayout)
    waitForIdle()
  }
}
