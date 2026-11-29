package space.be1ski.vibits.feature.settings.domain.usecase

import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.model.UserPreferences
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import kotlin.test.Test
import kotlin.test.assertEquals

class SavePostsTimeRangeTabUseCaseTest {
  @Test
  fun `when save then updates postsTimeRangeTab`() {
    val repository = FakePreferencesRepository()
    val useCase = SavePostsTimeRangeTabUseCase(repository)

    useCase(TimeRangeTab.QUARTERS)

    assertEquals(TimeRangeTab.QUARTERS, repository.stored.postsTimeRangeTab)
  }

  @Test
  fun `when save then preserves other preferences`() {
    val initialPrefs =
      UserPreferences(
        postsTimeRangeTab = TimeRangeTab.MONTHS,
        theme = AppTheme.DARK,
        language = AppLanguage.RUSSIAN,
      )
    val repository = FakePreferencesRepository(initialPrefs)
    val useCase = SavePostsTimeRangeTabUseCase(repository)

    useCase(TimeRangeTab.YEARS)

    assertEquals(TimeRangeTab.YEARS, repository.stored.postsTimeRangeTab)
    assertEquals(AppTheme.DARK, repository.stored.theme)
    assertEquals(AppLanguage.RUSSIAN, repository.stored.language)
  }
}
