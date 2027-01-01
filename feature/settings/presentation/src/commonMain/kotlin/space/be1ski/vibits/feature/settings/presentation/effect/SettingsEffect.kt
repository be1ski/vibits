package space.be1ski.vibits.feature.settings.presentation.effect

import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.settings.domain.model.AppTheme

sealed interface SettingsEffect {
  /**
   * Commands handled by SettingsEffectHandler (async operations).
   */
  sealed interface Command : SettingsEffect {
    sealed interface Credentials : Command

    sealed interface Mode : Command

    sealed interface Preferences : Command

    sealed interface Export : Command {
      val exportId: Int
    }

    data class ValidateCredentials(
      val baseUrl: String,
      val token: String,
      val validationId: Int,
    ) : Credentials

    data class Connect(
      val checked: CheckedCredentials,
      val dropCopy: Boolean,
    ) : Credentials

    data class SwitchMode(
      val mode: AppMode,
    ) : Mode

    data class CheckUnsentChanges(
      val checkId: Int,
    ) : Mode

    data class ResetApp(
      val everything: Boolean,
    ) : Mode

    data class SaveLanguage(
      val language: AppLanguage,
    ) : Preferences

    data class SaveTheme(
      val theme: AppTheme,
    ) : Preferences

    data class SaveSyncDebounce(
      val seconds: Int,
    ) : Preferences

    data class ExportLogs(
      override val exportId: Int,
    ) : Export

    data class ExportData(
      override val exportId: Int,
    ) : Export
  }

  /**
   * Notifications observed by FeatureCoordinator for cross-feature coordination.
   */
  sealed interface Notification : SettingsEffect {
    data class ModeChanged(
      val newMode: AppMode,
    ) : Notification

    data object ResetCompleted : Notification

    data object ResetIncomplete : Notification

    data class OnlineConnected(
      val credentials: Credentials,
      val accountChanged: Boolean,
    ) : Notification

    data class LanguageChanged(
      val language: AppLanguage,
    ) : Notification

    data class ThemeChanged(
      val theme: AppTheme,
    ) : Notification
  }
}
