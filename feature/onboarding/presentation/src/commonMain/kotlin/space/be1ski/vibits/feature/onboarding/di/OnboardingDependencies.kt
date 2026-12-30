package space.be1ski.vibits.feature.onboarding.di

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.feature.onboarding.domain.usecase.CreateFirstCheckInUseCase
import space.be1ski.vibits.feature.onboarding.domain.usecase.CreateFirstHabitUseCase
import space.be1ski.vibits.feature.onboarding.domain.usecase.GetHabitPresetsUseCase
import space.be1ski.vibits.feature.onboarding.domain.usecase.MarkOnboardingCompletedUseCase

@Inject
class OnboardingDependencies(
  val createFirstHabit: CreateFirstHabitUseCase,
  val createFirstCheckIn: CreateFirstCheckInUseCase,
  val markOnboardingCompleted: MarkOnboardingCompletedUseCase,
  val getHabitPresets: GetHabitPresetsUseCase,
)
