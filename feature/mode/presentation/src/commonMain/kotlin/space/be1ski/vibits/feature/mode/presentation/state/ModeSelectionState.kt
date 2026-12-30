package space.be1ski.vibits.feature.mode.presentation.state

import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials

data class ModeSelectionState(
  val showCredentialsDialog: Boolean = false,
  val showQuickOnlineDialog: Boolean = false,
  val hasStoredCredentials: Boolean = false,
  val isKeychainAvailable: Boolean = false,
  val baseUrl: String = "",
  val token: String = "",
  val credentialsFillId: Int = 0,
  val isValidating: Boolean = false,
  // What Submit sent to the check; null while there is nothing of the user's to save
  val checkedCredentials: Credentials? = null,
  val error: CredentialValidationError? = null,
)

/** Every change of the pair other than typing goes through here: the fields take a new text only with a new fill id. */
internal fun ModeSelectionState.withFilledCredentials(
  baseUrl: String,
  token: String,
): ModeSelectionState = copy(baseUrl = baseUrl, token = token, credentialsFillId = credentialsFillId + 1)

internal fun ModeSelectionState.withCredentialsDialogClosed(): ModeSelectionState =
  withFilledCredentials(baseUrl = "", token = "")
    .copy(showCredentialsDialog = false, isValidating = false, checkedCredentials = null, error = null)
