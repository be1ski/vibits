package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateActivityDataUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.di.RecordingBridge
import space.be1ski.vibits.feature.homescreen.di.after
import space.be1ski.vibits.feature.homescreen.di.bridgeTo
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.clickDateRecords
import space.be1ski.vibits.feature.homescreen.presentation.noonMemo
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.test.FakeStatefulMemosRepository
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TrackTodayUiTest {
  private val clickDateRecords = clickDateRecords(TimeZoneContext.System.currentTimeZone())
  private val sunday = LocalDate(2026, 11, 29)
  private val monday = LocalDate(2026, 11, 30)
  private val week = ActivityRange.Week(LocalDate(2026, 11, 23))
  private val timeZone = TimeZoneContext.System.currentTimeZone()

  @Test
  fun `when the FAB is tapped after midnight then the editor opens on the new date`() =
    withEnglishLocale {
      runCompactUiTest {
        val features = startApp(wideLayout = false)

        onNodeWithContentDescription("Track today").performClick()

        assertEditorOpensOnMonday(features)
      }
    }

  @Test
  fun `when a mark is set after midnight then it is sent and written for the new date`() =
    withEnglishLocale {
      runCompactUiTest {
        val stored = FakeStatefulMemosRepository(*storedMemos().toTypedArray())
        val journal = RecordingBridge(bridgeTo(stored, modes = FakeAppModeRepository(AppMode.DEMO)))
        val features = startApp(wideLayout = false)
        val habits = features.habits as RecordingFeature
        val inEditor = hasAnyAncestor(hasTestTag(AppShellTestTags.HABIT_EDITOR_DIALOG))

        onNodeWithContentDescription("Track today").performClick()
        habits.setState(habits.state.value.after(habits.actions, journal))
        waitForIdle()
        val opening = habits.actions.size
        onNode(hasText("Drink Water") and inEditor).performClick()
        onNode(hasText("Update") and inEditor).performClick()
        habits.setState(habits.state.value.after(habits.actions.drop(opening), journal))

        assertEquals(listOf<Pair<Command, String?>>(SetMarks("id", monday, listOf(Mark("water", done = true))) to "demo"), journal.sent)
        val day = stored.memos.single { it.content.startsWith("#habits/daily 2026-11-30") }
        assertEquals(
          listOf("#habits/exercise", "#habits/water"),
          day.content
            .lines()
            .filter { it.startsWith("#habits/") }
            .drop(1),
        )
      }
    }

  @Test
  fun `when the card Track button is tapped after midnight then the editor opens on the new date`() =
    withEnglishLocale {
      runCompactUiTest {
        val features = startApp(wideLayout = false)

        onNodeWithText("Track").performClick()

        assertEditorOpensOnMonday(features)
      }
    }

  @Test
  fun `when the sidebar Track today is tapped after midnight then the editor opens on the new date`() =
    withEnglishLocale {
      runWideUiTest {
        val features = startApp(wideLayout = true)

        onNodeWithTag(AppShellTestTags.SIDEBAR_TRACK_TODAY).performClick()

        assertEditorOpensOnMonday(features)
      }
    }

  @Test
  fun `when today has two memos then Track today opens the marks of both`() =
    withEnglishLocale {
      runCompactUiTest {
        val water = noonMemo("memos/d30-2", "#habits/daily 2026-11-30\n\n#habits/water", LocalDate(2026, 12, 1), timeZone)
        val memos = listOf(water) + storedMemos()
        val features = startApp(wideLayout = false, feed = loadedFeed(journalOf(memos), AppMode.DEMO))

        onNodeWithContentDescription("Track today").performClick()

        val editor = (features.habits as RecordingFeature).actions.filterIsInstance<HabitsAction.Editor.OpenEditor>().last()
        assertEquals(listOf("exercise" to true, "water" to true), editor.day.habitStatuses.map { it.tag to it.done })
      }
    }

  @Test
  fun `when the FAB is tapped after midnight and the new date has neither habits nor a memo then nothing opens`() =
    withEnglishLocale {
      runCompactUiTest {
        val noHabits = habitList(noon("2026-11-30"), id = "c30-2")
        val records = journal(lists = listOf(clickDateRecords.lists.first(), noHabits))
        val features = startApp(wideLayout = false, feed = loadedFeed(records, AppMode.DEMO))

        onNodeWithContentDescription("Track today").performClick()

        val actions = (features.habits as RecordingFeature).actions
        assertEquals(emptyList(), actions.filterIsInstance<HabitsAction.Editor>())
      }
    }

  /** [clickDateRecords] as the memos of the store. */
  private fun storedMemos(): List<Memo> =
    listOf(
      noonMemo("memos/c1", "#habits/config\n\nExercise | #habits/exercise | #4CAF50", LocalDate(2026, 11, 1), timeZone),
      noonMemo(
        "memos/c30",
        "#habits/config\n\nExercise | #habits/exercise | #4CAF50\nWater | #habits/water | #2196F3",
        LocalDate(2026, 11, 30),
        timeZone,
      ),
      noonMemo("memos/d30", "#habits/daily 2026-11-30\n\n#habits/exercise", LocalDate(2026, 11, 30), timeZone),
    )

  private fun ComposeUiTest.startApp(
    wideLayout: Boolean,
    feed: FeedState = loadedFeed(clickDateRecords, AppMode.DEMO),
  ): AppFeatures {
    val features =
      testFeatures(
        appState =
          AppState(
            appMode = AppMode.DEMO,
            selectedScreen = Screen.HABITS,
            habitsTimeRangeTab = TimeRangeTab.WEEKS,
            periodStartDate = week.startDate,
          ),
        feedState = feed,
        habitsState = HabitsState(activityDataCache = mapOf(weekCache())),
      )
    setVibitsAppForTest(features, today = { sunday }, clock = { monday }, wideLayout = wideLayout)
    waitForIdle()
    return features
  }

  private fun weekCache(): Pair<ActivityCacheKey, CachedActivity> =
    ActivityCacheKey(week, ActivityMode.HABITS, AppMode.DEMO) to
      CalculateActivityDataUseCase(
        BuildActivityDataUseCase(BuildDayDataUseCase()),
      )(clickDateRecords, sunday)(week, ActivityMode.HABITS)

  private fun assertEditorOpensOnMonday(features: AppFeatures) {
    val editor = (features.habits as RecordingFeature).actions.filterIsInstance<HabitsAction.Editor.OpenEditor>().last()
    assertEquals(monday, editor.day.date)
    assertEquals("demo", editor.owner)
    assertEquals(listOf("exercise", "water"), editor.config.map { it.tag })
    assertEquals(listOf(true, false), editor.day.habitStatuses.map { it.done })
  }
}
