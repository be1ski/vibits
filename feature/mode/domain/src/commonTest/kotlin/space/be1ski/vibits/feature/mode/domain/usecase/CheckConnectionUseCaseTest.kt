package space.be1ski.vibits.feature.mode.domain.usecase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.memos.domain.repository.ConnectionTester
import space.be1ski.vibits.feature.mode.domain.model.CheckResult
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class CheckConnectionUseCaseTest {
  private val storedPair = Credentials("https://a.example", "old-token")
  private val newToken = Credentials("https://a.example", "new-token")
  private val alice = ServerUser("users/alice", createTime = null)
  private val bob = ServerUser("users/bob", createTime = null)
  private val credentialsRepository = FakeCredentialsRepository(storedPair)
  private val accountStore = FakeOnlineAccountStore()
  private val asked = mutableListOf<Credentials>()

  @Test
  fun `when the pair has spaces around it then the trimmed pair is asked about and returned with the user`() =
    runTest {
      val result = check(Credentials(" https://b.example ", " token-b ")) { Result.success(bob) }

      assertEquals(ready(Credentials("https://b.example", "token-b"), bob), result)
      assertEquals(listOf(Credentials("https://b.example", "token-b")), asked)
    }

  @Test
  fun `when the server does not tell the user then the check succeeds without a user`() =
    runTest {
      val result = check(newToken) { Result.success(null) }

      assertEquals(ready(newToken, null), result)
    }

  @Test
  fun `when the check fails then the person hears of no server and the stored pair is not asked about and nothing is stored`() =
    runTest {
      val result =
        check(newToken) { pair ->
          if (pair ==
            newToken
          ) {
            Result.failure(IllegalStateException("refused"))
          } else {
            Result.success(alice)
          }
        }

      assertEquals(noServer, result)
      assertEquals(listOf(newToken), asked)
      assertNull(accountStore.stored)
      assertEquals(0, credentialsRepository.saveCount)
    }

  @Test
  fun `when no account is stored and the token is new then the account of the stored pair is learned`() =
    runTest {
      val typed = Credentials("https://a.example/", "new-token")

      val result = check(typed) { pair -> Result.success(if (pair == storedPair) alice else bob) }

      assertEquals(ready(typed, bob), result)
      assertEquals(listOf(typed, storedPair), asked)
      assertEquals(OnlineAccount("https://a.example", alice), accountStore.stored)
      assertEquals(0, credentialsRepository.saveCount)
    }

  @Test
  fun `when the stored token is refused then the check still succeeds and nothing is stored`() =
    runTest {
      val result = check(newToken) { pair -> if (pair == newToken) Result.success(alice) else Result.failure(IllegalStateException("401")) }

      assertEquals(ready(newToken, alice), result)
      assertEquals(listOf(newToken, storedPair), asked)
      assertNull(accountStore.stored)
    }

  @Test
  fun `when the account of the stored pair cannot be stored then the check fails and the next one learns it`() =
    runTest {
      accountStore.saveFailure = IllegalStateException("disk full")

      assertEquals(noServer, check(newToken) { Result.success(alice) })

      assertNull(accountStore.stored)
      assertEquals(0, credentialsRepository.saveCount)

      accountStore.saveFailure = null

      assertEquals(ready(newToken, alice), check(newToken) { Result.success(alice) })
      assertEquals(OnlineAccount("https://a.example", alice), accountStore.stored)
    }

  @Test
  fun `when the stored pair cannot be read then the check fails`() =
    runTest {
      credentialsRepository.loadFailure = IllegalStateException("keychain locked")

      assertEquals(noServer, check(newToken) { Result.success(alice) })
    }

  @Test
  fun `when the address is another one then the stored pair is not asked about`() =
    runTest {
      val other = Credentials("https://b.example", "new-token")

      check(other) { Result.success(alice) }

      assertEquals(listOf(other), asked)
      assertNull(accountStore.stored)
    }

  @Test
  fun `when the pair is the stored one then it is asked about once`() =
    runTest {
      check(Credentials("https://a.example/", " old-token ")) { Result.success(alice) }

      assertEquals(listOf(Credentials("https://a.example/", "old-token")), asked)
      assertNull(accountStore.stored)
    }

  @Test
  fun `when an account is stored then only the new pair is asked about`() =
    runTest {
      val stored = OnlineAccount("https://a.example", alice)
      accountStore.save(stored)

      check(newToken) { Result.success(bob) }

      assertEquals(listOf(newToken), asked)
      assertEquals(stored, accountStore.stored)
    }

  @Test
  fun `when the check of either pair is cancelled then CancellationException propagates`() =
    runTest {
      listOf(newToken, storedPair).forEach { cancelled ->
        assertFailsWith<CancellationException>(cancelled.token) {
          check(newToken) { pair -> if (pair == cancelled) throw CancellationException("closed") else Result.success(alice) }
        }
      }
    }

  private val noServer = CheckResult.Failed(CredentialValidationError.NoServer)

  private fun ready(
    credentials: Credentials,
    user: ServerUser?,
  ): CheckResult = CheckResult.Ready(CheckedCredentials(credentials, account = null, user = user))

  private suspend fun check(
    credentials: Credentials,
    answer: (Credentials) -> Result<ServerUser?>,
  ): CheckResult {
    val connectionTester =
      ConnectionTester { baseUrl, token ->
        val pair = Credentials(baseUrl, token)
        asked += pair
        answer(pair)
      }
    val learnOnlineAccount = LearnOnlineAccountUseCase(connectionTester, credentialsRepository, accountStore)
    return CheckConnectionUseCase(connectionTester, credentialsRepository, learnOnlineAccount)(credentials)
  }
}
