package space.be1ski.vibits.feature.settings.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.repository.PreferencesRepository

@Inject
class SavePostsTimeRangeTabUseCase(
  private val preferencesRepository: PreferencesRepository,
) {
  operator fun invoke(timeRangeTab: TimeRangeTab) {
    preferencesRepository.save(preferencesRepository.load().copy(postsTimeRangeTab = timeRangeTab))
  }
}
