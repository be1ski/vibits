package space.be1ski.vibits.feature.mode.domain.model

import space.be1ski.vibits.core.ui.form.CredentialValidationError

sealed interface CheckResult {
  data class Ready(
    val checked: CheckedCredentials,
  ) : CheckResult

  data class Failed(
    val error: CredentialValidationError,
  ) : CheckResult
}
