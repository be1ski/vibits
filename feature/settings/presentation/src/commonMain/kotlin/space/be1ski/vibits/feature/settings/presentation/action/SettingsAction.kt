package space.be1ski.vibits.feature.settings.presentation.action

import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.core.elm.Action
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.domain.model.ExportResult

sealed interface SettingsAction : Action {
  /**
   * Dialog lifecycle.
   */
  sealed interface Dialog : SettingsAction {
    data class Open(
      val baseUrl: String,
      val token: String,
      val appMode: AppMode,
      val language: AppLanguage,
      val theme: AppTheme,
      val syncDebounceSeconds: Int,
      /** What the server said last, null when it has said nothing. */
      val meta: Meta?,
      /** The stored pair leads to other data than this device holds. */
      val isOtherData: Boolean,
    ) : Dialog

    data object Dismiss : Dialog
  }

  /**
   * Input (credentials, mode, language, theme).
   */
  sealed interface Input : SettingsAction {
    data class UpdateBaseUrl(
      val value: String,
    ) : Input

    data class UpdateToken(
      val value: String,
    ) : Input

    data class SelectMode(
      val mode: AppMode,
    ) : Input

    data class SelectLanguage(
      val language: AppLanguage,
    ) : Input

    data class SelectTheme(
      val theme: AppTheme,
    ) : Input

    data class SelectSyncDebounce(
      val seconds: Int,
    ) : Input

    data object ModeSwitched : Input
  }

  /**
   * Validation flow.
   */
  sealed interface Validation : SettingsAction {
    val validationId: Int

    data class ValidationSucceeded(
      override val validationId: Int,
      val checked: CheckedCredentials,
    ) : Validation

    data class ValidationFailed(
      override val validationId: Int,
      val error: CredentialValidationError,
    ) : Validation
  }

  /**
   * Connect step after a successful check, and its question about the data of another account.
   */
  sealed interface Connection : SettingsAction {
    data class Connected(
      val accountChanged: Boolean,
    ) : Connection

    data class OtherDataFound(
      val unsent: Int,
    ) : Connection

    data class Failed(
      val error: CredentialValidationError,
    ) : Connection

    data object ConfirmDiscard : Connection

    data object CancelDiscard : Connection
  }

  /**
   * Reset flow.
   */
  sealed interface Reset : SettingsAction {
    data object RequestReset : Reset

    data class UnsentChangesChecked(
      val checkId: Int,
      val hasUnsentChanges: Boolean,
    ) : Reset

    data class ConfirmReset(
      val everything: Boolean,
    ) : Reset

    data object CancelReset : Reset

    data object ResetCompleted : Reset

    /** The mode is gone, but something else is still there. */
    data object ResetIncomplete : Reset

    /** Nothing was changed. */
    data object ResetFailed : Reset
  }

  /**
   * Export of the log and of the offline data.
   */
  sealed interface Export : SettingsAction {
    data object ExportLogs : Export

    data object ExportData : Export

    data class Exported(
      val exportId: Int,
      val result: ExportResult,
    ) : Export

    data class HideResult(
      val exportId: Int,
    ) : Export
  }

  /**
   * Save and logs.
   */
  sealed interface SaveAndLogs : SettingsAction {
    data object OpenLogs : SaveAndLogs

    data object CloseLogs : SaveAndLogs

    data object Save : SaveAndLogs
  }
}
