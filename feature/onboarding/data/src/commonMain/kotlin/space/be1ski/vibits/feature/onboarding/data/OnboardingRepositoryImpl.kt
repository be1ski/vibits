package space.be1ski.vibits.feature.onboarding.data

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.first
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.onboarding.domain.model.HabitPreset
import space.be1ski.vibits.feature.onboarding.domain.repository.OnboardingRepository
import space.be1ski.vibits.feature.onboarding.domain.repository.OnboardingStore

private const val TAG = "Onboarding"

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class OnboardingRepositoryImpl(
  private val onboardingStore: OnboardingStore,
  private val presetsDataSource: HabitPresetsDataSource,
  private val journals: Journals,
) : OnboardingRepository {
  override suspend fun isOnboardingCompleted(): Boolean {
    val completed = onboardingStore.isOnboardingCompleted()
    Log.d(TAG, "isOnboardingCompleted() = $completed")
    return completed
  }

  override suspend fun markOnboardingCompleted() {
    Log.i(TAG, "markOnboardingCompleted()")
    onboardingStore.markOnboardingCompleted()
  }

  override suspend fun getHabitPresets(): List<HabitPreset> {
    val presets = presetsDataSource.getPresets()
    Log.d(TAG, "getHabitPresets() = ${presets.size} presets")
    return presets
  }

  override suspend fun hasHabitsConfig(): Boolean {
    // The journal of another mode can still be the current one
    val journal = journals.current.first { it.view.value.owner == OFFLINE_OWNER }
    // Also waits behind the first habit of a screen that was replaced while the habit was being written
    journal.synchronize()
    val offline = journal.view.first { it.loaded || it.state == SyncState.Unreadable }
    val hasConfig = !offline.loaded || offline.journal.lists.isNotEmpty()
    Log.d(TAG, "hasHabitsConfig() = $hasConfig")
    return hasConfig
  }
}
