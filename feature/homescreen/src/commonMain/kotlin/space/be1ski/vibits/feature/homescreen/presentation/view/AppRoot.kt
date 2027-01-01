package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.platform.theme.rememberSystemDarkTheme
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.homescreen.di.AppDependencies
import space.be1ski.vibits.feature.homescreen.di.AppFeaturesHolder
import space.be1ski.vibits.feature.homescreen.di.AppGraph
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.domain.model.UserPreferences

private val DESKTOP_BREAKPOINT = 900.dp

@Composable
fun AppRoot(
  dependencies: AppDependencies,
  onFeaturesReady: ((AppFeatures) -> Unit)? = null,
  onLanguageApplied: ((AppLanguage) -> Unit)? = null,
) {
  val rootState = rememberAppRootState(dependencies)
  // Those of the graph in use: what they write to ends with it
  var current by remember { mutableStateOf(dependencies) }
  val darkTheme = resolveDarkTheme(rootState.appTheme) { rememberSystemDarkTheme() }
  val onboarding = rememberOnboardingVisibility(rootState.appMode) { current.shouldShowOnboarding() }
  val featuresState =
    rememberFeaturesState(
      modeSelectionDependencies = current.modeSelectionDependencies,
      onboardingDependencies = current.onboardingDependencies,
      featuresHolder = AppGraph.Companion::getFeaturesHolder,
      featuresVersion = rootState.featuresVersion,
      onModeSelected = {
        rootState.featuresVersion++
        rootState.appMode = it
      },
      onOnboardingCompleted = {
        onboarding.end()
        rootState.justFinishedOnboarding = true
      },
    )

  LaunchedEffect(featuresState.app) {
    onFeaturesReady?.invoke(featuresState.app)
  }
  LaunchedEffect(rootState.appLanguage) {
    onLanguageApplied?.invoke(rootState.appLanguage)
  }

  SyncAppMode(featuresState, rootState.appMode) { rootState.appMode = it }

  AppLayout { wideLayout ->
    key(rootState.appLanguage) {
      VibitsTheme(darkTheme = darkTheme, wideLayout = wideLayout) {
        AppContent(
          appMode = rootState.appMode,
          showOnboarding = onboarding.isShown,
          justFinishedOnboarding = rootState.justFinishedOnboarding,
          featuresState = featuresState,
          config = rootState.buildConfig(current),
          callbacks = rootState.buildCallbacks(current) { current = it },
        )
      }
    }
  }
}

// Not BoxWithConstraints: a layout replaced during the measuring keeps the insets from before a rotation. And not the window
// alone: on an iPhone in landscape it is wider than the safe area, the room of the app.
@Composable
internal fun AppLayout(content: @Composable (wideLayout: Boolean) -> Unit) {
  val windowWidth = LocalWindowInfo.current.containerSize.width
  var width by remember { mutableIntStateOf(windowWidth) }
  Box(Modifier.fillMaxSize().onSizeChanged { width = it.width }) {
    content(with(LocalDensity.current) { width.toDp() } >= DESKTOP_BREAKPOINT)
  }
}

internal class AppRootState(
  initialMode: AppMode,
  initialTheme: AppTheme,
  initialLanguage: AppLanguage,
  val currentVersion: String,
) {
  var appMode by mutableStateOf(initialMode)
  var appTheme by mutableStateOf(initialTheme)
  var appLanguage by mutableStateOf(initialLanguage)
  var featuresVersion by mutableIntStateOf(0)
  var justFinishedOnboarding by mutableStateOf(false)

  fun buildConfig(dependencies: AppDependencies) =
    AppContentConfig(
      exportService = dependencies.settingsDependencies.exportService,
      currentVersion = currentVersion,
      getChangelog = dependencies.getChangelog,
      checkForUpdate = dependencies.checkForUpdate,
      appUpdater = dependencies.appUpdater,
    )

  fun buildCallbacks(
    dependencies: AppDependencies,
    onGraphReset: (AppDependencies) -> Unit,
  ) = AppContentCallbacks(
    onHomeScreenShown = { justFinishedOnboarding = false },
    onResetApp = { isComplete ->
      AppGraph.resetGraph()
      val newDependencies = AppGraph.createAppDependencies()
      onGraphReset(newDependencies)
      leaveAfterReset(AppGraph.getFeaturesHolder(), newDependencies.loadPreferences(), isComplete)
      newDependencies.localeProvider.configureLocale(appLanguage)
    },
    onThemeChanged = { appTheme = it },
    onLanguageChanged = {
      dependencies.localeProvider.configureLocale(it)
      appLanguage = it
    },
  )

  /** [preferences] are those a reset that is not complete can have left: then they hold on the mode screen too. */
  fun leaveAfterReset(
    featuresHolder: AppFeaturesHolder,
    preferences: UserPreferences,
    isComplete: Boolean,
  ) {
    appLanguage = preferences.language
    appTheme = preferences.theme
    featuresHolder.isResetFailed = !isComplete
    featuresVersion++
    appMode = AppMode.NOT_SELECTED
  }
}

@Composable
private fun rememberAppRootState(dependencies: AppDependencies): AppRootState {
  val initialPrefs = remember { dependencies.loadPreferences() }
  val currentVersion = remember { dependencies.loadAppDetails().version }
  remember { dependencies.localeProvider.configureLocale(initialPrefs.language) }
  return remember {
    AppRootState(
      initialMode = dependencies.fixInvalidOnlineMode(),
      initialTheme = initialPrefs.theme,
      initialLanguage = initialPrefs.language,
      currentVersion = currentVersion,
    )
  }
}

@Composable
internal fun resolveDarkTheme(
  theme: AppTheme,
  systemDarkTheme: @Composable () -> Boolean,
): Boolean =
  when (theme) {
    AppTheme.SYSTEM -> systemDarkTheme()
    AppTheme.LIGHT -> false
    AppTheme.DARK -> true
  }
