package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.homescreen.presentation.noonMemo
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DateChangeUiTest {
  private val sunday = LocalDate(2026, 11, 29)
  private val monday = LocalDate(2026, 11, 30)

  @Test
  fun `when the date moves from sunday to monday on an empty account then the period stays`() =
    assertPeriodStays(memos = emptyList(), periodStartDate = sunday, from = sunday, to = monday)

  @Test
  fun `when the date moves from sunday to monday with records then the period stays`() =
    assertPeriodStays(memos = records(LocalDate(2026, 11, 2)), periodStartDate = sunday, from = sunday, to = monday)

  @Test
  fun `when the date moves from monday to tuesday then the period stays`() =
    assertPeriodStays(memos = emptyList(), periodStartDate = monday, from = monday, to = LocalDate(2026, 12, 1))

  @Test
  fun `when the date jumps three weeks then the period stays`() =
    assertPeriodStays(memos = emptyList(), periodStartDate = sunday, from = sunday, to = LocalDate(2026, 12, 20)) {
      onNodeWithContentDescription("Next").assertIsEnabled()
    }

  @Test
  fun `when the date moves back before the selected period then the current week is shown`() =
    inBothLayouts { wideLayout ->
      var today by mutableStateOf(monday)
      val features = startApp(records(LocalDate(2026, 11, 2)), periodStartDate = monday, { today }, wideLayout)

      today = LocalDate(2026, 11, 20)
      waitForIdle()

      assertEquals(emptyList(), features.rangeChanges())
      assertEquals(monday, features.app.state.value.periodStartDate)
      val label = periodLabel()
      assertTrue("16" in label && "22" in label, label)
      onNodeWithTag(AppShellTestTags.periodPageTag(ActivityRange.Week(LocalDate(2026, 11, 16)))).assertIsDisplayed()
    }

  @Test
  fun `when stepping forward from a week before the earliest record then one range change is sent`() =
    inBothLayouts { wideLayout ->
      val features = startApp(records(LocalDate(2026, 11, 9)), periodStartDate = LocalDate(2026, 11, 2), { sunday }, wideLayout)
      val expected = listOf(AppAction.TimeRange.SetActivityRange(ActivityRange.Week(LocalDate(2026, 11, 9))))

      onNodeWithContentDescription("Next").performClick()
      waitForIdle()
      assertEquals(expected, features.rangeChanges())

      (features.app as RecordingFeature).setState(appState(periodStartDate = LocalDate(2026, 11, 9)))
      waitForIdle()

      assertEquals(expected, features.rangeChanges())
      onNodeWithTag(AppShellTestTags.periodPageTag(ActivityRange.Week(LocalDate(2026, 11, 9)))).assertIsDisplayed()
    }

  @Test
  fun `when the date moves back before the earliest record then the screen still renders`() =
    inBothLayouts { wideLayout ->
      var today by mutableStateOf(monday)
      val features = startApp(records(LocalDate(2026, 11, 25)), periodStartDate = monday, { today }, wideLayout)

      today = LocalDate(2026, 11, 20)
      waitForIdle()

      assertEquals(emptyList(), features.rangeChanges())
      onNodeWithTag(AppShellTestTags.PERIOD_LABEL).assertExists()
      onNodeWithTag(AppShellTestTags.periodPageTag(ActivityRange.Week(LocalDate(2026, 11, 16)))).assertIsDisplayed()
    }

  @Test
  fun `when today is in another year than the system clock then the week label follows today`() =
    inBothLayouts { wideLayout ->
      val today = LocalDate(2099, 6, 17)
      startApp(emptyList(), periodStartDate = today, { today }, wideLayout)

      val label = periodLabel()
      assertTrue("2099" !in label, label)
    }

  @Test
  fun `when a daily memo has a typo in the year then the way back ends at the week of the first written memo`() =
    inBothLayouts { wideLayout ->
      val typo =
        noonMemo(
          "memos/3",
          "#habits/daily 0226-11-25\n\n#habits/exercise",
          LocalDate(2026, 11, 25),
          TimeZoneContext.System.currentTimeZone(),
        )
      startApp(records(LocalDate(2026, 11, 9)) + typo, periodStartDate = LocalDate(2026, 11, 9), { sunday }, wideLayout)

      onNodeWithContentDescription("Previous").assertIsNotEnabled()
    }

  @Test
  fun `when the user swipes to the previous week then exactly one range change is sent`() =
    inBothLayouts { wideLayout ->
      val features = startApp(records(LocalDate(2026, 11, 2)), periodStartDate = sunday, { sunday }, wideLayout)

      onNodeWithTag(AppShellTestTags.PERIOD_PAGER).performTouchInput { swipeRight() }
      waitForIdle()

      assertEquals(ActivityRange.Week(LocalDate(2026, 11, 16)), features.rangeChanges().single().range)
    }

  @Test
  fun `when the app is reopened on a past week then the current week is shown without a range change`() =
    inBothLayouts { wideLayout ->
      val memosState = MemosState(memos = records(LocalDate(2026, 11, 2)), initialDataLoaded = true)
      var features by mutableStateOf(testFeatures(appState(LocalDate(2026, 11, 9)), memosState, HabitsState()))
      var registry by mutableStateOf(SaveableStateRegistry(restoredValues = null, canBeSaved = { true }))
      var opened by mutableStateOf(true)
      setContent {
        CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
          if (opened) VibitsAppForTest(features, sunday, { sunday }, wideLayout)
        }
      }
      onNodeWithTag(AppShellTestTags.periodPageTag(ActivityRange.Week(LocalDate(2026, 11, 9)))).assertIsDisplayed()

      val savedState = runOnIdle { registry.performSave() }
      opened = false
      waitForIdle()
      val reopenedFeatures = testFeatures(appState(sunday), memosState, HabitsState())
      features = reopenedFeatures
      registry = SaveableStateRegistry(restoredValues = savedState, canBeSaved = { true })
      opened = true
      waitForIdle()

      assertEquals(emptyList(), reopenedFeatures.rangeChanges())
      onNodeWithTag(AppShellTestTags.periodPageTag(ActivityRange.Week(LocalDate(2026, 11, 23)))).assertIsDisplayed()
    }

  private fun assertPeriodStays(
    memos: List<Memo>,
    periodStartDate: LocalDate,
    from: LocalDate,
    to: LocalDate,
    afterChange: ComposeUiTest.() -> Unit = {},
  ) = inBothLayouts { wideLayout ->
    var today by mutableStateOf(from)
    val features = startApp(memos, periodStartDate, { today }, wideLayout)
    val label = periodLabel()

    today = to
    waitForIdle()

    assertEquals(emptyList(), features.rangeChanges())
    assertEquals(label, periodLabel())
    afterChange()
  }

  private fun ComposeUiTest.startApp(
    memos: List<Memo>,
    periodStartDate: LocalDate,
    today: () -> LocalDate,
    wideLayout: Boolean,
  ): AppFeatures {
    val features =
      testFeatures(
        appState = appState(periodStartDate),
        memosState = MemosState(memos = memos, initialDataLoaded = true),
        habitsState = HabitsState(),
      )
    setVibitsAppForTest(features, today = today, clock = today, wideLayout = wideLayout)
    waitForIdle()
    return features
  }

  private fun appState(periodStartDate: LocalDate) =
    AppState(
      appMode = AppMode.OFFLINE,
      selectedScreen = Screen.HABITS,
      habitsTimeRangeTab = TimeRangeTab.WEEKS,
      periodStartDate = periodStartDate,
    )

  private fun records(from: LocalDate): List<Memo> {
    val timeZone = TimeZoneContext.System.currentTimeZone()
    return listOf(
      noonMemo("memos/1", "#habits/config\n\nExercise | #habits/exercise | #4CAF50", from, timeZone),
      noonMemo("memos/2", "#habits/daily $from\n\n#habits/exercise", from, timeZone),
    )
  }

  private fun ComposeUiTest.periodLabel(): String =
    onNodeWithTag(AppShellTestTags.PERIOD_LABEL).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

  private fun AppFeatures.rangeChanges(): List<AppAction.TimeRange.SetActivityRange> =
    (app as RecordingFeature).actions.filterIsInstance<AppAction.TimeRange.SetActivityRange>()
}
