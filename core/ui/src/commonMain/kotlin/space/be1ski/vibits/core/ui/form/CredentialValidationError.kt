package space.be1ski.vibits.core.ui.form

import space.be1ski.vibits.core.platform.network.isCleartextRefused

enum class CredentialValidationError {
  FILL_ALL_FIELDS,
  CONNECTION_FAILED,
  HTTPS_REQUIRED,
  SAVE_FAILED,
}

fun Throwable.toCredentialValidationError(): CredentialValidationError =
  if (isCleartextRefused()) CredentialValidationError.HTTPS_REQUIRED else CredentialValidationError.CONNECTION_FAILED
