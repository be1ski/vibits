package space.be1ski.vibits.feature.mode.domain.usecase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.journal.domain.Kept
import space.be1ski.vibits.feature.journal.domain.OnlineJournal
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.mode.domain.model.ConnectResult
import space.be1ski.vibits.feature.mode.domain.repository.AppModeRepository
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class ConnectServerUseCaseTest {
  private val old = Credentials("https://old.example", "old-key")
  private val new = Credentials("https://vibits.example.com", "key")

  @Test
  fun `when this device holds no account or the same one then it connects without a question and nothing is dropped`() =
    runTest {
      listOf(null, "account-1").forEach { stored ->
        val device = Device(account = stored, unsent = 2)

        assertEquals<ConnectResult>(ConnectResult.Connected(accountChanged = false), device.connect(account = "account-1"))

        assertEquals(listOf("pair", "endPass", "mode"), device.steps)
        assertEquals(new, device.pair)
        assertEquals(AppMode.ONLINE, device.mode)
        assertEquals(Kept(stored, unsent = 2), device.kept)
      }
    }

  @Test
  fun `when this device holds another account then the count is asked about and nothing is saved`() =
    runTest {
      listOf(0, 3).forEach { unsent ->
        val device = Device(account = "account-1", unsent = unsent)

        assertEquals<ConnectResult>(ConnectResult.OtherData(unsent), device.connect(account = "account-2"))

        device.assertUntouched()
      }
    }

  @Test
  fun `when the person agreed then the pair goes first and the mode last`() =
    runTest {
      val device = Device(account = "account-1", unsent = 3)

      assertEquals<ConnectResult>(
        ConnectResult.Connected(accountChanged = true),
        device.connect(account = "account-2", dropCopy = true),
      )

      assertEquals(listOf("pair", "dropCopy", "mode"), device.steps)
      assertEquals(new, device.pair)
      assertEquals(Kept(account = null, unsent = 0), device.kept)
      assertEquals(AppMode.ONLINE, device.mode)
    }

  @Test
  fun `when the person agreed but the account is the one of this device by now then nothing is dropped`() =
    runTest {
      val device = Device(account = "account-2", unsent = 3)

      assertEquals<ConnectResult>(
        ConnectResult.Connected(accountChanged = false),
        device.connect(account = "account-2", dropCopy = true),
      )

      assertEquals(listOf("pair", "endPass", "mode"), device.steps)
      assertEquals(Kept("account-2", unsent = 3), device.kept)
    }

  @Test
  fun `when the app is Online already then its mode is not written again`() =
    runTest {
      val device = Device(account = "account-1", mode = AppMode.ONLINE)

      device.connect(account = "account-1")

      assertEquals(listOf("pair", "endPass"), device.steps)
    }

  @Test
  fun `when a step fails then the mode is the one before and the same button connects later and after a restart`() =
    runTest {
      listOf("pair" to false, "pair" to true, "endPass" to false, "dropCopy" to true, "mode" to false, "mode" to true)
        .forEach { (step, isOther) ->
          listOf(false, true).forEach { isRestarted ->
            val device = Device(account = if (isOther) "account-1" else null, unsent = 1, failing = step)

            val failed = device.connect(account = "account-2", dropCopy = isOther)

            assertEquals<ConnectResult>(ConnectResult.Failed, failed, step)
            assertEquals(AppMode.OFFLINE, device.mode, step)
            assertEquals(if (step == "pair") old else new, device.pair, step)

            device.failing = null
            if (isRestarted) device.restart()
            val answer = device.connect(account = "account-2")
            val connected = if (answer is ConnectResult.OtherData) device.connect(account = "account-2", dropCopy = true) else answer

            assertIs<ConnectResult.Connected>(connected, step)
            assertEquals(AppMode.ONLINE, device.mode, step)
            assertEquals(new, device.pair, step)
          }
        }
    }

  @Test
  fun `when the copy is not dropped then it ends there and the question comes again`() =
    runTest {
      val device = Device(account = "account-1", unsent = 3).apply { isDropped = false }

      assertEquals<ConnectResult>(ConnectResult.Failed, device.connect(account = "account-2", dropCopy = true))

      assertEquals(listOf("pair", "dropCopy"), device.steps)
      assertEquals<ConnectResult>(ConnectResult.OtherData(unsent = 3), device.connect(account = "account-2"))
    }

  @Test
  fun `when the queue does not read then nothing is saved whatever the person agreed to`() =
    runTest {
      listOf(false, true).forEach { dropCopy ->
        val device = Device(account = "account-1", isReadable = false)

        assertEquals<ConnectResult>(ConnectResult.Unreadable, device.connect(account = "account-2", dropCopy = dropCopy))

        device.assertUntouched()
      }
    }

  @Test
  fun `when it is cancelled then that is no failure`() =
    runTest {
      listOf("kept", "pair", "endPass", "mode").forEach { step ->
        val device = Device(account = null, failing = step, failure = CancellationException("closed"))

        assertFailsWith<CancellationException>(step) { device.connect(account = "account-1") }
      }
    }

  /** What this device holds: a pair, a mode, the journal of Online. [steps] are the writes in their order. */
  private inner class Device(
    account: String?,
    unsent: Int = 0,
    mode: AppMode = AppMode.OFFLINE,
    isReadable: Boolean = true,
    var failing: String? = null,
    private val failure: Exception = IllegalStateException("disk full"),
  ) {
    val steps = mutableListOf<String>()
    var pair = old
      private set
    var kept = Kept(account, unsent)
      private set
    var isDropped = true
    private val modes = FakeAppModeRepository(mode)
    private val firstMode = mode
    val mode: AppMode get() = modes.storedMode

    private val journal =
      object : OnlineJournal by FakeJournalRepository() {
        override suspend fun kept(): Kept {
          failAt("kept")
          return if (isReadable) this@Device.kept else error("The queue does not read")
        }

        override suspend fun endPass() = step("endPass")

        override suspend fun dropCopy(): Boolean {
          step("dropCopy")
          if (isDropped) this@Device.kept = Kept(account = null, unsent = 0)
          return isDropped
        }
      }
    private var connectServer = createUseCase()

    /** Only what is stored is left. */
    fun restart() {
      connectServer = createUseCase()
    }

    private fun createUseCase() =
      ConnectServerUseCase(
        journal = journal,
        credentialsRepository =
          object : CredentialsRepository {
            override fun load(): Credentials = pair

            override fun save(credentials: Credentials) {
              step("pair")
              pair = credentials
            }
          },
        appModeRepository =
          object : AppModeRepository by modes {
            override fun saveMode(mode: AppMode) = error("Connecting waits until the mode is stored")

            override suspend fun saveModeOnDisk(mode: AppMode) {
              step("mode")
              modes.saveMode(mode)
            }
          },
      )

    suspend fun connect(
      account: String,
      dropCopy: Boolean = false,
    ): ConnectResult = connectServer(CheckedCredentials(new, account), dropCopy)

    fun assertUntouched() {
      assertEquals(emptyList(), steps)
      assertEquals(old, pair)
      assertEquals(firstMode, mode)
    }

    private fun step(name: String) {
      failAt(name)
      steps += name
    }

    private fun failAt(name: String) {
      if (failing == name) throw failure
    }
  }
}
