package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.feature.habits.domain.dateIn
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateSuccessRateUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CountDailyPostsUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmOutcome
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.memos.presentation.state.WriteFailure
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PeriodStatusUiTest {
  private val today = LocalDate(2026, 11, 30)
  private val week = ActivityRange.Week(today)
  private val revision = 5
  private val habitRecords =
    journal(
      lists = listOf(habitList("2026-11-01T12:00:00Z", "exercise" to "Exercise", "water" to "Water", id = "c1")),
      days = listOf(day("2026-11-30", "exercise")),
    )
  private val postRecords =
    habitRecords.copy(
      thoughts =
        listOf(
          thought("Morning walk notes", "2026-11-30T12:00:00Z", id = "p1"),
          thought("Lunch idea", "2026-12-01T12:00:00Z", id = "p2"),
          thought("Evening reading", "2026-12-02T12:00:00Z", id = "p3"),
        ),
    )
  private val inPeriod = hasAnyAncestor(hasTestTag(StatsTestTags.STATS_SCREEN))
  private val loadFailure = ServerFailure(503, ServerFailure.Retry.LOAD)
  private val spinner = SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate)

  // region Habits

  @Test
  fun `when the period is loading then the header stays and only the indicator shows`() =
    inBothLayouts { wideLayout ->
      startApp(habitsApp(AppMode.DEMO), memos(AppMode.DEMO), loadingHabits(AppMode.DEMO), wideLayout)

      onNodeWithTag(AppShellTestTags.PERIOD_LABEL).assertExists()
      onNodeWithText("Weeks").assertExists()
      assertSpinnerIn(StatsTestTags.PERIOD_LOADING)
      onNodeWithText("Loading check-ins…").assertExists()
      onNode(hasTestTag(StatsTestTags.WEEK_MATRIX) and inPeriod).assertDoesNotExist()
      onNode(hasText("habits done", substring = true) and inPeriod).assertDoesNotExist()
      onNode(hasText("No habits configured yet.") and inPeriod).assertDoesNotExist()
      onNode(hasText("%", substring = true)).assertDoesNotExist()
      if (wideLayout) {
        onNode(hasText("1 of 2 habits done") and !inPeriod).assertExists()
        onNodeWithTag(AppShellTestTags.SIDEBAR_TRACK_TODAY).assertIsEnabled()
      } else {
        onNodeWithContentDescription("Track today").assertExists().assertIsEnabled()
      }
    }

  @Test
  fun `when the period is loading then the habit filter and open dialogs stay`() =
    withEnglishLocale {
      runWideUiTest {
        val appState = habitsApp(AppMode.DEMO).copy(selectedHabitTag = "exercise")
        val habitsState =
          loadingHabits(AppMode.DEMO).copy(
            singleToggleDay = todayDay(),
            singleToggleHabitTag = "exercise",
            singleToggleHabitLabel = "Exercise",
          )
        val features = startApp(appState, memos(AppMode.DEMO), habitsState, wideLayout = true)

        val appActions = (features.app as RecordingFeature).actions
        assertTrue(AppAction.UI.SetSelectedHabitTag(null) !in appActions, "recorded: $appActions")
        onNodeWithTag(StatsTestTags.SINGLE_TOGGLE_DIALOG).assertExists()
        onNodeWithText("Remove completion for \"Exercise\" on Nov 30, 2026?").assertExists()
      }
    }

  @Test
  fun `when the period is loading while refreshing then both show`() =
    inBothLayouts { wideLayout ->
      startApp(habitsApp(AppMode.ONLINE), memos(AppMode.ONLINE, remoteLoadsInFlight = 1), loadingHabits(AppMode.ONLINE), wideLayout)

      assertSpinnerIn(StatsTestTags.PERIOD_LOADING)
      assertSpinnerIn(AppShellTestTags.STATUS_REFRESHING)
      onNodeWithTag(StatsTestTags.WEEK_MATRIX).assertDoesNotExist()
    }

  @Test
  fun `when data is shown while refreshing then the data stays usable`() =
    inBothLayouts { wideLayout ->
      val features =
        startApp(habitsApp(AppMode.ONLINE), memos(AppMode.ONLINE, remoteLoadsInFlight = 1), cachedHabits(AppMode.ONLINE), wideLayout)

      onNodeWithTag(AppShellTestTags.STATUS_REFRESHING).assertExists()
      onNodeWithTag(StatsTestTags.WEEK_MATRIX).assertExists()
      if (!wideLayout) {
        onNode(hasText("1 of 2 habits done") and inPeriod).assertExists()
      }
      onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag(StatsTestTags.WEEK_MATRIX)))[0].performClick()
      waitForIdle()
      val habitsActions = (features.habits as RecordingFeature).actions
      assertTrue(
        habitsActions.any { it is HabitsAction.SingleToggle.RequestSingleHabitToggle },
        "recorded: $habitsActions",
      )
    }

  @Test
  fun `when the response is not prewarmed yet then refreshing stays after the request ended`() =
    inBothLayouts { wideLayout ->
      startApp(
        habitsApp(AppMode.ONLINE),
        memos(AppMode.ONLINE, lastRemoteRevision = 5),
        cachedHabits(AppMode.ONLINE).copy(lastSucceededPrewarmRevision = 4),
        wideLayout,
      )

      onNodeWithTag(AppShellTestTags.STATUS_REFRESHING).assertExists()
    }

  @Test
  fun `when nothing is refreshing then no refreshing line`() =
    inBothLayouts { wideLayout ->
      startApp(habitsApp(AppMode.OFFLINE), memos(AppMode.OFFLINE, remoteLoadsInFlight = 1), cachedHabits(AppMode.OFFLINE), wideLayout)

      onNodeWithTag(StatsTestTags.WEEK_MATRIX).assertExists()
      onNodeWithTag(AppShellTestTags.STATUS_REFRESHING).assertDoesNotExist()
    }

  @Test
  fun `when the calculation failed then neither indicator nor zeros show`() =
    inBothLayouts { wideLayout ->
      startApp(habitsApp(AppMode.DEMO), memos(AppMode.DEMO), failedHabits(AppMode.DEMO), wideLayout)

      onNodeWithTag(AppShellTestTags.STATUS_CALC_FAILED).assertExists()
      onNodeWithTag(StatsTestTags.PERIOD_LOADING).assertDoesNotExist()
      onNodeWithTag(StatsTestTags.WEEK_MATRIX).assertDoesNotExist()
      onNodeWithText("No habits configured yet.").assertDoesNotExist()
      if (!wideLayout) {
        onNode(hasText("habits done", substring = true)).assertDoesNotExist()
      }
      onNode(hasText("%", substring = true)).assertDoesNotExist()
    }

  @Test
  fun `when calc failed, a load is in flight and a write failed then all three lines show`() =
    inBothLayouts { wideLayout ->
      startApp(
        habitsApp(AppMode.ONLINE),
        memos(AppMode.ONLINE, remoteLoadsInFlight = 1).copy(writeFailure = WriteFailure.SAVE),
        failedHabits(AppMode.ONLINE),
        wideLayout,
      )

      onNodeWithText("Couldn't save the memo. Try again.").assertExists()
      onNodeWithTag(AppShellTestTags.STATUS_CALC_FAILED).assertExists()
      onNodeWithTag(AppShellTestTags.STATUS_REFRESHING).assertExists()
    }

  @Test
  fun `when a server load failed over earlier data then the localized failure, the last-data mark and Retry show`() =
    inBothLayouts { wideLayout ->
      val features =
        startApp(
          habitsApp(AppMode.ONLINE),
          memos(AppMode.ONLINE).copy(serverFailure = loadFailure),
          cachedHabits(AppMode.ONLINE),
          wideLayout,
        )

      onNodeWithText("Couldn't refresh data from the server (HTTP 503)").assertExists()
      onNodeWithText("Showing the last loaded data").assertExists()
      onNodeWithText("Retry").performClick()
      assertTrue(MemosAction.Loading.Retry in (features.memos as RecordingFeature).actions)
    }

  @Test
  fun `when a server load failed without a status then the generic failure shows`() =
    inBothLayouts { wideLayout ->
      val failure = ServerFailure(null, ServerFailure.Retry.LOAD)
      startApp(habitsApp(AppMode.ONLINE), memos(AppMode.ONLINE).copy(serverFailure = failure), cachedHabits(AppMode.ONLINE), wideLayout)

      onNodeWithText("Couldn't refresh data from the server").assertExists()
      onNode(hasText("HTTP", substring = true)).assertDoesNotExist()
    }

  @Test
  fun `when the retried request is in flight then Retry is disabled`() =
    inBothLayouts { wideLayout ->
      val memosState = memos(AppMode.ONLINE, remoteLoadsInFlight = 1).copy(serverFailure = loadFailure)
      startApp(habitsApp(AppMode.ONLINE), memosState, cachedHabits(AppMode.ONLINE), wideLayout)

      onNodeWithText("Retry").assertIsNotEnabled()
    }

  @Test
  fun `when a load returned no memos and the next load fails then the failure and the last-data mark show`() =
    inBothLayouts { wideLayout ->
      val emptyLoad = loadedFeed(journal(), AppMode.ONLINE).copy(memosRevision = revision)
      val features = startApp(habitsApp(AppMode.ONLINE), emptyLoad, HabitsState(), wideLayout)
      onNodeWithText("No habits configured yet.").assertExists()

      (features.memos as RecordingFeature).setState(emptyLoad.copy(serverFailure = loadFailure))
      waitForIdle()

      onNodeWithText("Couldn't refresh data from the server (HTTP 503)").assertExists()
      onNodeWithText("Showing the last loaded data").assertExists()
    }

  @Test
  fun `when the feed is open while refreshing then the line shows there too`() =
    inBothLayouts { wideLayout ->
      val appState = AppState(appMode = AppMode.ONLINE, selectedScreen = Screen.FEED, periodStartDate = today)
      startApp(appState, memos(AppMode.ONLINE, remoteLoadsInFlight = 1), HabitsState(), wideLayout)

      onNodeWithTag(AppShellTestTags.STATUS_REFRESHING).assertExists()
    }

  @Test
  fun `when memos are empty after load then the stale cache is not shown`() =
    inBothLayouts { wideLayout ->
      startApp(habitsApp(AppMode.DEMO), loadedFeed(journal(), AppMode.DEMO), cachedHabits(AppMode.DEMO), wideLayout)

      onNodeWithTag(StatsTestTags.WEEK_MATRIX).assertDoesNotExist()
      onNode(hasText("%", substring = true)).assertDoesNotExist()
      onNodeWithText("No habits configured yet.").assertExists()
    }

  @Test
  fun `when fresh memos lost the habits config then the matrix goes at once and the badge stays until the statistics are rebuilt`() =
    inBothLayouts { wideLayout ->
      startApp(habitsApp(AppMode.DEMO), memos(AppMode.DEMO, habitRecords.copy(lists = emptyList())), cachedHabits(AppMode.DEMO), wideLayout)

      onNodeWithTag(StatsTestTags.WEEK_MATRIX).assertDoesNotExist()
      onNodeWithText("No habits configured yet.").assertExists()
      onNodeWithTag(StatsTestTags.SUMMARY_MAP).assertExists()
      onNodeWithText("50%").assertExists()
    }

  @Test
  fun `when only the list of tomorrow has no habits then the badge shows`() =
    inBothLayouts { wideLayout ->
      val records = habitRecords.copy(lists = habitRecords.lists + habitList("2026-12-01T12:00:00Z", id = "c2"))
      val habitsState = HabitsState(activityDataCache = mapOf(cache(records, ActivityMode.HABITS, AppMode.DEMO)))
      startApp(habitsApp(AppMode.DEMO), memos(AppMode.DEMO, records), habitsState, wideLayout)

      onNodeWithText("50%").assertExists()
    }

  @Test
  fun `when the cached config has no habits then no badge shows`() =
    inBothLayouts { wideLayout ->
      val records = habitRecords.copy(lists = habitRecords.lists + habitList("2026-11-20T12:00:00Z", id = "c2"))
      val habitsState = HabitsState(activityDataCache = mapOf(cache(records, ActivityMode.HABITS, AppMode.DEMO)))
      startApp(habitsApp(AppMode.DEMO), memos(AppMode.DEMO, records), habitsState, wideLayout)

      onNodeWithText("No habits configured yet.").assertExists()
      onNode(hasText("%", substring = true)).assertDoesNotExist()
    }

  // endregion

  // region Posts

  @Test
  fun `when posts are loading then the posts loading text shows`() =
    inBothLayouts { wideLayout ->
      val features = startApp(postsApp(), memos(AppMode.DEMO, postRecords), loadingHabits(AppMode.DEMO), wideLayout)

      onNodeWithTag(StatsTestTags.PERIOD_LOADING).assertExists()
      onNodeWithText("Loading your data").assertExists()
      onNodeWithText("Loading check-ins…").assertDoesNotExist()
      onNode(hasText("Night") and inPeriod).assertDoesNotExist()
      onNode(hasText("1 memo today") and inPeriod).assertDoesNotExist()
      onNode(hasText("Show memos") and inPeriod).assertDoesNotExist()

      val statistics = mapOf(cache(postRecords, ActivityMode.POSTS, AppMode.DEMO))
      (features.habits as RecordingFeature).setState(HabitsState(activityDataCache = statistics))
      waitForIdle()

      onNode(hasText("1 memo today") and inPeriod).assertExists()
    }

  @Test
  fun `when posts calculation failed then the heatmap and list are gone`() =
    inBothLayouts { wideLayout ->
      startApp(postsApp(), memos(AppMode.DEMO, postRecords), failedHabits(AppMode.DEMO), wideLayout)

      onNodeWithTag(StatsTestTags.PERIOD_LOADING).assertDoesNotExist()
      onNodeWithText("Night").assertDoesNotExist()
      onNodeWithText("Show memos").assertDoesNotExist()
      onNode(hasText("%", substring = true)).assertDoesNotExist()
    }

  @Test
  fun `when posts data is shown then the heatmap and list stay`() =
    inBothLayouts { wideLayout ->
      val habitsState = HabitsState(activityDataCache = mapOf(cache(postRecords, ActivityMode.POSTS, AppMode.DEMO)))
      startApp(postsApp(), memos(AppMode.DEMO, postRecords), habitsState, wideLayout)

      onNode(hasText("Night") and inPeriod).assertExists()
      onNode(hasText("Show memos") and inPeriod).assertExists()
    }

  @Test
  fun `when posts are counted in Russian then the noun agrees with the number`() =
    withLocale("ru") {
      mapOf(1 to "1 воспоминание", 2 to "2 воспоминания", 5 to "5 воспоминаний").forEach { (count, text) ->
        runCompactUiTest {
          val posts = journal(thoughts = List(count) { thought("Прогулка", "${today}T12:00:00Z", id = "p$it") })
          val habitsState = HabitsState(activityDataCache = mapOf(cache(posts, ActivityMode.POSTS, AppMode.DEMO)))
          startApp(postsApp(), memos(AppMode.DEMO, posts), habitsState, wideLayout = false)

          onNode(hasText(text) and inPeriod).assertExists()
        }
      }
    }

  // endregion

  // region Helpers

  private fun ComposeUiTest.assertSpinnerIn(tag: String) {
    onNode(spinner and hasAnyAncestor(hasTestTag(tag))).assertExists()
  }

  private fun ComposeUiTest.startApp(
    appState: AppState,
    memosState: MemosState,
    habitsState: HabitsState,
    wideLayout: Boolean,
  ): AppFeatures {
    val features = testFeatures(appState, memosState, habitsState)
    setVibitsAppForTest(features, today = { today }, clock = { today }, wideLayout = wideLayout)
    waitForIdle()
    return features
  }

  private fun habitsApp(appMode: AppMode) =
    AppState(
      appMode = appMode,
      selectedScreen = Screen.HABITS,
      habitsTimeRangeTab = TimeRangeTab.WEEKS,
      periodStartDate = today,
    )

  private fun postsApp() =
    AppState(
      appMode = AppMode.DEMO,
      selectedScreen = Screen.STATS,
      postsTimeRangeTab = TimeRangeTab.WEEKS,
      periodStartDate = today,
    )

  private fun memos(
    appMode: AppMode,
    records: Journal = habitRecords,
    remoteLoadsInFlight: Int = 0,
    lastRemoteRevision: Int = 0,
  ) = loadedFeed(records, appMode).copy(
    memosRevision = revision,
    remoteLoadsInFlight = remoteLoadsInFlight,
    lastRemoteRevision = lastRemoteRevision,
  )

  private fun inputs(appMode: AppMode) = PrewarmInputs(revision, appMode, today)

  private fun loadingHabits(appMode: AppMode) = HabitsState(isInitialLoading = true, lastStartedPrewarm = inputs(appMode))

  private fun failedHabits(appMode: AppMode) =
    HabitsState(lastStartedPrewarm = inputs(appMode), lastFinishedPrewarm = PrewarmOutcome(inputs(appMode), failed = true))

  private fun cachedHabits(appMode: AppMode) = HabitsState(activityDataCache = mapOf(cache(habitRecords, ActivityMode.HABITS, appMode)))

  private fun todayDay() =
    ContributionDay(
      date = today,
      count = 1,
      totalHabits = 2,
      completionRatio = 0.5f,
      habitStatuses =
        listOf(
          HabitStatus(tag = "exercise", label = "Exercise", done = true),
          HabitStatus(tag = "water", label = "Water", done = false),
        ),
      day = null,
      inRange = true,
    )

  private fun cache(
    journal: Journal,
    mode: ActivityMode,
    appMode: AppMode,
  ): Pair<ActivityCacheKey, CachedActivity> {
    val weekData =
      BuildActivityDataUseCase(BuildDayDataUseCase()).buildWeekData(
        lists = journal.lists,
        timeZone = TimeZone.UTC,
        days = journal.days.associateBy { it.date },
        counts = CountDailyPostsUseCase(journal, TimeZone.UTC),
        range = week,
        mode = mode,
        today = today,
      )
    val successRate =
      if (mode == ActivityMode.HABITS) {
        CalculateSuccessRateUseCase(
          weekData,
          week,
          today,
          journal.lists
            .firstOrNull()
            ?.since
            ?.dateIn(TimeZone.UTC),
        )
      } else {
        null
      }
    return ActivityCacheKey(week, mode, appMode) to CachedActivity(weekData, journal.lists, successRate)
  }

  // endregion
}
