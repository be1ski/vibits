package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.homescreen.domain.usecase.ObserveTodayUseCase
import kotlin.time.Duration.Companion.minutes

@Composable
internal fun rememberToday(clock: () -> LocalDate): LocalDate {
  val windowInfo = LocalWindowInfo.current
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val today =
    remember(windowInfo, lifecycle, clock) {
      val windowFocused =
        merge(
          snapshotFlow { windowInfo.isWindowFocused },
          // Compose Web 1.12.2 never updates isWindowFocused; RESUMED (window focus on Web) is what re-reads the date there.
          lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.RESUMED) },
        )
      ObserveTodayUseCase(clock, windowFocused, 1.minutes)
    }
  return today.collectAsState(initial = clock()).value
}
