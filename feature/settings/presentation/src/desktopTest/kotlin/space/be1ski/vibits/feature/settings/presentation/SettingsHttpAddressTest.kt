package space.be1ski.vibits.feature.settings.presentation

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.memos.domain.repository.ConnectionTester
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.CheckConnectionUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectOnlineUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.LearnOnlineAccountUseCase
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsCredentialsEffectHandler
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.sync.domain.test.FakeOfflineFirstMemoOperations
import java.net.ConnectException
import java.net.UnknownServiceException
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsHttpAddressTest {
  @Test
  fun `when the check of an http address fails then only a refusal of the platform asks for https`() =
    runTest {
      mapOf(
        UnknownServiceException("CLEARTEXT communication to memos.example.com not permitted by network security policy") to
          CredentialValidationError.HTTPS_REQUIRED,
        ConnectException("Connection refused") to CredentialValidationError.CONNECTION_FAILED,
      ).forEach { (failure, error) ->
        val askedAddresses = mutableListOf<String>()
        val handler =
          createHandler { baseUrl, _ ->
            askedAddresses += baseUrl
            Result.failure<ServerUser?>(failure)
          }

        val actions =
          handler(SettingsEffect.Command.ValidateCredentials("http://memos.example.com", "token", validationId = 7)).toList()

        assertEquals(
          listOf<SettingsAction>(SettingsAction.Validation.ValidationFailed(validationId = 7, error = error)),
          actions,
          "$failure",
        )
        assertEquals(listOf("http://memos.example.com"), askedAddresses, "$failure")
      }
    }

  private fun createHandler(connectionTester: ConnectionTester): SettingsCredentialsEffectHandler {
    val credentials = FakeCredentialsRepository()
    val accounts = FakeOnlineAccountStore()
    return SettingsCredentialsEffectHandler(
      checkConnection =
        CheckConnectionUseCase(connectionTester, credentials, LearnOnlineAccountUseCase(connectionTester, credentials, accounts)),
      connectOnline = ConnectOnlineUseCase(credentials, accounts, FakeAppModeRepository(), FakeOfflineFirstMemoOperations()),
    )
  }
}
