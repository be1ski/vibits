package space.be1ski.vibits.feature.onboarding.di

import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.elm.FeatureImpl
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingCompletionEffectHandler
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingEffect
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingEffectHandler
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingPresetsEffectHandler
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingSetupEffectHandler
import space.be1ski.vibits.feature.onboarding.presentation.reducer.onboardingReducer
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingState

fun createOnboardingFeature(
  dependencies: OnboardingDependencies,
  initialState: OnboardingState = OnboardingState(),
): Feature<OnboardingAction, OnboardingState, OnboardingEffect.Command, OnboardingEffect.Notification> =
  FeatureImpl(
    name = "onboarding",
    initialState = initialState,
    reducer = onboardingReducer,
    effectHandler =
      OnboardingEffectHandler(
        presetsHandler =
          OnboardingPresetsEffectHandler(
            getHabitPresets = dependencies.getHabitPresets,
          ),
        setupHandler =
          OnboardingSetupEffectHandler(
            createFirstHabit = dependencies.createFirstHabit,
            createFirstCheckIn = dependencies.createFirstCheckIn,
          ),
        completionHandler =
          OnboardingCompletionEffectHandler(
            markOnboardingCompleted = dependencies.markOnboardingCompleted,
          ),
      ),
  )
