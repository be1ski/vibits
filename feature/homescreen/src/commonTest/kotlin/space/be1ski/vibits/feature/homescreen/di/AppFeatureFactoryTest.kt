package space.be1ski.vibits.feature.homescreen.di

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.model.UserPreferences
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.SavePostsTimeRangeTabUseCase
import kotlin.test.Test
import kotlin.test.assertEquals

class AppFeatureFactoryTest {
  @Test
  fun `when app feature is created from stored prefs then it opens habits weeks on today and restores the posts tab`() {
    val state =
      createAppFeature(
        SavePostsTimeRangeTabUseCase(FakePreferencesRepository()),
        AppMode.OFFLINE,
        LocalDate(2026, 11, 30),
        UserPreferences(postsTimeRangeTab = TimeRangeTab.MONTHS),
      ).state.value

    assertEquals(Screen.HABITS, state.selectedScreen)
    assertEquals(TimeRangeTab.WEEKS, state.habitsTimeRangeTab)
    assertEquals(LocalDate(2026, 11, 30), state.periodStartDate)
    assertEquals(TimeRangeTab.MONTHS, state.postsTimeRangeTab)
  }
}
