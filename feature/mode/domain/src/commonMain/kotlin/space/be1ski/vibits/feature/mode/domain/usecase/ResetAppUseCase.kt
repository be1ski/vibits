package space.be1ski.vibits.feature.mode.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.memos.domain.repository.MemoStorageManager
import space.be1ski.vibits.feature.mode.domain.model.ResetResult
import space.be1ski.vibits.feature.mode.domain.repository.AppModeRepository
import space.be1ski.vibits.feature.onboarding.domain.repository.OnboardingStore
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.model.UserPreferences
import space.be1ski.vibits.feature.settings.domain.repository.PreferencesRepository

private const val TAG = "ResetApp"

/** The mode goes first: without one every way on leads to the mode screen, and no screen of the mode that was left takes a change. */
@Inject
class ResetAppUseCase(
  private val appModeRepository: AppModeRepository,
  private val memoStorageManager: MemoStorageManager,
  private val forgetConnection: ForgetConnectionUseCase,
  private val preferencesRepository: PreferencesRepository,
  private val onboardingStore: OnboardingStore,
) {
  /** @param everything the offline data too */
  suspend operator fun invoke(everything: Boolean): ResetResult {
    runSuspendCatching { appModeRepository.forgetMode() }
      .onFailure { Log.e(TAG, "The mode stays: ${it.logName()}") }
      .getOrElse { return ResetResult.MODE_KEPT }

    return runSuspendCatching {
      if (everything) memoStorageManager.clearAll()
      forgetConnection()
      preferencesRepository.save(UserPreferences(TimeRangeTab.WEEKS))
      onboardingStore.reset()
      ResetResult.COMPLETE
    }.onFailure { Log.e(TAG, "Something is left: ${it.logName()}") }
      .getOrDefault(ResetResult.INCOMPLETE)
  }
}
