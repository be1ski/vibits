package space.be1ski.vibits.feature.mode.domain.usecase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.mode.domain.model.ConnectResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant

class ConnectOnlineUseCaseTest {
  private val alice = ServerUser("users/alice", Instant.parse("2026-01-02T03:04:05Z"))
  private val aliceWithoutTime = alice.copy(createTime = null)
  private val recreatedAlice = alice.copy(createTime = Instant.parse("2026-05-06T07:08:09Z"))
  private val bob = ServerUser("users/bob", Instant.parse("2026-02-03T04:05:06Z"))

  private val pairA = Credentials("https://a.example", "token-a")
  private val renewedPairA = Credentials("https://a.example", "renewed-token-a")
  private val pairB = Credentials("https://b.example/", "token-b")
  private val accountA = OnlineAccount("https://a.example", alice)
  private val accountB = OnlineAccount("https://b.example", bob)

  /** Online A before, now in Demo; everything of A is sent. */
  private val sentA = StoredState(pairA, accountA, AppMode.DEMO, cache = listOf("note of A"), queue = emptyList())
  private val unsentA = sentA.copy(queue = listOf("unsent note of A"))
  private val clearedA = sentA.copy(cache = emptyList())

  // ========== The same account ==========

  @Test
  fun `when the same account has a new token then its unsent changes stay and pair and account and mode are written`() =
    runTest {
      val initial = unsentA.copy(account = OnlineAccount("https://a.example", aliceWithoutTime))
      val device = RecordingDevice(initial)

      assertEquals(ConnectResult.Connected(accountChanged = false), device.connect(renewedPairA, alice))

      val pairWritten = initial.copy(credentials = renewedPairA)
      val accountWritten = pairWritten.copy(account = accountA)
      assertEquals(listOf(pairWritten, accountWritten, accountWritten.copy(mode = AppMode.ONLINE)), device.history)
    }

  @Test
  fun `when the user agreed to discard and the account is the same after all then nothing is cleared`() =
    runTest {
      val device = RecordingDevice(unsentA)

      assertEquals(ConnectResult.Connected(accountChanged = false), device.connect(renewedPairA, alice, dropCopy = true))

      assertEquals(unsentA.copy(credentials = renewedPairA, mode = AppMode.ONLINE), device.stored)
    }

  @Test
  fun `when the server stops giving the creation time then the known one stays and still tells accounts apart`() =
    runTest {
      val device = RecordingDevice(unsentA)

      assertEquals(ConnectResult.Connected(accountChanged = false), device.connect(renewedPairA, aliceWithoutTime))
      assertEquals(accountA, device.stored.account)

      assertEquals(ConnectResult.OtherData(unsent = 1), device.connect(Credentials("https://a.example", "third-token"), recreatedAlice))
      assertEquals(unsentA.copy(credentials = renewedPairA, mode = AppMode.ONLINE), device.stored)
    }

  @Test
  fun `when the pair is the same and the user is unknown then the stored account is kept`() =
    runTest {
      val device = RecordingDevice(unsentA)

      assertEquals(ConnectResult.Connected(accountChanged = false), device.connect(pairA, user = null))

      assertEquals(unsentA.copy(mode = AppMode.ONLINE), device.stored)
    }

  @Test
  fun `when the pair is the same and no account is stored then the account is stored and the data stays`() =
    runTest {
      val device = RecordingDevice(unsentA.copy(account = null))

      assertEquals(ConnectResult.Connected(accountChanged = false), device.connect(pairA, alice))

      assertEquals(unsentA.copy(mode = AppMode.ONLINE), device.stored)
    }

  @Test
  fun `when Online is stored already then the mode is not written again`() =
    runTest {
      val initial = unsentA.copy(account = OnlineAccount("https://a.example", aliceWithoutTime), mode = AppMode.ONLINE)
      val sameAccount = RecordingDevice(initial)

      assertEquals(ConnectResult.Connected(accountChanged = false), sameAccount.connect(renewedPairA, alice))

      val pairWritten = initial.copy(credentials = renewedPairA)
      assertEquals(listOf(pairWritten, pairWritten.copy(account = accountA)), sameAccount.history)

      val anotherAccount = RecordingDevice(sentA.copy(mode = AppMode.ONLINE))

      assertEquals(ConnectResult.Connected(accountChanged = true), anotherAccount.connect(pairB, bob))

      val cleared = clearedA.copy(mode = AppMode.ONLINE)
      val pairOfB = cleared.copy(credentials = pairB, account = null)
      assertEquals(
        listOf(cleared, cleared.copy(account = null), pairOfB, pairOfB.copy(account = accountB)),
        anotherAccount.history,
      )
    }

  // ========== Another account ==========

  @Test
  fun `when another account connects and everything is sent then the data goes first and A is never beside data or pair of B`() =
    runTest {
      val device = RecordingDevice(sentA)

      assertEquals(ConnectResult.Connected(accountChanged = true), device.connect(pairB, bob))

      val accountRemoved = clearedA.copy(account = null)
      val pairWritten = accountRemoved.copy(credentials = pairB)
      val accountWritten = pairWritten.copy(account = accountB)
      assertEquals(
        listOf(clearedA, accountRemoved, pairWritten, accountWritten, accountWritten.copy(mode = AppMode.ONLINE)),
        device.history,
      )
      assertEquals(emptyList(), device.writesOutsideClearing)
    }

