package space.be1ski.vibits.feature.homescreen.di

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import space.be1ski.vibits.core.platform.app.AppDetails
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.feature.feed.di.FeedDependencies
import space.be1ski.vibits.feature.feed.di.createFeedFeature
import space.be1ski.vibits.feature.habits.di.HabitsDependencies
import space.be1ski.vibits.feature.habits.di.createHabitsFeature
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.StoredSettings
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.mode.domain.usecase.LearnOnlineAccountUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.LoadAppModeUseCase
import space.be1ski.vibits.feature.settings.di.SettingsDependencies
import space.be1ski.vibits.feature.settings.di.createSettingsFeature
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SavePostsTimeRangeTabUseCase

/**
 * Factory for creating and launching all application TEA features.
 * Extracted from DI graph to keep graph clean of business logic.
 */
@Suppress("LongParameterList")
@Inject
class AppFeaturesFactory(
  private val loadPreferences: LoadPreferencesUseCase,
  private val loadAppMode: LoadAppModeUseCase,
  private val savePostsTimeRangeTab: SavePostsTimeRangeTabUseCase,
  private val feedDependencies: FeedDependencies,
  private val habitsDependencies: HabitsDependencies,
  private val settingsDependencies: SettingsDependencies,
  private val learnOnlineAccount: LearnOnlineAccountUseCase,
  private val storedSettings: StoredSettings,
  private val journals: Journals,
) {
  fun create(
    scope: CoroutineScope,
    appDetails: AppDetails,
    savedDrafts: String?,
  ): AppFeatures {
    val initialMode = loadAppMode()
    // First of all: the features of another mode can have left its journal in place
    journals.enter(initialMode)

    val appFeature =
      createAppFeature(
        savePostsTimeRangeTab = savePostsTimeRangeTab,
        initialMode = initialMode,
        currentDate = currentLocalDate(),
        initialPrefs = loadPreferences(),
      )
    val feedFeature = createFeedFeature(feedDependencies, savedDrafts)
    val habitsFeature = createHabitsFeature(habitsDependencies)
    val settingsFeature =
      createSettingsFeature(
        dependencies = settingsDependencies,
        initialMode = initialMode,
        appDetails = appDetails,
      )

    appFeature.launchIn(scope)
    feedFeature.launchIn(scope)
    habitsFeature.launchIn(scope)
    settingsFeature.launchIn(scope)
    if (initialMode == AppMode.ONLINE) scope.launch { learnOnlineAccount() }

    return AppFeatures(
      app = appFeature,
      feed = feedFeature,
      habits = habitsFeature,
      settings = settingsFeature,
      storedSettings = storedSettings,
      journals = journals,
    )
  }
}
