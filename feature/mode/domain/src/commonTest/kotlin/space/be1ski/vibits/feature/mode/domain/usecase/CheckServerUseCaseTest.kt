package space.be1ski.vibits.feature.mode.domain.usecase

import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.journal.domain.Checked
import space.be1ski.vibits.feature.journal.domain.test.FakeServerCheck
import space.be1ski.vibits.feature.mode.domain.model.CheckResult
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import kotlin.test.Test
import kotlin.test.assertEquals

class CheckServerUseCaseTest {
  private val meta = Meta(api = 1, server = "1.0.0", storage = "ok", account = "account-1", memos = "0.30.0")
  private val serverCheck = FakeServerCheck()
  private val checkServer = CheckServerUseCase(serverCheck)

  @Test
  fun `when the server takes the pair then it is asked once with the trimmed one and the answer names the account`() =
    runTest {
      serverCheck.result = Checked.Ready(meta)

      val result = checkServer(Credentials(" https://vibits.example.com ", " key "))

      val asked = Credentials("https://vibits.example.com", "key")
      assertEquals<CheckResult>(CheckResult.Ready(CheckedCredentials(asked, account = "account-1")), result)
      assertEquals(listOf("https://vibits.example.com" to "key"), serverCheck.asked)
    }

  @Test
  fun `when the server does not take the pair then the person hears why`() =
    runTest {
      mapOf(
        Checked.NoServer to CredentialValidationError.NoServer,
        Checked.UnknownKey to CredentialValidationError.UnknownKey,
        Checked.StorageDown("busy") to CredentialValidationError.StorageDown("busy"),
        Checked.HttpsRequired to CredentialValidationError.HttpsRequired,
      ).forEach { (answer, error) ->
        serverCheck.result = answer

        assertEquals<CheckResult>(CheckResult.Failed(error), checkServer(Credentials("https://vibits.example.com", "key")))
      }
    }

  @Test
  fun `when the answer names no account then it is none of a Vibits server`() =
    runTest {
      serverCheck.result = Checked.Ready(meta.copy(account = null))

      val result = checkServer(Credentials("https://vibits.example.com", "key"))

      assertEquals<CheckResult>(CheckResult.Failed(CredentialValidationError.NoServer), result)
    }
}
