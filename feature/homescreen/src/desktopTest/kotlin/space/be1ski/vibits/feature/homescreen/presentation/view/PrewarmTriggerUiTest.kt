package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.feature.feed.di.FeedDependencies
import space.be1ski.vibits.feature.feed.di.createFeedFeature
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.habits.di.createHabitsFeature
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmOutcome
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.homescreen.di.bridgeTo
import space.be1ski.vibits.feature.homescreen.di.habitsOver
import space.be1ski.vibits.feature.homescreen.di.journalsWith
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.noonUtcMemo
import space.be1ski.vibits.feature.homescreen.presentation.testHabitsReducer
import space.be1ski.vibits.feature.homescreen.presentation.testStoredSettings
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.memos.domain.test.FakeStatefulMemosRepository
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PrewarmTriggerUiTest {
  private val sunday = LocalDate(2026, 11, 29)
  private val monday = LocalDate(2026, 11, 30)
  private val appState =
    AppState(
      appMode = AppMode.OFFLINE,
      selectedScreen = Screen.HABITS,
      habitsTimeRangeTab = TimeRangeTab.WEEKS,
      periodStartDate = sunday,
    )
  private val feedState =
    loadedFeed(journal(days = listOf(day("2026-11-29", "exercise"))), AppMode.OFFLINE).copy(journalRevision = 3)
  private val inputsA = PrewarmInputs(memosRevision = 3, appMode = AppMode.OFFLINE, today = sunday)
  private val inputsB = inputsA.copy(today = monday)
  private val running = HabitsState(isInitialLoading = true, lastStartedPrewarm = inputsA)
  private val finished =
    HabitsState(
      lastStartedPrewarm = inputsA,
      lastFinishedPrewarm = PrewarmOutcome(inputsA, failed = false),
      lastSucceededPrewarmRevision = 3,
    )

  @Test
  fun `when today changes then a prewarm with the new date is requested`() =
    runCompactUiTest {
      var today by mutableStateOf(sunday)
      val features = startShell(finished) { today }

      today = monday
      waitForIdle()

      assertEquals(
        monday,
        features
          .prewarmRequests()
          .last()
          .inputs.today,
      )
    }

  @Test
  fun `when the shell recomposes with the same inputs then no prewarm is requested`() =
    runCompactUiTest {
      val features = startShell(finished) { sunday }

      (features.app as RecordingFeature).setState(appState.copy(selectedScreen = Screen.STATS))
      waitForIdle()

      assertEquals(emptyList(), features.prewarmRequests())
    }

  @Test
  fun `when a prewarm ends after the date changed then the new date is requested`() =
    runCompactUiTest {
      var today by mutableStateOf(sunday)
      val features = startShell(running) { today }

      today = monday
      waitForIdle()

      assertEquals(emptyList(), features.prewarmRequests())

      (features.habits as RecordingFeature).setState(finished)
      waitForIdle()

      assertEquals(HabitsAction.Cache.RequestPrewarmAllRanges(feedState.journal, inputsB), features.prewarmRequests().last())
    }

  @Test
  fun `when the date returns before the running prewarm ends then nothing else runs`() =
    runCompactUiTest {
      var today by mutableStateOf(sunday)
      val features = startShell(running) { today }

      today = monday
      waitForIdle()
      today = sunday
      waitForIdle()
      (features.habits as RecordingFeature).setState(finished)
      waitForIdle()

      assertEquals(emptyList(), features.prewarmRequests())
    }

  @Test
  fun `when memos empty out during a prewarm then nothing is requested after it`() =
    runCompactUiTest {
      val features = startShell(running) { sunday }

      (features.feed as RecordingFeature).setState(loadedFeed(journal(), AppMode.OFFLINE).copy(journalRevision = 4))
      waitForIdle()
      (features.habits as RecordingFeature).setState(finished)
      waitForIdle()

      assertEquals(emptyList(), features.prewarmRequests())
    }

  @Test
  fun `when a mark is saved then its dialog closes and one prewarm is requested only once the new memos arrive`() =
    assertOnePrewarmAfterAnswer(
      finished.copy(
        singleToggleDay =
          ContributionDay(
            date = sunday,
            count = 0,
            totalHabits = 1,
            completionRatio = 0f,
            habitStatuses = emptyList(),
            day = null,
            inRange = true,
          ),
        singleToggleHabitTag = "water",
        lastSaveId = 1,
        runningSaveId = 1,
      ),
    )

  @Test
  fun `when a mark is saved after its dialog was closed then one prewarm is requested only once the new memos arrive`() =
    assertOnePrewarmAfterAnswer(finished.copy(lastSaveId = 1))

  private fun assertOnePrewarmAfterAnswer(waiting: HabitsState) =
    runCompactUiTest {
      val features = startShell(waiting) { sunday }
      val saved = journal(days = listOf(day("2026-11-29", "exercise", "water")))
      onAllNodesWithTag(StatsTestTags.SINGLE_TOGGLE_DIALOG).assertCountEquals(if (waiting.isSaving) 1 else 0)

      (features.habits as RecordingFeature).setState(testHabitsReducer(HabitsAction.Response.Saved(saveId = 1), waiting).state)
      waitForIdle()

      onNodeWithTag(StatsTestTags.SINGLE_TOGGLE_DIALOG).assertDoesNotExist()
      assertEquals(emptyList(), features.prewarmRequests())

      (features.feed as RecordingFeature).setState(loadedFeed(saved, AppMode.OFFLINE).copy(journalRevision = 4))
      waitForIdle()

      assertEquals(
        listOf(HabitsAction.Cache.RequestPrewarmAllRanges(saved, inputsA.copy(memosRevision = 4))),
        features.prewarmRequests(),
      )
    }

  @Test
  fun `when the sync of a saved mark brings the same memos then one prewarm is requested`() =
    runCompactUiTest {
      val onlineInputs = inputsA.copy(appMode = AppMode.ONLINE)
      val onlineFinished = finished.copy(lastStartedPrewarm = onlineInputs, lastFinishedPrewarm = PrewarmOutcome(onlineInputs, false))
      val syncing = feedState.copy(view = loadedView(feedState.journal, AppMode.ONLINE).copy(state = SyncState.Running))
      val features = testFeatures(appState.copy(appMode = AppMode.ONLINE), syncing, onlineFinished)
      setVibitsAppForTest(features, today = { sunday }, clock = { sunday }, wideLayout = false)
      waitForIdle()
      assertEquals(emptyList(), features.prewarmRequests())
      val feed = features.feed as RecordingFeature
      val habits = features.habits as RecordingFeature
      val saved = journal(days = listOf(day("2026-11-29", "exercise", "water")))
      val written = syncing.copy(view = syncing.view.copy(journal = saved), journalRevision = 4)

      feed.setState(written)
      waitForIdle()
      val request = features.prewarmRequests().single()
      val started = testHabitsReducer(request, onlineFinished).state
      habits.setState(testHabitsReducer(HabitsAction.Cache.PrewarmSucceeded(request.inputs, emptyList()), started).state)
      waitForIdle()
      feed.setState(written.copy(view = written.view.copy(state = SyncState.Idle), lastReadRevision = 4))
      waitForIdle()

      assertEquals(listOf(request), features.prewarmRequests())
    }

  @Test
  fun `when a mark is saved by the real habits feature then the matrix shows it`() =
    withEnglishLocale {
      runCompactUiTest {
        val list = noonUtcMemo("memos/1", "#habits/config\n\nExercise | #habits/exercise | #FF00FF", LocalDate(2026, 11, 2))
        val repository = FakeStatefulMemosRepository(list)
        val bridge = bridgeTo(repository)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val journals = journalsWith(bridge, scope)
        val feed = createFeedFeature(FeedDependencies(journals, { "id" }, FakeClock()), savedDrafts = null)
        val habits = createHabitsFeature(habitsOver(bridge))
        val features = testFeatures(appState.copy(appMode = AppMode.ONLINE), FeedState(), HabitsState())
        journals.enter(AppMode.ONLINE)
        feed.launchIn(scope)
        habits.launchIn(scope)
        try {
          setVibitsAppForTest(
            AppFeatures(
              app = features.app,
              feed = feed,
              habits = habits,
              settings = RecordingFeature(SettingsState()),
              storedSettings = testStoredSettings(),
              journals = journals,
            ),
            today = { sunday },
            clock = { sunday },
            wideLayout = false,
          )
          waitUntil(timeoutMillis = 10_000) { habits.state.value.lastSucceededPrewarmRevision == 1 }
          waitForIdle()
          assertFalse(isMarkShown())

          onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag(StatsTestTags.WEEK_MATRIX))).onLast().performClick()
          onNode(hasClickAction() and hasText("Update")).performClick()
          waitUntil(timeoutMillis = 10_000) { habits.state.value.lastSucceededPrewarmRevision == 2 }
          waitForIdle()

          assertEquals("#habits/daily 2026-11-29\n\n#habits/exercise\n", repository.memos.single { it.name != list.name }.content)
          assertTrue(isMarkShown())
        } finally {
          scope.cancel()
        }
      }
    }

  private fun ComposeUiTest.isMarkShown(): Boolean {
    val pixels = onNodeWithTag(StatsTestTags.WEEK_MATRIX).captureToImage().toPixelMap()
    val habitColor = Color(0xFFFF00FF)
    return (0 until pixels.width).any { x -> (0 until pixels.height).any { y -> pixels[x, y] == habitColor } }
  }

  private fun ComposeUiTest.startShell(
    habitsState: HabitsState,
    today: () -> LocalDate,
  ): AppFeatures {
    val features = testFeatures(appState, feedState, habitsState)
    setVibitsAppForTest(features, today = today, clock = today, wideLayout = false)
    waitForIdle()
    return features
  }

  private fun AppFeatures.prewarmRequests(): List<HabitsAction.Cache.RequestPrewarmAllRanges> =
    (habits as RecordingFeature).actions.filterIsInstance<HabitsAction.Cache.RequestPrewarmAllRanges>()
}
