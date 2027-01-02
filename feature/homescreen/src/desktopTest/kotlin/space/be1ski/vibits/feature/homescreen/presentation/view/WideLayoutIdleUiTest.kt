package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.test.journal
import kotlin.test.Test
import kotlin.test.assertEquals

private const val FRAME_NANOS = 50_000_000L
private const val MAX_FRAMES_TO_SETTLE = 200
private const val OBSERVED_FRAMES = 20

/** The UI test clock stops endless animations, so this test draws the frames itself. */
class WideLayoutIdleUiTest {
  private val today = LocalDate(2026, 12, 30)

  @Test
  fun `when nothing refreshes then the wide layout asks for no frames`() = assertEquals(0, framesAsked(SyncState.Idle))

  @Test
  fun `when the journal loads then the refresh icon keeps asking for frames`() =
    assertEquals(OBSERVED_FRAMES, framesAsked(SyncState.Running))

  private fun framesAsked(state: SyncState): Int {
    val features =
      testFeatures(
        appState = AppState(appMode = AppMode.OFFLINE, periodStartDate = today, selectedScreen = Screen.FEED),
        feedState = FeedState(view = loadedView(journal(), AppMode.OFFLINE).copy(state = state)),
        habitsState = HabitsState(),
      )
    val scene = ImageComposeScene(1000, 700, Density(1f)) { VibitsAppForTest(features, today, { today }, wideLayout = true) }
    return scene.use {
      var time = 0L

      fun drawFrame() {
        scene.render(time)
        time += FRAME_NANOS
      }

      drawFrame()
      var settling = 1
      while (scene.hasInvalidations() && settling++ < MAX_FRAMES_TO_SETTLE) drawFrame()
      (1..OBSERVED_FRAMES).count { scene.hasInvalidations().also { drawFrame() } }
    }
  }
}
