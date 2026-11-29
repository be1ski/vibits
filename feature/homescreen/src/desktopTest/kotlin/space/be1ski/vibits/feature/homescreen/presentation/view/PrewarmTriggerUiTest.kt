package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmOutcome
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import kotlin.test.Test
import kotlin.test.assertEquals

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
    MemosState(
      memos = listOf(Memo(name = "memos/1", content = "#habits/daily 2026-11-29\n\n#habits/exercise")),
      initialDataLoaded = true,
      memosRevision = 3,
    )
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

      assertEquals(HabitsAction.Cache.RequestPrewarmAllRanges(memosState.memos, inputsB), features.prewarmRequests().last())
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

      (features.memos as RecordingFeature).setState(MemosState(initialDataLoaded = true, memosRevision = 4))
      waitForIdle()
      (features.habits as RecordingFeature).setState(finished)
      waitForIdle()

      assertEquals(emptyList(), features.prewarmRequests())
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
