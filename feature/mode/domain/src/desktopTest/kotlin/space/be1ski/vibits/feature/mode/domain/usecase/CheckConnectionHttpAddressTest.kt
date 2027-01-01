package space.be1ski.vibits.feature.mode.domain.usecase

import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.memos.domain.repository.ConnectionTester
import space.be1ski.vibits.feature.mode.domain.model.CheckResult
import java.net.ConnectException
import java.net.UnknownServiceException
import kotlin.test.Test
import kotlin.test.assertEquals

class CheckConnectionHttpAddressTest {
  @Test
  fun `when the check of an http address fails then only a refusal of the platform asks for https`() =
    runTest {
      mapOf(
        UnknownServiceException("CLEARTEXT communication to vibits.example.com not permitted by network security policy") to
          CredentialValidationError.HttpsRequired,
        ConnectException("Connection refused") to CredentialValidationError.NoServer,
      ).forEach { (failure, error) ->
        val askedAddresses = mutableListOf<String>()
        val connectionTester =
          ConnectionTester { baseUrl, _ ->
            askedAddresses += baseUrl
            Result.failure<ServerUser?>(failure)
          }
        val credentials = FakeCredentialsRepository()
        val checkConnection =
          CheckConnectionUseCase(
            connectionTester,
            credentials,
            LearnOnlineAccountUseCase(connectionTester, credentials, FakeOnlineAccountStore()),
          )

        val result = checkConnection(Credentials("http://vibits.example.com", "key"))

        assertEquals<CheckResult>(CheckResult.Failed(error), result, "$failure")
        assertEquals(listOf("http://vibits.example.com"), askedAddresses, "$failure")
      }
    }
}
