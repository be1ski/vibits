package space.be1ski.vibits.feature.homescreen.presentation

import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffect
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.homescreen.presentation.effect.AppEffect
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState

class AppFeatures internal constructor(
  val app: Feature<AppAction, AppState, AppEffect, Nothing>,
  val feed: Feature<FeedAction, FeedState, FeedEffect, Nothing>,
  val habits: Feature<HabitsAction, HabitsState, HabitsEffect, Nothing>,
  val settings: Feature<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification>,
  private val storedSettings: StoredSettings,
  private val journals: Journals,
) {
  /** The address and the key these features last heard of: the stores can have others already. */
  internal var knownCredentials: Credentials = storedSettings.credentials()
    private set

  fun openSettings() {
    settings.send(storedSettings.openedIn(app.state.value.appMode, journals.current.value.view.value))
  }

  /** Shows [screen] in place of open Settings, unless they are busy. */
  fun selectScreen(screen: Screen) {
    if (settings.state.value.isBusy) return
    settings.send(SettingsAction.Dialog.Dismiss)
    app.send(AppAction.Navigation.SelectScreen(screen))
  }

  internal fun enterMode(mode: AppMode) {
    app.send(AppAction.Mode.SetAppMode(mode))
    // Before the journal changes, so that no number of the one that was left is kept for the next
    habits.send(HabitsAction.Cache.InvalidateAllCache)
    journals.enter(mode)
  }

  internal fun connect(
    credentials: Credentials,
    accountChanged: Boolean,
  ) {
    knownCredentials = credentials
    if (accountChanged || app.state.value.appMode != AppMode.ONLINE) enterMode(AppMode.ONLINE) else journals.enter(AppMode.ONLINE)
  }
}
