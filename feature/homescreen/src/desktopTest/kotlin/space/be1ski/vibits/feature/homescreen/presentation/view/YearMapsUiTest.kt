package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.utils.date.DAYS_IN_WEEK
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateActivityDataUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.reducer.habitsReducer
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.habits.presentation.view.components.ContributionGridTestTags
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.homescreen.presentation.activityRangeForAppState
import space.be1ski.vibits.feature.homescreen.presentation.noonMemo
import space.be1ski.vibits.feature.homescreen.presentation.reducer.appReducer
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class YearMapsUiTest {
  private val today = LocalDate(2026, 11, 29)
  private val timeZone = TimeZoneContext.System.currentTimeZone()
  private val habitMemos =
    listOf(
      noonMemo(
        "memos/c1",
        "#habits/config\n\nExercise | #habits/exercise | #4CAF50\nWater | #habits/water | #2196F3",
        LocalDate(2025, 12, 1),
        timeZone,
      ),
      noonMemo("memos/d20", "#habits/daily 2026-11-20\n\n#habits/exercise", LocalDate(2026, 11, 20), timeZone),
    )
  private val sixHabits = (1..6).map { FixtureHabit("h$it", "#habits/h$it") }
  private val h1 = sixHabits[0]
  private val h2 = sixHabits[1]
  private val h5 = sixHabits[4]
  private val h6 = sixHabits[5]
  private val postMemo = noonMemo("memos/p1", "Morning walk notes", LocalDate(2026, 11, 20), timeZone)
  private val june10 = LocalDate(2026, 6, 10)
  private val june11 = LocalDate(2026, 6, 11)
  private val weekOfJune10 = LocalDate(2026, 6, 8)
  private val firstWeekOfYear = LocalDate(2025, 12, 29)
  private val inStats = hasAnyAncestor(hasTestTag(StatsTestTags.STATS_SCREEN))
  private val inSummary = hasAnyAncestor(hasTestTag(StatsTestTags.SUMMARY_MAP))
  private val summaryTitle = hasText("Summary") and inStats
  private val anyHabitMap =
    SemanticsMatcher("is a habit map") { node ->
      node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("stats_habit_map_") == true
    }

  @Test
  fun `when compact years with habits then summary title precedes maps with dots`() = assertSummaryThenMaps(TimeRangeTab.YEARS)

  @Test
  fun `when compact quarters with habits then summary title precedes maps with dots`() = assertSummaryThenMaps(TimeRangeTab.QUARTERS)

  @Test
  fun `when compact months with habits then summary title precedes maps with dots`() = assertSummaryThenMaps(TimeRangeTab.MONTHS)

  @Test
  fun `when compact years without habits then no summary title`() =
    withEnglishLocale {
      runCompactUiTest {
        startApp(TimeRangeTab.YEARS, listOf(postMemo))

        onNodeWithTag(StatsTestTags.SUMMARY_MAP).assertExists()
        onNode(summaryTitle).assertDoesNotExist()
        onNode(anyHabitMap).assertDoesNotExist()
      }
    }

  @Test
  fun `when wide years with 2 habits then no picker and summary precedes maps in config order`() = assertWideYearMaps(sixHabits.take(2))

  @Test
  fun `when wide years with 6 habits then no picker and summary precedes maps in config order`() = assertWideYearMaps(sixHabits)

  @Test
  fun `when the year's last config drops a habit then that habit gets no map`() =
    withEnglishLocale {
      runWideUiTest {
        val kept = sixHabits.take(2)
        val dropped = sixHabits[2]
        val configs =
          listOf(
            configMemo("memos/c1", kept + dropped, LocalDate(2026, 1, 5)),
            configMemo("memos/c2", kept, LocalDate(2026, 6, 1)),
          )
        startWideYears(loadedMemos(configs))

        assertMapsInOrder(kept)
        onNodeWithTag(StatsTestTags.habitMap(dropped.tag)).assertDoesNotExist()
      }
    }

  @Test
  fun `when the last map's day is clicked after scrolling then its tooltip shows only that habit`() =
    withEnglishLocale {
      runWideUiTest {
        val features = startWideYears(loadedMemos(yearMemos(sixHabits)))

        onNodeWithTag(StatsTestTags.habitMap(h6.tag)).performScrollTo()
        clickDay(StatsTestTags.habitMap(h6.tag), weekOfJune10, WEDNESDAY)
        applySelectDay(features, june10, "habit:${h6.tag}")

        onNodeWithText("Jun 10, 2026: 1/1 habits").assertExists()
        onNodeWithText("✓ h6").assertExists()
        onNodeWithText("• h5").assertDoesNotExist()
        onNodeWithText("✓ h5").assertDoesNotExist()
        onNodeWithText("Edit day").assertDoesNotExist()
        onNodeWithText("Create day").assertDoesNotExist()

        clickCell(StatsTestTags.habitMap(h6.tag), weekOfJune10, THURSDAY)
        applySelectDay(features, june11, "habit:${h6.tag}")
        onNodeWithText("Jun 11, 2026: 0/1 habits").assertExists()
        onNodeWithText("Create day").assertDoesNotExist()
      }
    }

  @Test
  fun `when the summary day is clicked then edit or create is offered`() =
    withEnglishLocale {
      runWideUiTest {
        val features = startWideYears(loadedMemos(yearMemos(sixHabits)))

        // Thursday first: a tooltip opens under its cell and would cover the day below it.
        clickDay(StatsTestTags.SUMMARY_MAP, weekOfJune10, THURSDAY)
        applySelectDay(features, june11, "main")
        onNodeWithText("Create day").assertExists()

        clickDay(StatsTestTags.SUMMARY_MAP, weekOfJune10, WEDNESDAY)
        applySelectDay(features, june10, "main")
        onNodeWithText("Edit day").assertExists()
      }
    }

  @Test
  fun `when the same date is selected in another map then the previous tooltip closes`() =
    withEnglishLocale {
      runWideUiTest {
        val features = startWideYears(loadedMemos(yearMemos(sixHabits)))
        onNodeWithTag(StatsTestTags.habitMap(h6.tag)).performScrollTo()

        clickDay(StatsTestTags.habitMap(h5.tag), weekOfJune10, WEDNESDAY)
        applySelectDay(features, june10, "habit:${h5.tag}")
        onNodeWithText("• h5").assertExists()

        // A pointer click outside the open Popup would dismiss it on its own; only the selection change may close it.
        clickCell(StatsTestTags.habitMap(h6.tag), weekOfJune10, WEDNESDAY)
        applySelectDay(features, june10, "habit:${h6.tag}")
        onNodeWithText("• h5").assertDoesNotExist()
        onNodeWithText("✓ h6").assertExists()
      }
    }

  @Test
  fun `when wide years are empty then the setup prompt shows without maps`() =
    withEnglishLocale {
      runWideUiTest {
        startWideYears(MemosState(initialDataLoaded = true))

        onNode(hasText("No habits configured yet.") and inStats).assertExists()
        onNode(hasText("Configure habits") and inStats).assertExists()
        assertNoMaps()
        onNode(hasTestTag(ContributionGridTestTags.week(firstWeekOfYear)) and inSummary).assertDoesNotExist()
      }
    }

  @Test
  fun `when wide years have data without habits then the hint shows without maps`() =
    withEnglishLocale {
      runWideUiTest {
        startWideYears(loadedMemos(listOf(postMemo)))

        assertDataWithoutHabits()
      }
    }

  @Test
  fun `when wide years with habits refresh then the status line sits above usable maps`() =
    withEnglishLocale {
      runWideUiTest {
        val features = startWideYears(loadedMemos(yearMemos(sixHabits), remoteLoadsInFlight = 1))

        assertAbove(AppShellTestTags.STATUS_REFRESHING, StatsTestTags.SUMMARY_MAP)
        assertMapsInOrder(sixHabits)
        onNodeWithTag(StatsTestTags.habitMap(h1.tag)).performScrollTo()
        clickDay(StatsTestTags.habitMap(h1.tag), weekOfJune10, WEDNESDAY)
        applySelectDay(features, june10, "habit:${h1.tag}")
        onNodeWithText("• h1").assertExists()
      }
    }

  @Test
  fun `when wide years without habits refresh then the status line sits above the summary`() =
    withEnglishLocale {
      runWideUiTest {
        startWideYears(loadedMemos(listOf(postMemo), remoteLoadsInFlight = 1))

        assertAbove(AppShellTestTags.STATUS_REFRESHING, StatsTestTags.SUMMARY_MAP)
        assertDataWithoutHabits()
      }
    }

  @Test
  fun `when wide months with a selected habit then chips filter and survive a trip to years`() =
    withEnglishLocale {
      runWideUiTest {
        val features = startApp(habitsApp(TimeRangeTab.MONTHS, AppMode.ONLINE), loadedMemos(yearMemos(sixHabits)), wideLayout = true)
        val chip = onNode(hasText(h2.name) and hasAnyAncestor(hasTestTag(StatsTestTags.HABIT_PICKER)))

        onNodeWithTag(StatsTestTags.HABIT_PICKER).assertExists()
        chip.performClick()
        applyAppAction(features, AppAction.UI.SetSelectedHabitTag(h2.tag))
        chip.assertIsSelected()
        assertOnlySelectedHabitChart()

        onNodeWithText("Years").performClick()
        applyAppAction(features, AppAction.TimeRange.ChangeHabitsTab(TimeRangeTab.MONTHS, TimeRangeTab.YEARS))
        onNodeWithTag(StatsTestTags.HABIT_PICKER).assertDoesNotExist()
        onNode(summaryTitle).assertExists()
        sixHabits.forEach { onNodeWithTag(StatsTestTags.habitMap(it.tag)).assertExists() }
        onNodeWithTag(StatsTestTags.SELECTED_HABIT_CHART).assertDoesNotExist()
        assertEquals(h2.tag, features.app.state.value.selectedHabitTag)

        onNodeWithText("Months").performClick()
        applyAppAction(features, AppAction.TimeRange.ChangeHabitsTab(TimeRangeTab.YEARS, TimeRangeTab.MONTHS))
        onNodeWithTag(StatsTestTags.HABIT_PICKER).assertExists()
        chip.assertIsSelected()
        assertOnlySelectedHabitChart()
        val appActions = (features.app as RecordingFeature).actions
        assertTrue(AppAction.UI.SetSelectedHabitTag(null) !in appActions, "recorded: $appActions")
      }
    }

  @Test
  fun `when posts years then only month labels change`() =
    withEnglishLocale {
      runWideUiTest {
        val postsYears =
          AppState(
            appMode = AppMode.ONLINE,
            selectedScreen = Screen.STATS,
            postsTimeRangeTab = TimeRangeTab.YEARS,
            periodStartDate = today,
          )
        startApp(postsYears, loadedMemos(yearMemos(sixHabits) + postMemo), wideLayout = true)

        onNode(hasTestTag(ContributionGridTestTags.week(firstWeekOfYear)) and inSummary).assertExists()
        onNode(hasTestTag(ContributionGridTestTags.label(0)) and inSummary).assertTextEquals("Jan")
        assertNoMaps()
      }
    }

  private fun assertWideYearMaps(habits: List<FixtureHabit>) =
    withEnglishLocale {
      runWideUiTest {
        startWideYears(loadedMemos(yearMemos(habits)))

        assertMapsInOrder(habits)
      }
    }

  private fun assertSummaryThenMaps(tab: TimeRangeTab) =
    withEnglishLocale {
      runCompactUiTest {
        startApp(tab, habitMemos)

        val summary = onNodeWithTag(StatsTestTags.SUMMARY_MAP).getUnclippedBoundsInRoot()
        val title = onNode(summaryTitle).getUnclippedBoundsInRoot()
        assertTrue(title.top < summary.top, "title at ${title.top} is not above the summary at ${summary.top}")

        val exercise = onNodeWithTag(StatsTestTags.habitMap(EXERCISE)).getUnclippedBoundsInRoot()
        val water = onNodeWithTag(StatsTestTags.habitMap(WATER)).getUnclippedBoundsInRoot()
        assertTrue(exercise.top >= summary.bottom, "Exercise map at ${exercise.top} is not below the summary at ${summary.bottom}")
        assertTrue(exercise.top < water.top, "maps are not in config order: Exercise ${exercise.top}, Water ${water.top}")

        assertHeader(EXERCISE, "Exercise")
        assertHeader(WATER, "Water")
      }
    }

  private fun ComposeUiTest.assertMapsInOrder(habits: List<FixtureHabit>) {
    onNodeWithTag(StatsTestTags.HABIT_PICKER).assertDoesNotExist()
    onAllNodes(anyHabitMap).assertCountEquals(habits.size)
    val nodes =
      listOf(onNode(summaryTitle), onNodeWithTag(StatsTestTags.SUMMARY_MAP)) +
        habits.map { onNodeWithTag(StatsTestTags.habitMap(it.tag)) }
    val tops = nodes.map { it.getUnclippedBoundsInRoot().top }
    assertTrue(tops.zipWithNext().all { (above, below) -> above < below }, "Summary, summary map and maps out of order: $tops")
    habits.forEach { assertHeader(it.tag, it.name) }
  }

  private fun ComposeUiTest.assertOnlySelectedHabitChart() {
    onNodeWithTag(StatsTestTags.SELECTED_HABIT_CHART).assertExists()
    onNodeWithTag(StatsTestTags.SUMMARY_MAP).assertDoesNotExist()
    onNode(anyHabitMap).assertDoesNotExist()
  }

  private fun ComposeUiTest.assertDataWithoutHabits() {
    onNode(hasText("No habits configured yet.") and inStats).assertExists()
    onNode(hasText("Add a habits config memo to start tracking.") and inStats).assertExists()
    assertNoMaps()
    onNode(hasTestTag(ContributionGridTestTags.week(firstWeekOfYear)) and inSummary).assertExists()
  }

  private fun ComposeUiTest.assertNoMaps() {
    onNodeWithTag(StatsTestTags.HABIT_PICKER).assertDoesNotExist()
    onNode(summaryTitle).assertDoesNotExist()
    onNode(anyHabitMap).assertDoesNotExist()
  }

  private fun ComposeUiTest.assertAbove(
    upperTag: String,
    lowerTag: String,
  ) {
    val upper = onNodeWithTag(upperTag).getUnclippedBoundsInRoot().top
    val lower = onNodeWithTag(lowerTag).getUnclippedBoundsInRoot().top
    assertTrue(upper < lower, "$upperTag at $upper is not above $lowerTag at $lower")
  }

  private fun ComposeUiTest.assertHeader(
    tag: String,
    name: String,
  ) {
    val inMap = hasAnyAncestor(hasTestTag(StatsTestTags.habitMap(tag)))
    val dot = onNode(hasTestTag(StatsTestTags.habitDot(tag)) and inMap).getUnclippedBoundsInRoot()
    val label = onNode(hasText(name) and inMap).getUnclippedBoundsInRoot()
    assertTrue(dot.right <= label.left, "$tag dot ends at ${dot.right}, after its name starts at ${label.left}")
    val onePx = with(density) { 1f.toDp() }
    val dotCenter = (dot.top + dot.bottom) / 2
    val labelCenter = (label.top + label.bottom) / 2
    assertEquals(labelCenter.value, dotCenter.value, onePx.value, "$tag dot is not centred on its name")
  }

  private fun ComposeUiTest.clickDay(
    gridTag: String,
    weekStart: LocalDate,
    row: Int,
  ) {
    onNode(hasTestTag(ContributionGridTestTags.week(weekStart)) and hasAnyAncestor(hasTestTag(gridTag))).performTouchInput {
      val cellSize = width.toFloat()
      val gap = (height - DAYS_IN_WEEK * cellSize) / (DAYS_IN_WEEK - 1)
      click(Offset(centerX, row * (cellSize + gap) + cellSize / 2))
    }
    // No waitForIdle here: the grid drops its tooltip on the next frame unless applySelectDay has run.
  }

  private fun ComposeUiTest.clickCell(
    gridTag: String,
    weekStart: LocalDate,
    row: Int,
  ) {
    val inWeek = hasAnyAncestor(hasTestTag(ContributionGridTestTags.week(weekStart))) and hasAnyAncestor(hasTestTag(gridTag))
    onAllNodes(hasClickAction() and inWeek)[row].performSemanticsAction(SemanticsActions.OnClick)
  }

  private fun ComposeUiTest.applySelectDay(
    features: AppFeatures,
    date: LocalDate,
    selectionId: String,
  ) {
    val habits = features.habits as RecordingFeature
    val action = assertNotNull(habits.actions.filterIsInstance<HabitsAction.Selection.SelectDay>().lastOrNull(), "no SelectDay")
    assertEquals(date to selectionId, action.day.date to action.selectionId, "recorded: ${habits.actions}")
    habits.setState(habitsReducer(action, habits.state.value).state)
    waitForIdle()
  }

  private fun ComposeUiTest.applyAppAction(
    features: AppFeatures,
    expected: AppAction,
  ) {
    waitForIdle()
    val app = features.app as RecordingFeature
    assertEquals(expected, app.actions.lastOrNull(), "recorded: ${app.actions}")
    app.setState(appReducer(expected, app.state.value).state)
    val habits = features.habits as RecordingFeature
    val habitsState = habits.state.value
    val cache = cacheFor(app.state.value, features.memos.state.value.memos)
    habits.setState(habitsState.copy(activityDataCache = habitsState.activityDataCache + cache))
    waitForIdle()
  }

  private fun ComposeUiTest.startWideYears(memosState: MemosState): AppFeatures =
    startApp(habitsApp(TimeRangeTab.YEARS, AppMode.ONLINE), memosState, wideLayout = true)

  private fun ComposeUiTest.startApp(
    tab: TimeRangeTab,
    memos: List<Memo>,
  ) {
    startApp(habitsApp(tab, AppMode.OFFLINE), loadedMemos(memos), wideLayout = false)
  }

  private fun ComposeUiTest.startApp(
    appState: AppState,
    memosState: MemosState,
    wideLayout: Boolean,
  ): AppFeatures {
    val habitsState = HabitsState(activityDataCache = mapOf(cacheFor(appState, memosState.memos)))
    val features = testFeatures(appState = appState, memosState = memosState, habitsState = habitsState)
    setVibitsAppForTest(features, today = { today }, clock = { today }, wideLayout = wideLayout)
    waitForIdle()
    return features
  }

  private fun habitsApp(
    tab: TimeRangeTab,
    appMode: AppMode,
  ) = AppState(
    appMode = appMode,
    selectedScreen = Screen.HABITS,
    habitsTimeRangeTab = tab,
    periodStartDate = today,
  )

  private fun loadedMemos(
    memos: List<Memo>,
    remoteLoadsInFlight: Int = 0,
  ) = MemosState(memos = memos, initialDataLoaded = true, remoteLoadsInFlight = remoteLoadsInFlight)

  private fun yearMemos(habits: List<FixtureHabit>) =
    listOf(
      configMemo("memos/c1", habits, LocalDate(2025, 12, 1)),
      noonMemo("memos/d0610", "#habits/daily 2026-06-10\n\n${h6.tag}", june10, timeZone),
    )

  private fun configMemo(
    name: String,
    habits: List<FixtureHabit>,
    date: LocalDate,
  ) = noonMemo(name, "#habits/config\n\n" + habits.joinToString("\n") { "${it.name} | ${it.tag}" }, date, timeZone)

  private fun cacheFor(
    appState: AppState,
    memos: List<Memo>,
  ) = activityRangeForAppState(appState, today).let { range ->
    val mode = if (appState.selectedScreen == Screen.STATS) ActivityMode.POSTS else ActivityMode.HABITS
    ActivityCacheKey(range, mode, appState.appMode) to
      CalculateActivityDataUseCase(BuildActivityDataUseCase(BuildDayDataUseCase()))(range, mode, memos, today)
  }

  private class FixtureHabit(
    val name: String,
    val tag: String,
  )

  private companion object {
    const val EXERCISE = "#habits/exercise"
    const val WATER = "#habits/water"
    const val WEDNESDAY = 2
    const val THURSDAY = 3
  }
}
