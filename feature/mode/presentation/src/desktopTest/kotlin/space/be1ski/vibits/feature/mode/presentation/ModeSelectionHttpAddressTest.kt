package space.be1ski.vibits.feature.mode.presentation

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.test.createFakeLocalConfigProvider
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadStoredOrConfiguredCredentialsUseCase
import space.be1ski.vibits.feature.memos.domain.repository.ConnectionTester
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.CheckConnectionUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectOnlineUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.LearnOnlineAccountUseCase
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionCredentialsEffectHandler
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Command
import space.be1ski.vibits.feature.sync.domain.test.FakeOfflineFirstMemoOperations
import java.net.ConnectException
import java.net.UnknownServiceException
import kotlin.test.Test
import kotlin.test.assertEquals

class ModeSelectionHttpAddressTest {
  @Test
  fun `when the check of an http address fails then only a refusal of the platform asks for https in both dialogs`() =
    runTest {
      mapOf(
        UnknownServiceException("CLEARTEXT communication to memos.example.com not permitted by network security policy") to
          CredentialValidationError.HTTPS_REQUIRED,
        ConnectException("Connection refused") to CredentialValidationError.CONNECTION_FAILED,
      ).forEach { (failure, error) ->
        listOf(
          Command.ValidateCredentials("http://memos.example.com", "token", validationId = 7),
          Command.UseStoredCredentialsWithValidation(validationId = 7),
        ).forEach { check ->
          val askedAddresses = mutableListOf<String>()
          val handler =
            createHandler { baseUrl, _ ->
              askedAddresses += baseUrl
              Result.failure<ServerUser?>(failure)
            }

          val actions = handler(check).toList()

          assertEquals(
            listOf<ModeSelectionAction>(ModeSelectionAction.Validation.Failed(validationId = 7, error = error)),
            actions,
            "$check, $failure",
          )
          assertEquals(listOf("http://memos.example.com"), askedAddresses, "$check, $failure")
        }
      }
    }

  private fun createHandler(connectionTester: ConnectionTester): ModeSelectionCredentialsEffectHandler {
    val credentials = FakeCredentialsRepository(Credentials("http://memos.example.com", "token"))
    val accounts = FakeOnlineAccountStore()
    return ModeSelectionCredentialsEffectHandler(
      checkConnection =
        CheckConnectionUseCase(connectionTester, credentials, LearnOnlineAccountUseCase(connectionTester, credentials, accounts)),
      connectOnline = ConnectOnlineUseCase(credentials, accounts, FakeAppModeRepository(), FakeOfflineFirstMemoOperations()),
      loadStoredOrConfiguredCredentials =
        LoadStoredOrConfiguredCredentialsUseCase(LoadCredentialsUseCase(credentials), createFakeLocalConfigProvider()),
    )
  }
}
