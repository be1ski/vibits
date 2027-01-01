package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.celebration.CELEBRATION_OVERLAY_TEST_TAG
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

@OptIn(ExperimentalTestApi::class)
class OnboardingCelebrationUiTest {
  @Test
  fun `when the home screen is entered again after onboarding then the complete day is not celebrated again`() =
    runCompactUiTest {
      val today = currentLocalDate()
      val records =
        journal(
          lists = listOf(habitList(noon("$today"), "exercise" to "Exercise", id = "config")),
          days = listOf(day("$today", "exercise")),
        )
      val features =
        testFeatures(
          AppState(appMode = AppMode.OFFLINE, periodStartDate = today),
          loadedFeed(records, AppMode.OFFLINE),
          HabitsState(),
        )
      var justFinishedOnboarding by mutableStateOf(true)
      var language by mutableStateOf(AppLanguage.ENGLISH)
      // An idle wait would play the whole animation before the test sees it.
      mainClock.autoAdvance = false
      setContent {
        key(language) {
          VibitsTheme(darkTheme = false, wideLayout = false) {
            AppContentForTest(
              appMode = AppMode.OFFLINE,
              features = features,
              justFinishedOnboarding = justFinishedOnboarding,
              onHomeScreenShown = { justFinishedOnboarding = false },
            )
          }
        }
      }
      waitForCelebration(timeoutMillis = LOTTIE_LOAD_TIMEOUT_MS)
      mainClock.advanceTimeBy(10_000)
      assertFalse(isCelebrating())

      language = AppLanguage.RUSSIAN
      assertFailsWith<ComposeTimeoutException> { waitForCelebration(timeoutMillis = 2000) }
    }

  private fun ComposeUiTest.waitForCelebration(timeoutMillis: Long) =
    waitUntil(timeoutMillis = timeoutMillis) {
      mainClock.advanceTimeByFrame()
      isCelebrating()
    }

  private fun ComposeUiTest.isCelebrating() = onAllNodesWithTag(CELEBRATION_OVERLAY_TEST_TAG).fetchSemanticsNodes().isNotEmpty()
}
