package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.homescreen.domain.usecase.ObserveTodayUseCase
import kotlin.time.Duration.Companion.minutes

@Composable
internal fun rememberToday(clock: () -> LocalDate): LocalDate {
  val windowInfo = LocalWindowInfo.current
  val today =
    remember(windowInfo, clock) {
      ObserveTodayUseCase(clock, snapshotFlow { windowInfo.isWindowFocused }, 1.minutes)
    }
  return today.collectAsState(initial = clock()).value
}
