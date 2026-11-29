package space.be1ski.vibits.feature.onboarding.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.onboarding.domain.repository.OnboardingRepository

private const val TAG = "ShouldShowOnboarding"

@Inject
class ShouldShowOnboardingUseCase(
  private val onboardingRepository: OnboardingRepository,
) {
  suspend operator fun invoke(): Boolean {
    if (onboardingRepository.isOnboardingCompleted()) return false
    return runSuspendCatching { !onboardingRepository.hasHabitsConfig() }
      .getOrElse { error ->
        Log.e(TAG, "Cannot read memos to check for a habits config, so onboarding is skipped", error)
        false
      }
  }
}
