package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.atStartOfDayIn
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateActivityDataUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.habits.presentation.view.components.ContributionGridTestTags
import space.be1ski.vibits.feature.homescreen.di.RecordingBridge
import space.be1ski.vibits.feature.homescreen.di.after
import space.be1ski.vibits.feature.homescreen.di.bridgeTo
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.activityRangeForAppState
import space.be1ski.vibits.feature.homescreen.presentation.noonMemo
import space.be1ski.vibits.feature.homescreen.presentation.testHabitsReducer
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.test.FakeStatefulMemosRepository
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class OpenDayUiTest {
  private val friday = LocalDate(2026, 11, 20)
  private val october = LocalDate(2026, 10, 20)

  private val gymAndRead = habitList(noon("2026-11-02"), "gym" to "Gym", "read" to "Read", id = "c1")
  private val readAndWater = habitList(noon("2026-11-18"), "read" to "Read", "water" to "Water", id = "c2")
  private val gymOnTuesday = day("2026-11-17", "gym")
  private val records = journal(lists = listOf(gymAndRead, readAndWater), days = listOf(gymOnTuesday))
  private val oneList = journal(lists = listOf(gymAndRead), days = listOf(gymOnTuesday))
  private val recordMemos = memosOf(records)
  private val readOnTuesday = memo("memos/d17-2", "#habits/daily 2026-11-17\n\n#habits/read\n", LocalDate(2026, 11, 18))
  private val beforeFirstConfig =
    memo("memos/d1020", "#habits/daily 2026-10-20\n\n#habits/morning_run\n- [ ] #habits/gym\n", LocalDate(2026, 10, 20))

  // The calendar starts with the first list or note, and a day before both is not in it
  private val earlierNote = memo("memos/n1001", "Met Ann", LocalDate(2026, 10, 1))

  private val inMatrix = hasAnyAncestor(hasTestTag(StatsTestTags.WEEK_MATRIX))
  private val inSummary = hasAnyAncestor(hasTestTag(StatsTestTags.SUMMARY_MAP))
  private val waterMap = StatsTestTags.habitMap("water")
  private val inWaterMap = hasAnyAncestor(hasTestTag(waterMap))
  private val inEditor = hasAnyAncestor(hasTestTag(AppShellTestTags.HABIT_EDITOR_DIALOG))
  private val isCheckbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)

  // region Week matrix

  @Test
  fun `when a matrix day before a config change is clicked then it is sent with its own habits and marks`() =
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), records) {
      assertNotNull(matrixCell("Tu", "Read")).performClick()

      val request = habits.actions.filterIsInstance<HabitsAction.SingleToggle.RequestSingleHabitToggle>().single()
      assertEquals(LocalDate(2026, 11, 17), request.day.date)
      assertEquals("read", request.habitTag)
      assertEquals(listOf("gym" to true, "read" to false), request.day.habitStatuses.map { it.tag to it.done })
      assertEquals(listOf("gym", "read"), request.config.map { it.tag })
      assertEquals("offline", request.owner)
    }

  @Test
  fun `when a matrix day has two memos then a mark of the later one is offered to be removed`() =
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), listOf(readOnTuesday) + recordMemos) {
      assertNotNull(matrixCell("Tu", "Read")).performClick()
      applyHabitsActions()

      onNodeWithText("Mark as not done?").assertExists()
    }

  @Test
  fun `when a habit was not in the set of a day yet then its matrix cell is not clickable`() =
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), records) {
      assertNull(matrixCell("Tu", "Water"))
      assertNotNull(matrixCell("Tu", "Read"))
      assertNotNull(matrixCell("We", "Water"))
    }

  @Test
  fun `when a mark was just saved and the statistics are old then the matrix dialog shows the current mark`() {
    val readOnThursday = day("2026-11-19", "read")
    val saved = records.copy(days = records.days + readOnThursday)
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), saved, statisticsJournal = records) {
      assertNotNull(matrixCell("Th", "Read")).performClick()
      applyHabitsActions()

      onNodeWithText("Mark as not done?").assertExists()
      testHabitsReducer.test(habitsState) {
        send(HabitsAction.SingleToggle.ConfirmSingleHabitToggle)
        assertCommands(
          HabitsEffect.Send(SetMarks("id", LocalDate(2026, 11, 19), listOf(Mark("read", done = false))), "offline", saveId = 1),
        )
      }
    }
  }

  @Test
  fun `when a habit joined later than the old statistics say then the earlier matrix cell is not clickable`() {
    val readOnly = habitList(noon("2026-11-02"), "read" to "Read", id = "c0")
    val waterSinceMonday = readAndWater.copy(since = moment(noon("2026-11-16")))
    val shown = journal(lists = listOf(readOnly, readAndWater))
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), shown, statisticsJournal = journal(lists = listOf(waterSinceMonday))) {
      assertNull(matrixCell("Tu", "Water"))
      assertNotNull(matrixCell("Tu", "Read"))
      assertNotNull(matrixCell("We", "Water"))
    }
  }

  @Test
  fun `when a habit is missing in the old statistics then its matrix cell is clickable and saves the mark`() {
    val readOnly = habitList(noon("2026-11-18"), "read" to "Read", id = "c2")
    val old = records.copy(lists = listOf(gymAndRead, readOnly))
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), records, statisticsJournal = old) {
      assertNotNull(matrixCell("Th", "Water")).performClick()
      applyHabitsActions()

      onNodeWithText("Mark as done?").assertExists()
      testHabitsReducer.test(habitsState) {
        send(HabitsAction.SingleToggle.ConfirmSingleHabitToggle)
        assertCommands(
          HabitsEffect.Send(SetMarks("id", LocalDate(2026, 11, 19), listOf(Mark("water", done = true))), "offline", saveId = 1),
        )
      }
    }
  }

  @Test
  fun `when a screen reader goes over the matrix then every cell that can be tapped has a name and the others are silent`() =
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), records) {
      val named = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription) and inMatrix).fetchSemanticsNodes()
      assertEquals(
        listOf(
          "Read, Nov 16",
          "Read, Nov 17",
          "Read, Nov 18",
          "Read, Nov 19",
          "Read, Nov 20",
          "Water, Nov 18",
          "Water, Nov 19",
          "Water, Nov 20",
        ),
        named.map { it.config[SemanticsProperties.ContentDescription].single() },
      )
      onAllNodes(hasClickAction() and inMatrix).assertCountEquals(8)
    }

  @Test
  fun `when a done cell of the matrix is found by its name then it is on and a tap asks to remove the mark`() {
    val readOnThursday = day("2026-11-19", "read")
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), records.copy(days = records.days + readOnThursday)) {
      val cell = onNode(hasContentDescription("Read, Nov 19") and inMatrix)
      cell.assert(isCheckbox).assertIsOn().performClick()
      applyHabitsActions()

      onNodeWithText("Mark as not done?").assertExists()
    }
  }

  @Test
  fun `when a cell of the matrix that is not done is found by its name then it is off and a tap asks to set the mark`() =
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), records) {
      val cell = onNode(hasContentDescription("Water, Nov 19") and inMatrix)
      cell.assert(isCheckbox).assertIsOff().performClick()
      applyHabitsActions()

      onNodeWithText("Mark as done?").assertExists()
    }

  // endregion

  // region Maps

  @Test
  fun `when a screen reader goes over the summary map then a day says its date and how many habits are done`() {
    val threeHabits = habitList(noon("2026-11-02"), "gym" to "Gym", "read" to "Read", "water" to "Water", id = "c1")
    val twoDone = day("2026-11-17", "gym", "read")
    listOf(TimeRangeTab.MONTHS, TimeRangeTab.YEARS).forEach { tab ->
      runApp(app(Screen.HABITS, tab), journal(lists = listOf(threeHabits), days = listOf(twoDone))) {
        onNode(hasContentDescription("Nov 17, 2026") and inSummary).assert(hasClickAction()).assert(hasStateDescription("2/3"))
        onNode(hasContentDescription("Nov 18, 2026") and inSummary).assert(hasStateDescription("0/3"))
      }
    }
  }

  @Test
  fun `when a screen reader goes over the map of the notes then a day says its date and how many notes it has`() {
    val notes = (1..3).map { thought("Note $it", noon("2026-11-17"), id = "n$it") }
    runApp(app(Screen.STATS, TimeRangeTab.MONTHS), journal(thoughts = notes)) {
      onNode(hasContentDescription("Nov 17, 2026") and inSummary).assert(hasClickAction()).assert(hasStateDescription("3"))
      onNode(hasContentDescription("Nov 18, 2026") and inSummary).assert(hasStateDescription("0"))
    }
  }

  @Test
  fun `when a habit joined in the middle of the period then the earlier days of its map cannot be tapped`() =
    mapOf(TimeRangeTab.MONTHS to 13, TimeRangeTab.YEARS to 44).forEach { (tab, daysSinceNovember18) ->
      runApp(app(Screen.HABITS, tab), records) {
        onNodeWithTag(waterMap).performScrollTo()
        onAllNodes(hasClickAction() and inWaterMap).assertCountEquals(daysSinceNovember18)
        onNode(hasContentDescription("Nov 17, 2026") and inWaterMap).assertDoesNotExist()
        onNode(hasContentDescription("Nov 18, 2026") and inWaterMap).assert(hasStateDescription("0/1")).performClick()
        applyHabitsActions()

        assertEquals(LocalDate(2026, 11, 18), habitsState.selectedDate)
        assertEquals("habit:water", habitsState.activeSelectionId)
      }
    }

  @Test
  fun `when a day before the habit joined is tapped in its map then nothing opens and in the summary the day opens`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), records) {
      onNodeWithTag(waterMap).performScrollTo()
      onNode(hasText("17") and inWaterMap).performClick()
      applyHabitsActions()
      assertNull(habitsState.selectedDate)

      onNodeWithTag(StatsTestTags.SUMMARY_MAP).performScrollTo()
      selectDay("17")
      onNodeWithText("Edit day").assertExists()
    }

  /** Android drops a node with all its children when the 48 dp of the days after it cover it, and a week is 4 to 6 dp wide. */
  @Test
  fun `when a year is shown then no node of the semantics tree stands between the row of the weeks and a day`() =
    runApp(app(Screen.HABITS, TimeRangeTab.YEARS), records) {
      mapOf(inSummary to 365, inWaterMap to 44).forEach { (inMap, namedDays) ->
        val weeks = onNode(hasTestTag(ContributionGridTestTags.WEEKS) and inMap, useUnmergedTree = true).fetchSemanticsNode()

        assertEquals(namedDays, weeks.children.count { SemanticsProperties.ContentDescription in it.config })
      }
    }

  /** A day that can be tapped says its whole date, and the 17th is before the habit joined. */
  @Test
  fun `when the calendar shows the number of a day then a screen reader does not read it`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), records) {
      val isHidden = SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility)

      listOf(inWaterMap, inSummary).forEach { inMap ->
        listOf("17", "18").forEach { day -> onNode(hasText(day) and inMap, useUnmergedTree = true).assert(isHidden) }
      }
    }

  @Test
  fun `when a habit joined in the middle of the period then the earlier days of its map look like days outside the period`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), records) {
      onNodeWithTag(waterMap).performScrollTo()
      val cell = onNode(hasContentDescription("Nov 19, 2026") and inWaterMap).fetchSemanticsNode().boundsInRoot
      val pixels = onRoot().captureToImage().toPixelMap()

      /** Over the day number and away from the round corners. */
      fun colorAt(center: Offset): Color = pixels[center.x.toInt(), (center.y - cell.height / 2 + 4).toInt()]

      fun centerOfDay(day: String): Offset {
        val number = onNode(hasText(day) and inWaterMap).fetchSemanticsNode()
        return number.boundsInRoot.center
      }

      // 1 November is a Sunday and the 2nd a Monday, so 26 October is over the 2nd and beside the 1st.
      val outsideThePeriod = colorAt(Offset(centerOfDay("2").x, centerOfDay("1").y))
      assertEquals(outsideThePeriod, colorAt(centerOfDay("17")))
      assertEquals(outsideThePeriod, colorAt(centerOfDay("2")))
      assertNotEquals(outsideThePeriod, colorAt(centerOfDay("19")))
    }

  // endregion

  // region Day editor

  @Test
  fun `when a screen reader goes over the day editor then a row is one checkbox that is on or off and a tap changes it`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), records) {
      selectDay("17")
      onNodeWithText("Edit day").performClick()
      applyHabitsActions()

      onAllNodes(isToggleable() and inEditor, useUnmergedTree = true).assertCountEquals(2)
      onNode(hasText("Gym") and inEditor).assert(isCheckbox).assertIsOn()
      onNode(hasText("Read") and inEditor).assert(isCheckbox).assertIsOff().performClick()
      applyHabitsActions()

      onNode(hasText("Read") and inEditor).assertIsOn()
      onNode(hasText("Gym") and inEditor).performClick()
      applyHabitsActions()

      onNode(hasText("Gym") and inEditor).assertIsOff()
      assertEquals(mapOf("gym" to false, "read" to true), habitsState.editorSelections)
    }

  // endregion

  // region Calendar tooltip

  @Test
  fun `when Edit day is clicked in the memos calendar then the day opens with its marks`() =
    runApp(app(Screen.STATS, TimeRangeTab.MONTHS), records) {
      selectDay("17")
      onNodeWithText("Edit day").performClick()
      applyHabitsActions()

      assertTrue(habitsState.isEditing)
      assertEquals(mapOf("gym" to true, "read" to false), habitsState.editorSelections)
    }

  @Test
  fun `when a day was saved between two Edit day clicks then the second one starts from the saved marks`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), records) {
      selectDay("17")
      onNodeWithText("Edit day").performClick()
      applyHabitsActions()
      assertEquals(mapOf("gym" to true, "read" to false), habitsState.editorSelections)

      onNode(hasText("Read") and inEditor).performClick()
      onNode(hasText("Update") and inEditor).performClick()
      applyHabitsActions()

      assertEquals(
        listOf<Pair<Command, String?>>(SetMarks("id", LocalDate(2026, 11, 17), listOf(Mark("read", done = true))) to "offline"),
        journal.sent,
      )
      showMemos(stored.memos)
      onNodeWithTag(AppShellTestTags.HABIT_EDITOR_DIALOG).assertDoesNotExist()
      onNodeWithText("Edit day").performClick()
      applyHabitsActions()

      assertEquals(mapOf("gym" to true, "read" to true), habitsState.editorSelections)
    }

  @Test
  fun `when the statistics are updated then the open tooltip shows the new marks`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), records) {
      selectDay("17")
      onNodeWithText("Nov 17, 2026: 1/2 habits").assertExists()

      val saved = records.copy(days = listOf(day("2026-11-17", "gym", "read")))
      showMemos(memosOf(saved))
      habits.setState(habitsState.copy(activityDataCache = mapOf(statistics(saved))))
      waitForIdle()

      onNodeWithText("Nov 17, 2026: 2/2 habits").assertExists()
    }

  @Test
  fun `when the start of a habit moves past the open day of its map then the day has neither a tooltip nor a frame`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), records) {
      onNodeWithTag(waterMap).performScrollTo()
      val thursday = onNode(hasContentDescription("Nov 19, 2026") and inWaterMap)
      val cellHeight = thursday.fetchSemanticsNode().boundsInRoot.height

      fun edgeColor(day: String): Color {
        val map = onNodeWithTag(waterMap)
        val number = onNode(hasText(day) and inWaterMap, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
        val inMap = number - map.fetchSemanticsNode().boundsInRoot.topLeft
        return map.captureToImage().toPixelMap()[inMap.x.toInt(), (inMap.y - cellHeight / 2 + 1).toInt()]
      }

      thursday.performClick()
      applyHabitsActions()
      onNodeWithText("Nov 19, 2026: 0/1 habits").assertExists()
      assertNotEquals(edgeColor("18"), edgeColor("19"))

      val waterSinceFriday = readAndWater.copy(since = moment(noon("2026-11-20")))
      val moved = journal(lists = listOf(gymAndRead, waterSinceFriday))
      habits.setState(habitsState.copy(activityDataCache = mapOf(statistics(moved))))
      waitForIdle()

      onNode(hasText("Nov 19, 2026", substring = true)).assertDoesNotExist()
      assertEquals(edgeColor("18"), edgeColor("19"))
    }

  @Test
  fun `when the selection arrives a frame after the click then the tooltip shows`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), records) {
      calendarDay("17").performClick()
      waitForIdle()
      onNodeWithText("Edit day").assertDoesNotExist()

      applyHabitsActions()

      onNodeWithText("Edit day").assertExists()
    }

  @Test
  fun `when another day is tapped then no tooltip shows until its selection arrives`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), records) {
      selectDay("17")
      calendarDay("19").performClick()
      waitForIdle()
      onNode(hasText("Nov 17, 2026", substring = true)).assertDoesNotExist()
      onNode(hasText("Nov 19, 2026", substring = true)).assertDoesNotExist()

      applyHabitsActions()

      onNodeWithText("Nov 19, 2026: 0/2 habits").assertExists()
    }

  @Test
  fun `when empty space is tapped after a day then the selection is cleared by the first tap`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), records) {
      selectDay("17")

      onNodeWithTag(StatsTestTags.SUMMARY_MAP).performTouchInput { click(Offset(5f, 5f)) }
      applyHabitsActions()

      assertNull(habitsState.selectedDate)
      onNodeWithText("Edit day").assertDoesNotExist()
    }

  @Test
  fun `when Create day is clicked on an empty day with a set then its habits open unchecked`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), records) {
      selectDay("19")
      onNodeWithText("Create day").performClick()
      applyHabitsActions()

      assertEquals(LocalDate(2026, 11, 19), habitsState.editorDay?.date)
      assertFalse(habitsState.isEditing)
      assertEquals(mapOf("read" to false, "water" to false), habitsState.editorSelections)
    }

  @Test
  fun `when a day before the first config is edited then it opens with the tags of its memo`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS, october), recordMemos + beforeFirstConfig + earlierNote) {
      selectDay("20")
      onNodeWithText("Edit day").performClick()
      applyHabitsActions()

      onNode(hasText("morning run") and inEditor).assertExists()
      onNode(hasText("gym") and inEditor).assertExists()
      assertEquals(mapOf("morning_run" to true, "gym" to false), habitsState.editorSelections)

      onNode(hasText("Update") and inEditor).performClick()
      applyHabitsActions()

      assertTrue(!habitsState.isEditorOpen, "editor stays open")
    }

  @Test
  fun `when a day has neither a set nor a memo then the tooltip offers nothing`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS, october), recordMemos + beforeFirstConfig) {
      selectDay("21")

      onNodeWithText("Oct 21, 2026: 0 memos").assertExists()
      onNodeWithText("Edit day").assertDoesNotExist()
      onNodeWithText("Create day").assertDoesNotExist()
    }

  @Test
  fun `when the list of a day has no habits then the tooltip shows the marks of the day`() {
    val noHabits = habitList(noon("2026-11-16"), id = "c16")
    val lists = journal(lists = listOf(gymAndRead, noHabits, readAndWater))
    val marks = memo("memos/d17", "#habits/daily 2026-11-17\n\n#habits/morning_run\n- [ ] #habits/gym\n", LocalDate(2026, 11, 17))
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), memosOf(lists) + marks) {
      selectDay("17")

      onNodeWithText("\u2713 morning run").assertExists()
      onNodeWithText("\u2022 gym").assertExists()
    }
  }

  @Test
  fun `when an empty day is tapped in the demo mode then the tooltip offers nothing`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS).copy(appMode = AppMode.DEMO), records) {
      selectDay("19")

      onNodeWithText("Nov 19, 2026: 0/2 habits").assertExists()
      onNodeWithText("Create day").assertDoesNotExist()
    }

  @Test
  fun `when a day without a daily memo is tapped in the memos calendar then the tooltip offers nothing`() =
    runApp(app(Screen.STATS, TimeRangeTab.MONTHS), records) {
      selectDay("19")

      onNodeWithText("Nov 19, 2026: 0 memos").assertExists()
      onNodeWithText("Edit day").assertDoesNotExist()
      onNodeWithText("Create day").assertDoesNotExist()
    }

  @Test
  fun `when the only config was deleted and the statistics are old then an empty day offers nothing`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), journal(days = listOf(gymOnTuesday)), statisticsJournal = oneList) {
      selectDay("19")

      onNodeWithText("Nov 19, 2026: 0/2 habits").assertExists()
      onNodeWithText("Create day").assertDoesNotExist()
      onNodeWithText("Edit day").assertDoesNotExist()
    }

  @Test
  fun `when the only config was deleted and the statistics are old then a day with a memo opens with its tags`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), journal(days = listOf(gymOnTuesday)), statisticsJournal = oneList) {
      selectDay("17")
      onNodeWithText("Edit day").performClick()
      applyHabitsActions()

      assertTrue(habitsState.isEditing)
      assertEquals(mapOf("gym" to true), habitsState.editorSelections)
    }

  // endregion

  // region Feed

  @Test
  fun `when a feed day before a config change is clicked then it opens with the set of its date`() =
    runApp(app(Screen.FEED), records) {
      onNode(hasClickAction() and hasText("1/2")).performClick()
      applyHabitsActions()

      assertEquals(listOf("gym", "read"), habitsState.editorConfig.map { it.tag })
      assertEquals(mapOf("gym" to true, "read" to false), habitsState.editorSelections)
    }

  @Test
  fun `when the card of a day with two memos is clicked then the marks of both open`() =
    runApp(app(Screen.FEED), recordMemos + readOnTuesday) {
      onNode(hasClickAction() and hasText("2/2") and hasText("Gym") and hasText("Read")).performClick()
      applyHabitsActions()

      assertEquals(mapOf("gym" to true, "read" to true), habitsState.editorSelections)
    }

  @Test
  fun `when a day with two memos is opened in the calendar then the marks of both open`() =
    runApp(app(Screen.HABITS, TimeRangeTab.MONTHS), listOf(readOnTuesday) + recordMemos) {
      selectDay("17")
      onNodeWithText("Nov 17, 2026: 2/2 habits").assertExists()
      onNodeWithText("Edit day").performClick()
      applyHabitsActions()

      assertEquals(mapOf("gym" to true, "read" to true), habitsState.editorSelections)
    }

  @Test
  fun `when an older list is clicked in the feed then the dialog opens with its habits`() =
    runApp(app(Screen.FEED), journal(lists = listOf(gymAndRead, readAndWater))) {
      onNode(hasClickAction() and hasText("Gym", substring = true)).performClick()

      val dialog = habits.actions.filterIsInstance<HabitsAction.Config.OpenConfigDialog>().single()
      assertEquals("c1", dialog.list?.id)
      assertEquals(listOf("gym", "read"), dialog.list?.habits?.map { it.id })
      assertEquals(listOf("c1", "c2"), dialog.journal.lists.map { it.id })
      assertEquals("offline", dialog.owner)
    }

  @Test
  fun `when a feed day before the first config is clicked then it opens with the tags of its memo`() =
    runApp(app(Screen.FEED), listOf(beforeFirstConfig)) {
      onNode(hasClickAction() and hasText("morning run")).performClick()
      applyHabitsActions()

      assertEquals(listOf("morning run", "gym"), habitsState.editorConfig.map { it.label })
      assertEquals(mapOf("morning_run" to true, "gym" to false), habitsState.editorSelections)
    }

  @Test
  fun `when an undated daily note is clicked in the feed then its text opens and not a day`() {
    val note = thought("#daily Met Ann, long talk", noon("2026-11-17"), id = "note")
    runApp(app(Screen.FEED), journal(lists = listOf(gymAndRead), thoughts = listOf(note))) {
      onNode(hasClickAction() and hasText("#daily Met Ann, long talk")).performClick()

      assertEquals(FeedAction.EditDialog.ShowEditDialog(note, "offline"), feedFeature.actions.last())
      assertTrue(habits.actions.none { it is HabitsAction.Editor }, "recorded: ${habits.actions}")
    }
  }

  // endregion

  @Test
  fun `when the habit list was just saved and the statistics are old then the settings icon opens the new list`() {
    val today = day("2026-11-20", "read")
    val withSleep = habitList(noon("2026-11-18"), "read" to "Read", "water" to "Water", "sleep" to "Sleep", id = "c2")
    runApp(
      app(Screen.HABITS, TimeRangeTab.WEEKS),
      journal(lists = listOf(gymAndRead, withSleep), days = listOf(today)),
      statisticsJournal = journal(lists = listOf(gymAndRead, readAndWater), days = listOf(today)),
    ) {
      onNodeWithContentDescription("Habits config").performClick()

      val opened = habits.actions.filterIsInstance<HabitsAction.Config.OpenConfigDialog>().single()
      assertEquals("offline", opened.owner)
      applyHabitsActions()
      assertEquals(listOf("read", "water", "sleep"), habitsState.editingHabits.map { it.id })
    }
  }

  @Test
  fun `when the last config is dated after today then the list valid today is shown and the last one opened`() {
    val readToday = habitList(noon("2026-11-20"), "read" to "Read", id = "c20")
    val emptyTomorrow = habitList(noon("2026-11-21"), id = "c21")
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), journal(lists = listOf(readToday, emptyTomorrow))) {
      onNodeWithText("0 of 1 habits done").assertExists()
      onNodeWithText("No habits configured yet.").assertDoesNotExist()
      assertNotNull(matrixCell("Fr", "Read"))
      onNodeWithContentDescription("Habits config").performClick()

      val opened = habits.actions.filterIsInstance<HabitsAction.Config.OpenConfigDialog>().single()
      assertEquals(null, opened.list)
      applyHabitsActions()
      assertEquals(emptyTomorrow.id, habitsState.newestList?.id)
      assertEquals(emptyList(), habitsState.editingHabits)
    }
  }

  @Test
  fun `when the settings open from the sidebar then they have the newest list`() {
    val readToday = habitList(noon("2026-11-20"), "read" to "Read", id = "c20")
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), journal(lists = listOf(readAndWater, readToday)), wideLayout = true) {
      onNodeWithContentDescription("Habits config").performClick()

      applyHabitsActions()
      assertEquals(readToday.id, habitsState.newestList?.id)
      assertEquals("offline", habitsState.dialogOwner)
    }
  }

  @Test
  fun `when all habits were removed today then the settings have the empty list of today`() {
    val emptyToday = habitList(noon("2026-11-20"), id = "c20")
    runApp(app(Screen.HABITS, TimeRangeTab.WEEKS), journal(lists = listOf(readAndWater, emptyToday))) {
      onNodeWithText("Configure habits").performClick()

      applyHabitsActions()
      assertEquals(emptyToday.id, habitsState.newestList?.id)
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
    journal: Journal,
    statisticsJournal: Journal = journal,
    wideLayout: Boolean = false,
    block: AppRobot.() -> Unit,
  ) = runApp(appState, journal, memosOf(journal), statisticsJournal, wideLayout, block)

  private fun runApp(
    appState: AppState,
    memos: List<Memo>,
    block: AppRobot.() -> Unit,
  ) = runApp(appState, journalOf(memos), memos, journalOf(memos), wideLayout = false, block)

  private fun runApp(
    appState: AppState,
    journal: Journal,
    memos: List<Memo>,
    statisticsJournal: Journal,
    wideLayout: Boolean,
    block: AppRobot.() -> Unit,
  ) = withEnglishLocale {
    runCompactUiTest {
      AppRobot(this, appState, loadedFeed(journal, appState.appMode), memos, statisticsJournal, wideLayout).block()
    }
  }

  /** The app on recording features; [applyHabitsActions] runs the sent actions through the reducer, as the feature queue does later, and their writes through the bridge. */
  private inner class AppRobot(
    ui: ComposeUiTest,
    private val appState: AppState,
    feed: FeedState,
    memos: List<Memo>,
    statisticsJournal: Journal,
    wideLayout: Boolean,
  ) : ComposeUiTest by ui {
    private val features =
      testFeatures(
        appState = appState,
        feedState = feed,
        habitsState = HabitsState(activityDataCache = mapOf(statistics(statisticsJournal))),
      )
    private var appliedActions = 0
    val stored = FakeStatefulMemosRepository(*memos.toTypedArray())
    val journal = RecordingBridge(bridgeTo(stored))
    val habits = features.habits as RecordingFeature
    val habitsState get() = habits.state.value
    val feedFeature = features.feed as RecordingFeature

    init {
      setVibitsAppForTest(features, today = { friday }, clock = { friday }, wideLayout = wideLayout)
      waitForIdle()
    }

    fun applyHabitsActions() {
      val pending = habits.actions.drop(appliedActions)
      appliedActions += pending.size
      habits.setState(habitsState.after(pending, journal))
      waitForIdle()
    }

    fun showMemos(memos: List<Memo>) {
      val state = feedFeature.state.value
      feedFeature.setState(state.copy(view = state.view.copy(journal = journalOf(memos))))
    }

    fun statistics(journal: Journal): Pair<ActivityCacheKey, CachedActivity> {
      val range = activityRangeForAppState(appState, friday)
      val mode = if (appState.selectedScreen == Screen.STATS) ActivityMode.POSTS else ActivityMode.HABITS
      return ActivityCacheKey(range, mode, appState.appMode) to
        CalculateActivityDataUseCase(BuildActivityDataUseCase(BuildDayDataUseCase()))(journal, friday)(range, mode)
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

/** The inverse of `journalOf`, the newest first. */
private fun memosOf(journal: Journal): List<Memo> {
  val lists =
    journal.lists.map { list ->
      val habits = list.habits.joinToString("") { "${it.label} | #habits/${it.id} | ${it.color}\n" }
      Memo("memos/${list.id}", "#habits/config\n\n$habits", createTime = list.since.instant)
    }
  val days =
    journal.days.map { day ->
      val marks = day.marks.joinToString("") { if (it.done) "#habits/${it.habit}\n" else "- [ ] #habits/${it.habit}\n" }
      Memo("memos/${day.date}", "#habits/daily ${day.date}\n\n$marks", createTime = day.date.atStartOfDayIn(TimeZone.UTC))
    }
  val thoughts = journal.thoughts.map { Memo("memos/${it.id}", it.text, createTime = it.writtenAt.instant) }
  return (lists + days + thoughts).sortedByDescending { it.createTime }
}