  @Test
  fun `when another account connects and its user is unknown then no account is stored`() =
    runTest {
      val device = RecordingDevice(sentA)

      assertEquals(ConnectResult.Connected(accountChanged = true), device.connect(pairB, user = null))

      val accountRemoved = clearedA.copy(account = null)
      val pairWritten = accountRemoved.copy(credentials = pairB)
      assertEquals(listOf(clearedA, accountRemoved, pairWritten, pairWritten.copy(mode = AppMode.ONLINE)), device.history)
    }

  @Test
  fun `when another account connects and something is unsent then nothing is written`() =
    runTest {
      val device = RecordingDevice(unsentA)

      assertEquals(ConnectResult.OtherData(unsent = 1), device.connect(pairB, bob))

      assertEquals(emptyList(), device.history)
    }

  @Test
  fun `when the user agreed to discard then another account connects and the unsent changes are cleared`() =
    runTest {
      val device = RecordingDevice(unsentA)

      assertEquals(ConnectResult.Connected(accountChanged = true), device.connect(pairB, bob, dropCopy = true))

      assertEquals(StoredState(pairB, accountB, AppMode.ONLINE, cache = emptyList(), queue = emptyList()), device.stored)
      assertEquals(clearedA, device.history.first())
      assertEquals(emptyList(), device.writesOutsideClearing)
    }

  @Test
  fun `when the token is new and the user unknown and something unsent then nothing is written`() =
    runTest {
      val device = RecordingDevice(unsentA)

      assertEquals(ConnectResult.OtherData(unsent = 1), device.connect(renewedPairA, user = null))

      assertEquals(emptyList(), device.history)
    }

  // ========== Failures ==========

  @Test
  fun `when the queue cannot be read then it fails and nothing is written`() =
    runTest {
      val device = failingDevice(unsentA, Step.READ_QUEUE to 1)

      assertEquals(ConnectResult.Failed, device.connect(pairB, bob))

      assertEquals(unsentA, device.stored)
    }

  @Test
  fun `when the data cannot be cleared then it fails and nothing is written`() =
    runTest {
      listOf(sentA to false, unsentA to true).forEach { (initial, dropCopy) ->
        val device = failingDevice(initial, Step.CLEAR_DATA to 1)

        assertEquals(ConnectResult.Failed, device.connect(pairB, bob, dropCopy))

        assertEquals(initial, device.stored)
      }
    }

  @Test
  fun `when the account cannot be removed after the clearing then A stays beside its pair and no data`() =
    runTest {
      assertFailureAfterClearing(Step.REMOVE_ACCOUNT, expected = clearedA)
    }

  @Test
  fun `when the pair cannot be written after the clearing then the old pair is stored without an account`() =
    runTest {
      assertFailureAfterClearing(Step.SAVE_CREDENTIALS, expected = clearedA.copy(account = null))
    }

  @Test
  fun `when the old pair cannot be put back either then the log names both failures and the first one as the reason`() =
    runTest {
      mapOf(
        IllegalArgumentException("still full") to "IllegalArgumentException",
        CancellationException("closed") to "CancellationException",
      ).forEach { (secondFailure, name) ->
        Log.clear()
        val device =
          RecordingDevice(
            sentA,
            mapOf(
              (Step.SAVE_CREDENTIALS to 1) to IllegalStateException("disk full"),
              (Step.SAVE_CREDENTIALS to 2) to secondFailure,
            ),
          )

        assertEquals(ConnectResult.Failed, device.connect(pairB, bob), name)

        assertEquals(
          listOf("Putting the old pair back failed: $name", "Connecting failed: IllegalStateException"),
          Log.logs.map { it.message }.reversed(),
        )
      }
    }

  @Test
  fun `when the account cannot be written after the clearing then B is connected and its account stays unknown`() =
    runTest {
      Log.clear()
      val device = failingDevice(sentA, Step.SAVE_ACCOUNT to 1)

      assertEquals(ConnectResult.Connected(accountChanged = true), device.connect(pairB, bob))

      assertEquals(clearedA.copy(credentials = pairB, account = null, mode = AppMode.ONLINE), device.stored)
      assertEquals(listOf("Storing the account failed: IllegalStateException"), Log.logs.map { it.message })
    }

  @Test
  fun `when nothing can be written behind the pair of B in Online then B is connected and nothing of A is left`() =
    runTest {
      val device =
        failingDevice(
          sentA.copy(mode = AppMode.ONLINE),
          Step.SAVE_ACCOUNT to 1,
          Step.SAVE_ACCOUNT to 2,
          Step.REMOVE_ACCOUNT to 2,
          Step.SAVE_CREDENTIALS to 2,
          Step.SAVE_MODE to 1,
        )

      assertEquals(ConnectResult.Connected(accountChanged = true), device.connect(pairB, bob))

      assertEquals(StoredState(pairB, account = null, AppMode.ONLINE, cache = emptyList(), queue = emptyList()), device.stored)
    }

