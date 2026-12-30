package space.be1ski.vibits.feature.mode.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.mode.domain.repository.AppModeRepository
import space.be1ski.vibits.feature.onboarding.domain.repository.OnboardingStore
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.model.UserPreferences
import space.be1ski.vibits.feature.settings.domain.repository.PreferencesRepository
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations

@Inject
class ResetAppUseCase(
  private val appModeRepository: AppModeRepository,
  private val credentialsRepository: CredentialsRepository,
  private val preferencesRepository: PreferencesRepository,
  private val onboardingStore: OnboardingStore,
  private val offlineFirstMemoOperations: OfflineFirstMemoOperations,
) {
  suspend operator fun invoke() {
    // Online data first: if clearing it fails, credentials, preferences, mode and onboarding stay as they were.
    offlineFirstMemoOperations.clearOnlineData(afterwards = { credentialsRepository.save(Credentials(baseUrl = "", token = "")) })
    preferencesRepository.save(UserPreferences(TimeRangeTab.WEEKS))
    appModeRepository.saveMode(AppMode.NOT_SELECTED)
    onboardingStore.reset()
  }
}
