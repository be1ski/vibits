package space.be1ski.vibits.feature.homescreen.domain.usecase

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ObserveTodayUseCaseTest {
  private var now = LocalDate(2026, 11, 29)

  private fun TestScope.collectToday(focus: MutableStateFlow<Boolean>): List<LocalDate> {
    val dates = mutableListOf<LocalDate>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      ObserveTodayUseCase({ now }, focus, 1.minutes).collect { dates += it }
    }
    return dates
  }

  @Test
  fun `when started without focus then the date is published and ticks still run`() =
    runTest {
      val focus = MutableStateFlow(false)
      val dates = collectToday(focus)

      assertEquals(listOf(LocalDate(2026, 11, 29)), dates)

      now = LocalDate(2026, 11, 30)
      advanceTimeBy(61.seconds)

      assertEquals(listOf(LocalDate(2026, 11, 29), LocalDate(2026, 11, 30)), dates)
      assertEquals(false, focus.value)
    }

  @Test
  fun `when window regains focus then the date is re-read before the tick`() =
    runTest {
      val focus = MutableStateFlow(true)
      val dates = collectToday(focus)

      focus.value = false
      runCurrent()
      now = LocalDate(2026, 11, 30)
      focus.value = true
      runCurrent()

      assertTrue(currentTime < 60_000)
      assertEquals(listOf(LocalDate(2026, 11, 29), LocalDate(2026, 11, 30)), dates)
    }

  @Test
  fun `when the tick finds the same date then nothing new is published`() =
    runTest {
      val dates = collectToday(MutableStateFlow(true))

      advanceTimeBy(3.minutes)

      assertEquals(listOf(LocalDate(2026, 11, 29)), dates)
    }
}
