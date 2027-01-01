package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.homescreen.di.AppFeaturesHolder
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.mode.di.ModeSelectionDependencies
import space.be1ski.vibits.feature.mode.di.createModeSelectionFeature
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import space.be1ski.vibits.feature.onboarding.di.OnboardingDependencies
import space.be1ski.vibits.feature.onboarding.di.createOnboardingFeature
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.onboarding.presentation.effect.OnboardingEffect
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingState

private const val DRAFTS_KEY = "memo_drafts"

/** @property isCatchingUp true until [app] has heard of what changed in the stores while no screen was there */
internal data class FeaturesState(
  val modeSelection: Feature<ModeSelectionAction, ModeSelectionState, ModeSelectionEffect.Command, ModeSelectionEffect.Notification>,
  val onboarding: Feature<OnboardingAction, OnboardingState, OnboardingEffect.Command, OnboardingEffect.Notification>,
  val app: AppFeatures,
  val isCatchingUp: MutableState<Boolean>,
)

/** [featuresHolder] is asked again for every [featuresVersion], because a reset replaces the graph and the holder with it. */
@Composable
internal fun rememberFeaturesState(
  modeSelectionDependencies: ModeSelectionDependencies,
  onboardingDependencies: OnboardingDependencies,
  featuresHolder: () -> AppFeaturesHolder,
  featuresVersion: Int,
  onModeSelected: (AppMode) -> Unit,
  onOnboardingCompleted: () -> Unit,
): FeaturesState {
  val modeSelectionFeature =
    key(featuresVersion) {
      rememberModeSelectionFeature(modeSelectionDependencies, featuresHolder) { mode ->
        featuresHolder().release()
        onModeSelected(mode)
      }
    }
  val appFeatures = rememberAppFeatures(featuresHolder, featuresVersion)
  val isCatchingUp = remember(appFeatures) { mutableStateOf(featuresHolder().isBehindStores()) }
  val onboardingFeature =
    key(featuresVersion) {
      rememberOnboardingFeature(onboardingDependencies, appFeatures, onOnboardingCompleted)
    }

  return FeaturesState(modeSelectionFeature, onboardingFeature, appFeatures, isCatchingUp)
}

/** Keeps the unsaved texts in the saved instance state, for the case that the system kills the process. */
@Composable
private fun rememberAppFeatures(
  featuresHolder: () -> AppFeaturesHolder,
  featuresVersion: Int,
): AppFeatures {
  val registry = LocalSaveableStateRegistry.current
  val features =
    remember(registry, featuresVersion) {
      // Taken out even if the features exist and ignore it: the registry would save an unread value again
      val savedDrafts = registry?.consumeRestored(DRAFTS_KEY) as? String
      featuresHolder().current(savedDrafts)
    }
  DisposableEffect(registry) {
    // Not from [features]: after a release or a reset they are stopped but still have their last text
    val entry = registry?.registerProvider(DRAFTS_KEY) { featuresHolder().saveDrafts() }
    onDispose { entry?.unregister() }
  }
  return features
}

@Composable
private fun rememberModeSelectionFeature(
  dependencies: ModeSelectionDependencies,
  featuresHolder: () -> AppFeaturesHolder,
  onModeSelected: (AppMode) -> Unit,
): Feature<ModeSelectionAction, ModeSelectionState, ModeSelectionEffect.Command, ModeSelectionEffect.Notification> {
  val feature =
    remember {
      createModeSelectionFeature(dependencies, ModeSelectionState(isResetFailed = featuresHolder().isResetFailed))
    }
  val scope = rememberCoroutineScope()
  LaunchedEffect(feature) { feature.launchIn(scope) }
  LaunchedEffect(feature) {
    feature.notifications.collect { notification ->
      when (notification) {
        is ModeSelectionEffect.Notification.ModeSelected -> onModeSelected(notification.mode)
      }
    }
  }
  return feature
}

@Composable
private fun rememberOnboardingFeature(
  dependencies: OnboardingDependencies,
  features: AppFeatures,
  onOnboardingCompleted: () -> Unit,
): Feature<OnboardingAction, OnboardingState, OnboardingEffect.Command, OnboardingEffect.Notification> {
  val feature =
    remember {
      createOnboardingFeature(dependencies)
    }
  val scope = rememberCoroutineScope()
  LaunchedEffect(feature) { feature.launchIn(scope) }
  ObserveOnboardingNotifications(feature, features, onOnboardingCompleted)
  return feature
}
