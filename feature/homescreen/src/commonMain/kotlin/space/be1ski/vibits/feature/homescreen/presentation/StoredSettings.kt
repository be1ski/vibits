package space.be1ski.vibits.feature.homescreen.presentation

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction

/** What the settings show when they open. */
@Inject
class StoredSettings(
  private val loadPreferences: LoadPreferencesUseCase,
  private val loadCredentials: LoadCredentialsUseCase,
) {
  fun credentials(): Credentials = loadCredentials()

  fun openedIn(
    mode: AppMode,
    view: JournalView,
  ): SettingsAction.Dialog.Open {
    val credentials = loadCredentials()
    val preferences = loadPreferences()
    return SettingsAction.Dialog.Open(
      baseUrl = credentials.baseUrl,
      token = credentials.token,
      appMode = mode,
      language = preferences.language,
      theme = preferences.theme,
      syncDebounceSeconds = preferences.memosAutoSyncDebounceDuration.inWholeSeconds.toInt(),
      meta = view.meta,
      isOtherData = view.state == SyncState.OtherData,
    )
  }
}
