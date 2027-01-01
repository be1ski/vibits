package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.coroutines.flow.StateFlow
import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.homescreen.presentation.effect.AppEffect
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState

class AppFeatures internal constructor(
  val app: Feature<AppAction, AppState, AppEffect, Nothing>,
  val memos: Feature<MemosAction, MemosState, MemosEffect, Nothing>,
  val habits: Feature<HabitsAction, HabitsState, HabitsEffect, Nothing>,
  val settings: Feature<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification>,
  private val loadPreferences: LoadPreferencesUseCase,
  val owners: JournalOwners,
) {
  fun openSettings() {
    val memosState = memos.state.value
    val preferences = loadPreferences()
    settings.send(
      SettingsAction.Dialog.Open(
        baseUrl = memosState.baseUrl,
        token = memosState.token,
        appMode = app.state.value.appMode,
        language = preferences.language,
        theme = preferences.theme,
        syncDebounceSeconds = preferences.memosAutoSyncDebounceDuration.inWholeSeconds.toInt(),
        meta = null,
        isOtherData = false,
      ),
    )
  }

  /** Shows [screen] in place of open Settings, unless they are busy. */
  fun selectScreen(screen: Screen) {
    if (settings.state.value.isBusy) return
    settings.send(SettingsAction.Dialog.Dismiss)
    app.send(AppAction.Navigation.SelectScreen(screen))
  }
}

/** Whose journal the screens show. */
class JournalOwners(
  val ownerIn: (AppMode) -> String?,
  /** Turns true when the start has asked the server for an unknown account: [ownerIn] can give another answer from then on. */
  val isAccountAsked: StateFlow<Boolean>,
)
