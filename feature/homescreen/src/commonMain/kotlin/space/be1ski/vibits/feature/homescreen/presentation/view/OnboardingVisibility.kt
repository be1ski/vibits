package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import space.be1ski.vibits.core.platform.mode.AppMode

/** Whether the onboarding covers the app: from the answer of the check in Offline until [end]. */
internal class OnboardingVisibility(
  endedState: MutableState<Boolean>,
) {
  private var ended by endedState
  var isShown by mutableStateOf(false)
    private set

  fun end() {
    ended = true
    isShown = false
  }

  suspend fun update(
    appMode: AppMode,
    shouldShowOnboarding: suspend () -> Boolean,
  ) {
    // Every entry into Offline asks again, after a reset too. A recreated screen starts in Offline and keeps the end
    if (appMode != AppMode.OFFLINE) ended = false
    isShown = appMode == AppMode.OFFLINE && !ended && shouldShowOnboarding()
  }
}

@Composable
internal fun rememberOnboardingVisibility(
  appMode: AppMode,
  shouldShowOnboarding: suspend () -> Boolean,
): OnboardingVisibility {
  // Skip is not stored, so for a recreated screen the check alone would show the onboarding again
  val ended = rememberSaveable { mutableStateOf(false) }
  val visibility = remember { OnboardingVisibility(ended) }
  LaunchedEffect(appMode) { visibility.update(appMode, shouldShowOnboarding) }
  return visibility
}
