package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class RememberTodayTest {
  private val december1 = LocalDate(2026, 12, 1)
  private val december2 = LocalDate(2026, 12, 2)

  @Test
  fun `when the lifecycle resumes again then the date is re-read before the tick`() =
    runCompactUiTest {
      var now = december1
      val owner = TestLifecycleOwner()
      val recording = recordToday(owner) { now }
      assertEquals(listOf(december1), recording.applied)

      moveTo(owner, Lifecycle.State.STARTED)
      now = december2
      moveTo(owner, Lifecycle.State.RESUMED)

      assertEquals(listOf(december1, december2), recording.applied)
      assertTrue(mainClock.currentTime < 10_000, "virtual time ${mainClock.currentTime} ms")
    }

  @Test
  fun `when the lifecycle resumes with the same date then the clock is read and nothing new is published`() =
    runCompactUiTest {
      val owner = TestLifecycleOwner()
      val recording = recordToday(owner) { december1 }
      val readsBeforeResume = recording.clockReads

      moveTo(owner, Lifecycle.State.STARTED)
      moveTo(owner, Lifecycle.State.RESUMED)

      assertTrue(recording.clockReads > readsBeforeResume, "clock reads ${recording.clockReads}, before resume $readsBeforeResume")
      assertEquals(listOf(december1), recording.applied)
    }

  private class Recording {
    var clockReads = 0
    val applied = mutableListOf<LocalDate>()
  }

  private fun ComposeUiTest.recordToday(
    owner: LifecycleOwner,
    clock: () -> LocalDate,
  ): Recording {
    mainClock.autoAdvance = false
    val recording = Recording()
    val countingClock = {
      recording.clockReads++
      clock()
    }
    setContent {
      CompositionLocalProvider(LocalLifecycleOwner provides owner) {
        val today = rememberToday(countingClock)
        SideEffect { recording.applied += today }
      }
    }
    mainClock.advanceTimeByFrame()
    return recording
  }

  private fun ComposeUiTest.moveTo(
    owner: TestLifecycleOwner,
    state: Lifecycle.State,
  ) {
    runOnUiThread { owner.lifecycle.currentState = state }
    mainClock.advanceTimeByFrame()
  }

  private class TestLifecycleOwner : LifecycleOwner {
    override val lifecycle: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)

    init {
      lifecycle.currentState = Lifecycle.State.RESUMED
    }
  }
}
