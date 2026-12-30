package space.be1ski.vibits.feature.mode.domain.usecase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.repository.OnlineAccountStore
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Instant

class LearnOnlineAccountUseCaseTest {
  private val pair = Credentials("https://a.example/", "token-a")
  private val alice = ServerUser("users/alice", Instant.parse("2026-01-02T03:04:05Z"))
  private val bobAccount = OnlineAccount("https://b.example", ServerUser("users/bob", createTime = null))
  private val credentialsRepository = FakeCredentialsRepository(pair)
  private val accountStore = FakeOnlineAccountStore()
  private val asked = mutableListOf<Credentials>()

  @Test
  fun `when no account is stored and the server names the user then stores the account with the normalized address`() =
    runTest {
      assertEquals(Result.success(Unit), learn { Result.success(alice) })

      assertEquals(OnlineAccount("https://a.example", alice), accountStore.stored)
      assertEquals(listOf(pair), asked)
    }

  @Test
  fun `when an account is stored then sends no request and keeps it`() =
    runTest {
      accountStore.save(bobAccount)

      learn { Result.success(alice) }

      assertEquals(emptyList(), asked)
      assertEquals(bobAccount, accountStore.stored)
    }

  @Test
  fun `when the stored pair is not filled then sends no request`() =
    runTest {
      listOf(Credentials("", ""), Credentials("https://a.example", ""), Credentials("", "token-a")).forEach { incomplete ->
        credentialsRepository.save(incomplete)

        learn { Result.success(alice) }

        assertEquals(emptyList(), asked)
        assertNull(accountStore.stored)
      }
    }

  @Test
  fun `when the request fails or the user is unknown then succeeds and stores nothing`() =
    runTest {
      Log.clear()

      assertEquals(Result.success(Unit), learn { Result.failure(IllegalStateException("timeout")) })
      assertEquals(Result.success(Unit), learn { Result.success(null) })

      assertEquals(listOf(pair, pair), asked)
      assertNull(accountStore.stored)
      assertEquals(listOf("The account of the stored pair stays unknown: IllegalStateException"), Log.logs.map { it.message })
    }

  @Test
  fun `when a local store fails then the failure is returned and the log leaves its message out`() =
    runTest {
      val failure = IllegalStateException("disk full at /home/alice")
      val unreadableStore =
        object : OnlineAccountStore by accountStore {
          override fun load(): OnlineAccount? = throw failure
        }
      Log.clear()

      assertEquals(Result.failure(failure), learn(unreadableStore) { Result.success(alice) })
      accountStore.saveFailure = failure
      assertEquals(Result.failure(failure), learn { Result.success(alice) })
      credentialsRepository.loadFailure = failure
      assertEquals(Result.failure(failure), learn { Result.success(alice) })

      assertEquals(List(3) { "The account of the stored pair stays unknown: IllegalStateException" }, Log.logs.map { it.message })
    }

  @Test
  fun `when the pair changes during the request then drops the answer`() =
    runTest {
      learn {
        credentialsRepository.save(Credentials("https://a.example/", "token-b"))
        Result.success(alice)
      }

      assertEquals(listOf(pair), asked)
      assertNull(accountStore.stored)
    }

  @Test
  fun `when a reset empties the pair during the request then drops the answer`() =
    runTest {
      learn {
        credentialsRepository.save(Credentials("", ""))
        Result.success(alice)
      }

      assertEquals(listOf(pair), asked)
      assertNull(accountStore.stored)
    }

  @Test
  fun `when another account is stored during the request then keeps that one`() =
    runTest {
      learn {
        accountStore.save(bobAccount)
        Result.success(alice)
      }

      assertEquals(listOf(pair), asked)
      assertEquals(bobAccount, accountStore.stored)
    }

  @Test
  fun `when the request is cancelled then CancellationException propagates`() =
    runTest {
      assertFailsWith<CancellationException> { learn { throw CancellationException("closed") } }
    }

  private suspend fun learn(
    store: OnlineAccountStore = accountStore,
    answer: () -> Result<ServerUser?>,
  ) = LearnOnlineAccountUseCase(
    connectionTester = { baseUrl, token ->
      asked += Credentials(baseUrl, token)
      answer()
    },
    credentialsRepository = credentialsRepository,
    onlineAccountStore = store,
  )()
}
