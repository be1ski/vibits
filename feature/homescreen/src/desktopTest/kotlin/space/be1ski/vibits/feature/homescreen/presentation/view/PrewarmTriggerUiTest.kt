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
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.feature.habits.di.createHabitsFeature
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmOutcome
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.homescreen.di.bridgeTo
import space.be1ski.vibits.feature.homescreen.di.habitsOver
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.testHabitsReducer
import space.be1ski.vibits.feature.homescreen.presentation.testOwners
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.reducer.memosReducer
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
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
  private val memosState =
    loadedFeed(journal(days = listOf(day("2026-11-29", "exercise"))), AppMode.OFFLINE).copy(memosRevision = 3)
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

      assertEquals(HabitsAction.Cache.RequestPrewarmAllRanges(memosState.journal, inputsB), features.prewarmRequests().last())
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

      (features.memos as RecordingFeature).setState(loadedFeed(journal(), AppMode.OFFLINE).copy(memosRevision = 4))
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

      (features.memos as RecordingFeature).setState(
        loadedFeed(saved, AppMode.OFFLINE).copy(memosRevision = 4),
      )
      waitForIdle()

      assertEquals(
        listOf(HabitsAction.Cache.RequestPrewarmAllRanges(saved, inputsA.copy(memosRevision = 4))),
        features.prewarmRequests(),
      )
    }

  @Test
  fun `when the sync of a saved mark brings the same memos then one prewarm is requested`() =
    runCompactUiTest {
      val features = startShell(finished) { sunday }
      val memos = features.memos as RecordingFeature
      val habits = features.habits as RecordingFeature
      val saved = loadedFeed(journal(days = listOf(day("2026-11-29", "exercise", "water"))), AppMode.ONLINE).memos
      val online = memosState.copy(isOfflineMode = false, isSyncing = true)

      memos.setState(memosReducer(MemosAction.Loading.MemosLoaded(saved), online).state)
      waitForIdle()
      val request = features.prewarmRequests().single()
      val started = testHabitsReducer(request, finished).state
      habits.setState(testHabitsReducer(HabitsAction.Cache.PrewarmSucceeded(request.inputs, emptyList()), started).state)
      waitForIdle()
      memos.setState(memosReducer(MemosAction.Sync.SyncCompleted(saved, emptyList()), memos.state.value).state)
      waitForIdle()
      assertFalse(memos.state.value.isSyncing)

      assertEquals(listOf(request), features.prewarmRequests())
    }

  @Test
  fun `when a mark is saved by the real habits feature then the matrix shows it`() =
    withEnglishLocale {
      runCompactUiTest {
        val list = HabitList("1", moment("2026-11-02T12:00:00Z"), listOf(Habit("exercise", "Exercise", "#FF00FF")))
        val before = loadedFeed(journal(lists = listOf(list)), AppMode.OFFLINE).copy(memosRevision = 1)
        val savedJournal = journal(lists = listOf(list), days = listOf(day("2026-11-29", "exercise")))
        val after = loadedFeed(savedJournal, AppMode.OFFLINE).copy(memosRevision = 2)
        val repository =
          FakeMemosRepository().apply {
            cachedMemosResult = before.memos
            createMemoResult = Result.success(after.memos.single { it.name == "memos/2026-11-29" })
          }
        val features = testFeatures(appState, before, HabitsState())
        val memos = features.memos as RecordingFeature
        val habits =
          createHabitsFeature(
            habitsOver(bridgeTo(repository)),
            onRefresh = { memos.setState(after) },
          )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        habits.launchIn(scope)
        try {
          setVibitsAppForTest(
            AppFeatures(
              app = features.app,
              memos = memos,
              habits = habits,
              settings = RecordingFeature(SettingsState()),
              loadPreferences = LoadPreferencesUseCase(FakePreferencesRepository()),
              owners = testOwners,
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

          assertEquals("#habits/daily 2026-11-29\n\n#habits/exercise\n", repository.lastCreatedContent)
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
    val features = testFeatures(appState, memosState, habitsState)
    setVibitsAppForTest(features, today = today, clock = today, wideLayout = false)
    waitForIdle()
    return features
  }

  private fun AppFeatures.prewarmRequests(): List<HabitsAction.Cache.RequestPrewarmAllRanges> =
    (habits as RecordingFeature).actions.filterIsInstance<HabitsAction.Cache.RequestPrewarmAllRanges>()
}