  @Test
  fun `when the mode cannot be written after the clearing then B stays stored and a retry connects it`() =
    runTest {
      listOf(AppMode.OFFLINE, AppMode.DEMO, AppMode.NOT_SELECTED).forEach { mode ->
        val device = failingDevice(sentA.copy(mode = mode), Step.SAVE_MODE to 1)

        assertEquals(ConnectResult.Failed, device.connect(pairB, bob), "$mode")

        val storedB = StoredState(pairB, accountB, mode, cache = emptyList(), queue = emptyList())
        assertEquals(storedB, device.stored, "$mode")

        assertEquals(ConnectResult.Connected(accountChanged = false), device.connect(pairB, bob), "$mode")

        assertEquals(storedB.copy(mode = AppMode.ONLINE), device.stored, "$mode")
      }
    }

  @Test
  fun `when the pair cannot be written without a clearing then everything is as before`() =
    runTest {
      val device = failingDevice(unsentA, Step.SAVE_CREDENTIALS to 1)

      assertEquals(ConnectResult.Failed, device.connect(renewedPairA, alice))

      assertEquals(unsentA, device.stored)
    }

  @Test
  fun `when the account cannot be written without a clearing then the new token is connected beside the old account`() =
    runTest {
      val initial = unsentA.copy(account = OnlineAccount("https://a.example", aliceWithoutTime))
      val device = failingDevice(initial, Step.SAVE_ACCOUNT to 1)

      assertEquals(ConnectResult.Connected(accountChanged = false), device.connect(renewedPairA, alice))

      assertEquals(initial.copy(credentials = renewedPairA, mode = AppMode.ONLINE), device.stored)
    }

  @Test
  fun `when the first account of the same pair cannot be written then it is connected and the account stays unknown`() =
    runTest {
      val initial = unsentA.copy(account = null)
      val device = failingDevice(initial, Step.SAVE_ACCOUNT to 1)

      assertEquals(ConnectResult.Connected(accountChanged = false), device.connect(pairA, alice))

      assertEquals(initial.copy(mode = AppMode.ONLINE), device.stored)
    }

  @Test
  fun `when the mode cannot be written without a clearing then the new pair and account stay beside the queue`() =
    runTest {
      val initial = unsentA.copy(account = OnlineAccount("https://a.example", aliceWithoutTime), mode = AppMode.OFFLINE)
      val device = failingDevice(initial, Step.SAVE_MODE to 1)

      assertEquals(ConnectResult.Failed, device.connect(renewedPairA, alice))

      assertEquals(initial.copy(credentials = renewedPairA, account = accountA), device.stored)
    }

  @Test
  fun `when the write of the pair throws CancellationException then it propagates and the old pair is stored`() =
    runTest {
      val device = RecordingDevice(sentA, mapOf((Step.SAVE_CREDENTIALS to 1) to CancellationException("closed")))

      assertFailsWith<CancellationException> { device.connect(pairB, bob) }

      assertEquals(pairA, device.stored.credentials)
    }

  @Test
  fun `when the removal of the account or the write of the mode throws CancellationException then it propagates`() =
    runTest {
      listOf(Step.REMOVE_ACCOUNT, Step.SAVE_MODE).forEach { step ->
        val device = RecordingDevice(sentA, mapOf((step to 1) to CancellationException("closed")))

        assertFailsWith<CancellationException>("$step") { device.connect(pairB, bob) }
      }
    }

  @Test
  fun `when the clearing is cancelled then CancellationException propagates and nothing is written`() =
    runTest {
      listOf(Step.READ_QUEUE, Step.CLEAR_DATA).forEach { step ->
        val device = RecordingDevice(sentA, mapOf((step to 1) to CancellationException("closed")))

        assertFailsWith<CancellationException>("$step") { device.connect(pairB, bob) }

        assertEquals(emptyList(), device.history, "$step")
      }
    }

  private suspend fun assertFailureAfterClearing(
    step: Step,
    expected: StoredState,
  ) {
    val device = failingDevice(sentA, step to 1)

    assertEquals(ConnectResult.Failed, device.connect(pairB, bob))

    assertEquals(expected, device.stored)
    assertEquals(clearedA, device.history.first())
    assertEquals(emptyList(), device.writesOutsideClearing)
  }

  private fun failingDevice(
    initial: StoredState,
    vararg steps: Pair<Step, Int>,
  ) = RecordingDevice(initial, steps.associateWith { IllegalStateException("disk full") })

  private suspend fun RecordingDevice.connect(
    credentials: Credentials,
    user: ServerUser?,
    dropCopy: Boolean = false,
  ): ConnectResult =
    ConnectOnlineUseCase(credentialsRepository, onlineAccountStore, appModeRepository, offlineFirstMemoOperations)(
      CheckedCredentials(credentials, account = null, user = user),
      dropCopy,
    )
}
