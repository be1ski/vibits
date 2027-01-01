package space.be1ski.vibits.feature.homescreen.di

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import space.be1ski.vibits.core.platform.app.AppDetails
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.feature.habits.di.HabitsDependencies
import space.be1ski.vibits.feature.habits.di.createHabitsFeature
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.JournalOwners
import space.be1ski.vibits.feature.memos.di.MemosDependencies
import space.be1ski.vibits.feature.memos.di.createMemosFeature
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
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
  private val memosDependencies: MemosDependencies,
  private val habitsDependencies: HabitsDependencies,
  private val settingsDependencies: SettingsDependencies,
  private val learnOnlineAccount: LearnOnlineAccountUseCase,
  private val memosJournal: MemosJournal,
) {
  fun create(
    scope: CoroutineScope,
    appDetails: AppDetails,
    savedDrafts: String?,
  ): AppFeatures {
    val initialPrefs = loadPreferences()
    val initialMode = loadAppMode()

    val appFeature =
      createAppFeature(
        savePostsTimeRangeTab = savePostsTimeRangeTab,
        initialMode = initialMode,
        currentDate = currentLocalDate(),
        initialPrefs = initialPrefs,
      )

    val memosFeature =
      createMemosFeature(
        dependencies = memosDependencies,
        appMode = initialMode,
        savedDrafts = savedDrafts,
      )

    val habitsFeature =
      createHabitsFeature(
        dependencies = habitsDependencies,
        onRefresh = {
          memosFeature.send(MemosAction.Loading.RefreshMemos)
          memosFeature.send(MemosAction.Sync.StartSync)
        },
      )

    val settingsFeature =
      createSettingsFeature(
        dependencies = settingsDependencies,
        initialMode = initialMode,
        appDetails = appDetails,
      )

    appFeature.launchIn(scope)
    memosFeature.launchIn(scope)
    habitsFeature.launchIn(scope)
    settingsFeature.launchIn(scope)
    val isAccountAsked = MutableStateFlow(false)
    if (initialMode == AppMode.ONLINE) {
      scope.launch {
        learnOnlineAccount()
        isAccountAsked.value = true
      }
    }

    return AppFeatures(
      app = appFeature,
      memos = memosFeature,
      habits = habitsFeature,
      settings = settingsFeature,
      loadPreferences = loadPreferences,
      owners = JournalOwners(memosJournal::ownerIn, isAccountAsked),
    )
  }
}
