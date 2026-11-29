package space.be1ski.vibits.feature.homescreen.domain.usecase

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.datetime.LocalDate
import kotlin.time.Duration

object ObserveTodayUseCase {
  operator fun invoke(
    clock: () -> LocalDate,
    windowFocused: Flow<Boolean>,
    tickInterval: Duration,
  ): Flow<LocalDate> {
    val ticks =
      flow {
        while (true) {
          delay(tickInterval)
          emit(Unit)
        }
      }
    return merge(windowFocused.filter { it }.map {}, ticks)
      .onStart { emit(Unit) }
      .map { clock() }
      .distinctUntilChanged()
  }
}
