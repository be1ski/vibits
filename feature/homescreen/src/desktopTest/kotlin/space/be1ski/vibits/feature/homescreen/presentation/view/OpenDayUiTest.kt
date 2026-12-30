package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateActivityDataUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.reducer.habitsReducer
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.activityRangeForAppState
import space.be1ski.vibits.feature.homescreen.presentation.noonMemo
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class OpenDayUiTest {
  private val friday = LocalDate(2026, 11, 20)
  private val october = LocalDate(2026, 10, 20)

  private val gymAndRead = memo("memos/c1", "#habits/config\n\nGym | #habits/gym\nRead | #habits/read", LocalDate(2026, 11, 2))
  private val readAndWater = memo("memos/c2", "#habits/config\n\nRead | #habits/read\nWater | #habits/water", LocalDate(2026, 11, 18))
  private val gymOnTuesday = memo("memos/d17", "#habits/daily 2026-11-17\n\n#habits/gym\n", LocalDate(2026, 11, 17))
  private val readOnTuesday = memo("memos/d17-2", "#habits/daily 2026-11-17\n\n#habits/read\n", LocalDate(2026, 11, 18))
  private val memos = listOf(gymAndRead, readAndWater, gymOnTuesday)
  private val beforeFirstConfig =
    memo("memos/d1020", "#habits/daily 2026-10-20\n\n#habits/morning_run\n- [ ] #habits/gym\n", LocalDate(2026, 10, 20))

  private val inMatrix = hasAnyAncestor(hasTestTag(StatsTestTags.WEEK_MATRIX))
  private val inSummary = hasAnyAncestor(hasTestTag(StatsTestTags.SUMMARY_MAP))
  private val inEditor = hasAnyAncestor(hasTestTag(AppShellTestTags.HABIT_EDITOR_DIALOG))

  // region Week matrix

  @Test
  fun `when a matrix day before a config change is clicked then it is sent with its own habits and marks`() =
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), memos) {
      assertNotNull(matrixCell("Tu", "Read")).performClick()

      val request = habits.actions.filterIsInstance<HabitsAction.SingleToggle.RequestSingleHabitToggle>().single()
      assertEquals(LocalDate(2026, 11, 17), request.day.date)
      assertEquals("#habits/read", request.habitTag)
      assertEquals(listOf("#habits/gym" to true, "#habits/read" to false), request.day.habitStatuses.map { it.tag to it.done })
      assertEquals(listOf("#habits/gym", "#habits/read"), request.config.map { it.tag })
    }

  @Test
  fun `when a matrix day has two memos then a mark of the later one is offered to be removed`() =
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), listOf(readOnTuesday) + memos) {
      assertNotNull(matrixCell("Tu", "Read")).performClick()
      applyHabitsActions()

      onNodeWithText("Mark as not done?").assertExists()
    }

  @Test
  fun `when a habit was not in the set of a day yet then its matrix cell is not clickable`() =
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), memos) {
      assertNull(matrixCell("Tu", "Water"))
      assertNotNull(matrixCell("Tu", "Read"))
      assertNotNull(matrixCell("We", "Water"))
    }

  @Test
  fun `when a mark was just saved and the statistics are old then the matrix dialog shows the current mark`() {
    val readOnThursday = memo("memos/d19", "#habits/daily 2026-11-19\n\n#habits/read\n", LocalDate(2026, 11, 19))
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), memos + readOnThursday, statisticsMemos = memos) {
      assertNotNull(matrixCell("Th", "Read")).performClick()
      applyHabitsActions()

      onNodeWithText("Mark as not done?").assertExists()
      habitsReducer.test(habitsState) {
        send(HabitsAction.SingleToggle.ConfirmSingleHabitToggle)
        assertCommands(HabitsEffect.SaveDailyMarks(LocalDate(2026, 11, 19), mapOf("#habits/read" to false), isDeleteConfirmed = true))
      }
    }
  }

  @Test
  fun `when a habit joined later than the old statistics say then the earlier matrix cell is not clickable`() {
    val readOnly = memo("memos/c0", "#habits/config\n\nRead | #habits/read", LocalDate(2026, 11, 2))
    val waterSinceMonday = memo("memos/c2", readAndWater.content, LocalDate(2026, 11, 16))
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), listOf(readOnly, readAndWater), statisticsMemos = listOf(waterSinceMonday)) {
      assertNull(matrixCell("Tu", "Water"))
      assertNotNull(matrixCell("Tu", "Read"))
      assertNotNull(matrixCell("We", "Water"))
    }
  }

  @Test
  fun `when a habit is missing in the old statistics then its matrix cell is clickable and saves the mark`() {
    val readOnly = readAndWater.copy(content = "#habits/config\n\nRead | #habits/read")
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), memos, statisticsMemos = listOf(gymAndRead, readOnly, gymOnTuesday)) {
      assertNotNull(matrixCell("Th", "Water")).performClick()
      applyHabitsActions()

      onNodeWithText("Mark as done?").assertExists()
      habitsReducer.test(habitsState) {
        send(HabitsAction.SingleToggle.ConfirmSingleHabitToggle)
        assertCommands(HabitsEffect.SaveDailyMarks(LocalDate(2026, 11, 19), mapOf("#habits/water" to true), isDeleteConfirmed = true))
      }
    }
  }

  // endregion

  // region Calendar tooltip

  @Test
  fun `when Edit day is clicked in the memos calendar then the day opens with its marks`() =
    runApp(app(Screen.STATS, TimeRangeTab.MONTHS), memos) {
      selectDay("17")
      onNodeWithText("Edit day").performClick()
      applyHabitsActions()

      assertEquals("memos/d17", habitsState.memoToDelete?.name)
      assertEquals(mapOf("#habits/gym" to true, "#habits/read" to false), habitsState.editorSelections)
    }

  @Test
  fun `when a day was saved between two Edit day clicks then the second one starts from the saved marks`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), memos) {
      selectDay("17")
      onNodeWithText("Edit day").performClick()
      applyHabitsActions()
      assertEquals(mapOf("#habits/gym" to true, "#habits/read" to false), habitsState.editorSelections)

      val saved = gymOnTuesday.copy(content = "#habits/daily 2026-11-17\n\n#habits/gym\n#habits/read\n")
      showMemos(listOf(gymAndRead, readAndWater, saved))
      habits.send(HabitsAction.Response.MemoUpdated(saved))
      applyHabitsActions()
      onNodeWithTag(AppShellTestTags.HABIT_EDITOR_DIALOG).assertDoesNotExist()
      onNodeWithText("Edit day").performClick()
      applyHabitsActions()

      assertEquals(mapOf("#habits/gym" to true, "#habits/read" to true), habitsState.editorSelections)
    }

  @Test
  fun `when the statistics are updated then the open tooltip shows the new marks`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), memos) {
      selectDay("17")
      onNodeWithText("Nov 17, 2026: 1/2 habits").assertExists()

      val saved = gymOnTuesday.copy(content = "#habits/daily 2026-11-17\n\n#habits/gym\n#habits/read\n")
      showMemos(listOf(gymAndRead, readAndWater, saved))
      habits.setState(habitsState.copy(activityDataCache = mapOf(statistics(listOf(gymAndRead, readAndWater, saved)))))
      waitForIdle()

      onNodeWithText("Nov 17, 2026: 2/2 habits").assertExists()
    }

  @Test
  fun `when the selection arrives a frame after the click then the tooltip shows`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), memos) {
      calendarDay("17").performClick()
      waitForIdle()
      onNodeWithText("Edit day").assertDoesNotExist()

      applyHabitsActions()

      onNodeWithText("Edit day").assertExists()
    }

  @Test
  fun `when empty space is tapped after a day then the selection is cleared by the first tap`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), memos) {
      selectDay("17")

      onNodeWithTag(StatsTestTags.SUMMARY_MAP).performTouchInput { click(Offset(5f, 5f)) }
      applyHabitsActions()

      assertNull(habitsState.selectedDate)
      onNodeWithText("Edit day").assertDoesNotExist()
    }

  @Test
  fun `when Create day is clicked on an empty day with a set then its habits open unchecked`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), memos) {
      selectDay("19")
      onNodeWithText("Create day").performClick()
      applyHabitsActions()

      assertEquals(LocalDate(2026, 11, 19), habitsState.editorDay?.date)
      assertNull(habitsState.memoToDelete)
      assertEquals(mapOf("#habits/read" to false, "#habits/water" to false), habitsState.editorSelections)
    }

  @Test
  fun `when a day before the first config is edited then it opens with the tags of its memo`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS, october), memos + beforeFirstConfig) {
      selectDay("20")
      onNodeWithText("Edit day").performClick()
      applyHabitsActions()

      onNode(hasText("morning run") and inEditor).assertExists()
      onNode(hasText("gym") and inEditor).assertExists()
      assertEquals(mapOf("#habits/morning_run" to true, "#habits/gym" to false), habitsState.editorSelections)

      onNode(hasText("Update") and inEditor).performClick()
      applyHabitsActions()

      assertTrue(!habitsState.isEditorOpen, "editor stays open")
      assertNull(habitsState.deleteConfirmation)
    }

  @Test
  fun `when a day has neither a set nor a memo then the tooltip offers nothing`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS, october), memos + beforeFirstConfig) {
      selectDay("21")

      onNodeWithText("Oct 21, 2026: 0 memos").assertExists()
      onNodeWithText("Edit day").assertDoesNotExist()
      onNodeWithText("Create day").assertDoesNotExist()
    }

  @Test
  fun `when the only config was deleted and the statistics are old then an empty day offers nothing`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), listOf(gymOnTuesday), statisticsMemos = listOf(gymAndRead, gymOnTuesday)) {
      selectDay("19")

      onNodeWithText("Nov 19, 2026: 0/2 habits").assertExists()
      onNodeWithText("Create day").assertDoesNotExist()
      onNodeWithText("Edit day").assertDoesNotExist()
    }

  @Test
  fun `when the only config was deleted and the statistics are old then a day with a memo opens with its tags`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), listOf(gymOnTuesday), statisticsMemos = listOf(gymAndRead, gymOnTuesday)) {
      selectDay("17")
      onNodeWithText("Edit day").performClick()
      applyHabitsActions()

      assertEquals("memos/d17", habitsState.memoToDelete?.name)
      assertEquals(mapOf("#habits/gym" to true), habitsState.editorSelections)
    }

  // endregion

  // region Feed

  @Test
  fun `when a feed day before a config change is clicked then it opens with the set of its date`() =
    runApp(app(Screen.FEED), memos) {
      onNode(hasClickAction() and hasText("1/2")).performClick()
      applyHabitsActions()

      assertEquals(listOf("#habits/gym", "#habits/read"), habitsState.editorConfig.map { it.tag })
      assertEquals(mapOf("#habits/gym" to true, "#habits/read" to false), habitsState.editorSelections)
    }

  @Test
  fun `when either of two memos of a date is clicked then the marks of both open and Delete removes the clicked one`() =
    runApp(app(Screen.FEED), memos + readOnTuesday) {
      listOf("Gym" to "memos/d17", "Read" to "memos/d17-2").forEach { (card, memoName) ->
        onNode(hasClickAction() and hasText("1/2") and hasText(card)).performClick()
        applyHabitsActions()

        assertEquals(mapOf("#habits/gym" to true, "#habits/read" to true), habitsState.editorSelections)
        habitsReducer.test(habitsState) {
          send(HabitsAction.Editor.RequestDelete)
          send(HabitsAction.Editor.ConfirmDelete)
          assertCommands(HabitsEffect.DeleteMemo(memoName))
        }
        habits.send(HabitsAction.Editor.CloseEditor)
        applyHabitsActions()
      }
    }

  @Test
  fun `when a day with two memos is opened in the calendar then the marks of both open and Delete removes the older memo`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), listOf(readOnTuesday) + memos) {
      selectDay("17")
      onNodeWithText("Nov 17, 2026: 2/2 habits").assertExists()
      onNodeWithText("Edit day").performClick()
      applyHabitsActions()

      assertEquals(mapOf("#habits/gym" to true, "#habits/read" to true), habitsState.editorSelections)
      habitsReducer.test(habitsState) {
        send(HabitsAction.Editor.RequestDelete)
        send(HabitsAction.Editor.ConfirmDelete)
        assertCommands(HabitsEffect.DeleteMemo("memos/d17"))
      }
    }

  @Test
  fun `when the clicked memo is no longer in the list then no day opens`() {
    val opened = mutableListOf<HabitsAction>()

    handleMemoClick(gymOnTuesday, memos = emptyList(), onMemosAction = {}, onHabitsAction = { opened += it })

    assertEquals(emptyList(), opened.toList())
  }

  @Test
  fun `when a feed day before the first config is clicked then it opens with the tags of its memo`() =
    runApp(app(Screen.FEED), listOf(beforeFirstConfig)) {
      onNode(hasClickAction() and hasText("#habits/morning_run", substring = true)).performClick()
      applyHabitsActions()

      assertEquals(listOf("morning run", "gym"), habitsState.editorConfig.map { it.label })
      assertEquals(mapOf("#habits/morning_run" to true, "#habits/gym" to false), habitsState.editorSelections)
    }

  @Test
  fun `when an undated daily note is clicked in the feed then its text opens and not a day`() {
    val note = memo("memos/note", "#daily Met Ann, long talk", LocalDate(2026, 11, 17))
    runApp(app(Screen.FEED), listOf(gymAndRead, note)) {
      onNode(hasClickAction() and hasText("#daily Met Ann, long talk")).performClick()

      assertEquals(MemosAction.EditDialog.ShowEditDialog(note), memosFeature.actions.last())
      assertTrue(habits.actions.none { it is HabitsAction.Editor }, "recorded: ${habits.actions}")
    }
  }

  // endregion

  @Test
  fun `when the habit list was just saved and the statistics are old then the settings icon opens the new list`() {
    val today = memo("memos/d20", "#habits/daily 2026-11-20\n\n#habits/read\n", friday)
    val withSleep = readAndWater.copy(content = readAndWater.content + "\nSleep | #habits/sleep")
    runApp(
      app(Screen.HABITS, TimeRangeTab.WEEKS),
      listOf(gymAndRead, withSleep, today),
      statisticsMemos = listOf(gymAndRead, readAndWater, today),
    ) {
      onNodeWithContentDescription("Habits config").performClick()

      val opened = habits.actions.filterIsInstance<HabitsAction.Config.OpenConfigDialog>().single()
      assertEquals(listOf("#habits/read", "#habits/water", "#habits/sleep"), opened.currentConfig.map { it.tag })
    }
  }

  @Test
  fun `when the last config is dated after today then the list valid today is shown and opened`() {
    val readToday = memo("memos/c20", "#habits/config\n\nRead | #habits/read", friday)
    val emptyTomorrow = memo("memos/c21", "#habits/config\n\n", LocalDate(2026, 11, 21))
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), listOf(readToday, emptyTomorrow)) {
      onNodeWithText("0 of 1 habits done").assertExists()
      onNodeWithText("No habits configured yet.").assertDoesNotExist()
      assertNotNull(matrixCell("Fr", "Read"))
      onNodeWithContentDescription("Habits config").performClick()

      val opened = habits.actions.filterIsInstance<HabitsAction.Config.OpenConfigDialog>().single()
      assertEquals(listOf("#habits/read"), opened.currentConfig.map { it.tag })
    }
  }

  private fun app(
    screen: Screen,
    tab: TimeRangeTab = TimeRangeTab.WEEKS,
    periodStartDate: LocalDate = friday,
  ) = AppState(
    appMode = AppMode.OFFLINE,
    selectedScreen = screen,
    habitsTimeRangeTab = tab,
    postsTimeRangeTab = tab,
    periodStartDate = periodStartDate,
  )

  private fun memo(
    name: String,
    content: String,
    created: LocalDate,
  ) = noonMemo(name, content, created, TimeZoneContext.System.currentTimeZone())

  private fun runApp(
    appState: AppState,
    memos: List<Memo>,
    statisticsMemos: List<Memo> = memos,
    block: AppRobot.() -> Unit,
  ) = withEnglishLocale {
    runCompactUiTest {
      AppRobot(this, appState, memos, statisticsMemos).block()
    }
  }

  /** The app on recording features; [applyHabitsActions] runs the sent actions through the reducer, as the feature queue does later. */
  private inner class AppRobot(
    ui: ComposeUiTest,
    private val appState: AppState,
    memos: List<Memo>,
    statisticsMemos: List<Memo>,
  ) : ComposeUiTest by ui {
    private val features =
      testFeatures(
        appState = appState,
        memosState = MemosState(memos = memos, initialDataLoaded = true),
        habitsState = HabitsState(activityDataCache = mapOf(statistics(statisticsMemos))),
      )
    private var appliedActions = 0
    val habits = features.habits as RecordingFeature
    val habitsState get() = habits.state.value
    val memosFeature = features.memos as RecordingFeature

    init {
      setVibitsAppForTest(features, today = { friday }, clock = { friday }, wideLayout = false)
      waitForIdle()
    }

    fun applyHabitsActions() {
      val pending = habits.actions.drop(appliedActions)
      appliedActions += pending.size
      habits.setState(pending.fold(habitsState) { state, action -> habitsReducer(action, state).state })
      waitForIdle()
    }

    fun showMemos(memos: List<Memo>) = memosFeature.setState(memosFeature.state.value.copy(memos = memos))

    fun statistics(memos: List<Memo>): Pair<ActivityCacheKey, CachedActivity> {
      val range = activityRangeForAppState(appState, friday)
      val mode = if (appState.selectedScreen == Screen.STATS) ActivityMode.POSTS else ActivityMode.HABITS
      return ActivityCacheKey(range, mode, AppMode.OFFLINE) to
        CalculateActivityDataUseCase(BuildActivityDataUseCase(BuildDayDataUseCase()))(range, mode, memos, friday)
    }

    fun calendarDay(day: String): SemanticsNodeInteraction = onNode(hasClickAction() and hasText(day) and inSummary)

    fun selectDay(day: String) {
      calendarDay(day).performClick()
      applyHabitsActions()
    }

    fun matrixCell(
      dayHeader: String,
      habit: String,
    ): SemanticsNodeInteraction? {
      val column = onNode(hasText(dayHeader) and inMatrix).fetchSemanticsNode().boundsInRoot.center
      val row = onNode(hasText(habit) and inMatrix).fetchSemanticsNode().boundsInRoot.center
      val cells = onAllNodes(hasClickAction() and inMatrix)
      val index = cells.fetchSemanticsNodes().indexOfFirst { it.boundsInRoot.contains(Offset(column.x, row.y)) }
      return if (index >= 0) cells[index] else null
    }
  }
}
