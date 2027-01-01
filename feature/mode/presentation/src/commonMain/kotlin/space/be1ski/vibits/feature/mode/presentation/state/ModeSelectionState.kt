package space.be1ski.vibits.feature.mode.presentation.state

import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.trimmed
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials

data class ModeSelectionState(
  /** The app is here because of a reset that left something behind. */
  val isResetFailed: Boolean = false,
  val showCredentialsDialog: Boolean = false,
  val showQuickOnlineDialog: Boolean = false,
  val baseUrl: String = "",
  val token: String = "",
  val credentialsFillId: Int = 0,
  val isValidating: Boolean = false,
  val validationId: Int = 0,
  /** The typed pair the running check or connect step was asked for. Null for the quick entry, which has none. */
  val submittedCredentials: Credentials? = null,
  /** The pair of the running connect step or of the open question. */
  val checked: CheckedCredentials? = null,
  val isConnecting: Boolean = false,
  /** The open question: how many unsent changes would go with the copy of the other account. */
  val unsentToDrop: Int? = null,
  /** Stays true once the mode is stored: a choice made before the app has left would be stored but not shown. */
  val isSavingMode: Boolean = false,
  /** The choice that could not be stored. Its card says so. */
  val unsavedMode: AppMode? = null,
  /** Belongs to the dialogs. */
  val error: CredentialValidationError? = null,
  /** The offline data of versions up to 1.9.0 lies on this device, or nobody can tell. */
  val hasOldData: Boolean = false,
  /** No mode can be chosen meanwhile: it would end the read, and nobody would hear of it. */
  val isSavingOldData: Boolean = false,
  /** What the export gave back: the path, or the name of the file where the user picks the place. */
  val oldDataFile: String? = null,
  val isOldDataFailed: Boolean = false,
) {
  val isBusy: Boolean
    get() = isValidating || isConnecting || isSavingMode || isSavingOldData

  /** Text typed since the start was not checked: an answer about another pair than the one on the screen does not count. */
  internal val isSubmittedPairOnScreen: Boolean
    get() = submittedCredentials == null || submittedCredentials == typedCredentials

  internal val typedCredentials: Credentials
    get() = Credentials(baseUrl, token).trimmed()
}

/** The question goes together with the pair it is about. */
internal fun ModeSelectionState.withoutConnection(): ModeSelectionState =
  copy(submittedCredentials = null, checked = null, isConnecting = false, unsentToDrop = null)

/** The fields take a text that was not typed only with a new fill id. */
internal fun ModeSelectionState.withCredentialsDialogClosed(): ModeSelectionState =
  copy(baseUrl = "", token = "", credentialsFillId = credentialsFillId + 1, showCredentialsDialog = false, error = null)
