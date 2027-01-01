package space.be1ski.vibits.core.ui.form

sealed interface CredentialValidationError {
  data object FillAllFields : CredentialValidationError

  data object NoServer : CredentialValidationError

  data object UnknownKey : CredentialValidationError

  /** [reason] as the server names it. */
  data class StorageDown(
    val reason: String,
  ) : CredentialValidationError

  data object HttpsRequired : CredentialValidationError

  /** What this device holds cannot be read. */
  data object Unreadable : CredentialValidationError

  data object SaveFailed : CredentialValidationError
}
