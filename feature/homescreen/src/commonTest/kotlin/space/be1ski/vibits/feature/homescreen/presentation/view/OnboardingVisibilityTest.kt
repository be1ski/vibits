package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import space.be1ski.vibits.core.platform.mode.AppMode
import kotlin.test.Test
import kotlin.test.assertTrue

class OnboardingVisibilityTest {
  @Test
  fun `when a check was cancelled by a recreation then the next screen asks again`() =
    runTest {
      val savedEnd = mutableStateOf(false)
      val cancelled = launch { OnboardingVisibility(savedEnd).update(AppMode.OFFLINE) { awaitCancellation() } }
      yield()
      cancelled.cancelAndJoin()
      val next = OnboardingVisibility(savedEnd)

      next.update(AppMode.OFFLINE) { true }

      assertTrue(next.isShown)
    }
}
