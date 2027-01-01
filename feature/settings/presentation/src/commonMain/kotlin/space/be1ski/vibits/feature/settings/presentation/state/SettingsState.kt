package space.be1ski.vibits.feature.settings.presentation.state

import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.core.platform.app.AppDetails
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.domain.model.DEFAULT_SYNC_DEBOUNCE_SECONDS
import space.be1ski.vibits.feature.settings.domain.model.ExportResult

data class SettingsState(
  val isOpen: Boolean = false,
  val openedMode: AppMode = AppMode.NOT_SELECTED,
  /** The stored pair. Empty once a connect step has failed: which one is stored then is known when the settings open again. */
  val openedCredentials: Credentials = Credentials(baseUrl = "", token = ""),
  /** The stored pair leads to other data than this device holds, so an unchanged one is checked too. */
  val isOtherData: Boolean = false,
  /**
   * The pairs whose connect step has failed since the last that succeeded. If the stored one is among them, the copy of the
   * other account can still be there, so an unchanged one is checked too.
   */
  val unfinishedCredentials: Set<Credentials> = emptySet(),
  val meta: Meta? = null,
  val editBaseUrl: String = "",
  val editToken: String = "",
  val credentialsFillId: Int = 0,
  val appMode: AppMode = AppMode.NOT_SELECTED,
  val selectedLanguage: AppLanguage = AppLanguage.SYSTEM,
  val selectedTheme: AppTheme = AppTheme.SYSTEM,
  val selectedSyncDebounceSeconds: Int = DEFAULT_SYNC_DEBOUNCE_SECONDS,
  val isValidating: Boolean = false,
  val validationError: CredentialValidationError? = null,
  val showResetConfirmation: Boolean = false,
  /** Null while the check for unsent changes has not answered. */
  val hasUnsentChanges: Boolean? = null,
  val resetCheckId: Int = 0,
  val isResetting: Boolean = false,
  val resetFailed: Boolean = false,
  val showLogsDialog: Boolean = false,
  val exportId: Int = 0,
  /** Shown for a short time. */
  val exportResult: ExportResult? = null,
  val appDetails: AppDetails? = null,
  val validationId: Int = 0,
  /** The pair of the running connect step or of the open question. */
  val checked: CheckedCredentials? = null,
  val isConnecting: Boolean = false,
  /** The open question: how many unsent changes would go with the copy of the other account. */
  val unsentToDrop: Int? = null,
) {
  val canConfirmReset: Boolean
    get() = showResetConfirmation && hasUnsentChanges != null && !isResetting

  /** Nothing can stop what runs, so Settings neither close nor take input. */
  val isBusy: Boolean
    get() = isResetting || isConnecting
}
