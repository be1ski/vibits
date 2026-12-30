package space.be1ski.vibits.feature.mode.presentation.state

import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.trimmed
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials

data class ModeSelectionState(
  val showCredentialsDialog: Boolean = false,
  val showQuickOnlineDialog: Boolean = false,
  val hasStoredCredentials: Boolean = false,
  val isKeychainAvailable: Boolean = false,
  val baseUrl: String = "",
  val token: String = "",
  val credentialsFillId: Int = 0,
  val isValidating: Boolean = false,
  /** The typed pair the running check or connect step was asked for. Null for the quick entry, which has none. */
  val submittedCredentials: Credentials? = null,
  /** The pair of the running connect step or of the open question. */
  val checked: CheckedCredentials? = null,
  val isConnecting: Boolean = false,
  val showDiscardQuestion: Boolean = false,
  val error: CredentialValidationError? = null,
) {
  val isBusy: Boolean
    get() = isValidating || isConnecting

  /** Text typed since the start was not checked: an answer about another pair than the one on the screen does not count. */
  internal val isSubmittedPairOnScreen: Boolean
    get() = submittedCredentials == null || submittedCredentials == typedCredentials

  internal val typedCredentials: Credentials
    get() = Credentials(baseUrl, token).trimmed()
}

/** The question goes together with the pair it is about. */
internal fun ModeSelectionState.withoutConnection(): ModeSelectionState =
  copy(submittedCredentials = null, checked = null, isConnecting = false, showDiscardQuestion = false)

/** Every change of the pair other than typing goes through here: the fields take a new text only with a new fill id. */
internal fun ModeSelectionState.withFilledCredentials(
  baseUrl: String,
  token: String,
): ModeSelectionState = copy(baseUrl = baseUrl, token = token, credentialsFillId = credentialsFillId + 1)

internal fun ModeSelectionState.withCredentialsDialogClosed(): ModeSelectionState =
  withFilledCredentials(baseUrl = "", token = "").copy(showCredentialsDialog = false, error = null)
