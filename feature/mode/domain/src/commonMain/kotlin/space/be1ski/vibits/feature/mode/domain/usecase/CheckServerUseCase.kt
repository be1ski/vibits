package space.be1ski.vibits.feature.mode.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.trimmed
import space.be1ski.vibits.feature.journal.domain.Checked
import space.be1ski.vibits.feature.journal.domain.ServerCheck
import space.be1ski.vibits.feature.mode.domain.model.CheckResult
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials

@Inject
class CheckServerUseCase(
  private val serverCheck: ServerCheck,
) : CheckServer {
  override suspend fun invoke(credentials: Credentials): CheckResult {
    val pair = credentials.trimmed()
    return when (val checked = serverCheck.check(pair.baseUrl, pair.token)) {
      is Checked.Ready -> pair.acceptedFor(checked.meta.account)
      is Checked.StorageDown -> CheckResult.Failed(CredentialValidationError.StorageDown(checked.reason))
      Checked.UnknownKey -> CheckResult.Failed(CredentialValidationError.UnknownKey)
      Checked.NoServer -> CheckResult.Failed(CredentialValidationError.NoServer)
      Checked.HttpsRequired -> CheckResult.Failed(CredentialValidationError.HttpsRequired)
    }
  }

  // Without the account nobody could tell whether this device holds the data of another one.
  private fun Credentials.acceptedFor(account: String?): CheckResult =
    if (account == null) {
      CheckResult.Failed(CredentialValidationError.NoServer)
    } else {
      CheckResult.Ready(CheckedCredentials(this, account))
    }
}
