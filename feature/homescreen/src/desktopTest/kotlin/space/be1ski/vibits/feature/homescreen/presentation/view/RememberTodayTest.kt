package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
      val recorded = recordToday(owner) { now }
      assertEquals(december1, recorded())

      moveTo(owner, Lifecycle.State.STARTED)
      now = december2
      moveTo(owner, Lifecycle.State.RESUMED)

      assertEquals(december2, recorded())
      assertTrue(mainClock.currentTime < 10_000, "virtual time ${mainClock.currentTime} ms")
    }

  @Test
  fun `when the lifecycle resumes with the same date then the value stays`() =
    runCompactUiTest {
      val owner = TestLifecycleOwner()
      val recorded = recordToday(owner) { december1 }

      moveTo(owner, Lifecycle.State.STARTED)
      moveTo(owner, Lifecycle.State.RESUMED)

      assertEquals(december1, recorded())
    }

  private fun ComposeUiTest.recordToday(
    owner: LifecycleOwner,
    clock: () -> LocalDate,
  ): () -> LocalDate? {
    mainClock.autoAdvance = false
    var today by mutableStateOf<LocalDate?>(null)
    setContent {
      CompositionLocalProvider(LocalLifecycleOwner provides owner) {
        today = rememberToday(clock)
      }
    }
    mainClock.advanceTimeByFrame()
    return { today }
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
