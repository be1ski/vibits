package space.be1ski.vibits.feature.onboarding.domain.repository

import space.be1ski.vibits.feature.onboarding.domain.model.HabitPreset

interface OnboardingRepository {
  suspend fun isOnboardingCompleted(): Boolean

  suspend fun markOnboardingCompleted()

  suspend fun getHabitPresets(): List<HabitPreset>

  /** Answers once the journal of Offline was read. One that cannot be read counts as having a list. */
  suspend fun hasHabitsConfig(): Boolean
}
