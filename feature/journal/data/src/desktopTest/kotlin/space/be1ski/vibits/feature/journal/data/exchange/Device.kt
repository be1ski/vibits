package space.be1ski.vibits.feature.journal.data.exchange

import kotlinx.coroutines.CoroutineScope
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.CommandAnswer
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.journal.data.Answer
import space.be1ski.vibits.feature.journal.data.MemoryDocuments
import space.be1ski.vibits.feature.journal.data.ServerJournal
import space.be1ski.vibits.feature.journal.data.VibitsApi
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.Unsent
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

internal class TestClock(
  var time: Instant,
) : Clock {
  override fun now(): Instant = time
}

/** The app on one device. */
internal class Device(
  api: VibitsApi,
  connection: Credentials,
  scope: CoroutineScope,
  clock: Clock,
) {
  /** Without a connection the app runs no pass. */
  var isConnected = true

  /** What the server has answered as done, in this order. */
  val done = mutableListOf<Command>()

  private val recorded =
    object : VibitsApi by api {
      override suspend fun send(
        connection: Credentials,
        command: Command,
      ): Answer<CommandAnswer> = api.send(connection, command).also { if (it is Answer.Done) done += command }
    }
  val journal =
    ServerJournal(
      recorded,
      MemoryDocuments(),
      connection = { connection.takeIf { isConnected } },
      sendDelay = { Duration.ZERO },
      scope,
      clock,
    )
  val view: JournalView get() = journal.view.value

  fun held(): List<Unsent> = view.unsent.filter { it.error != null }

  suspend fun send(command: Command) = assertTrue(journal.send(command, view.owner), "$command was not taken")

  suspend fun synchronize() {
    journal.synchronize()
    if (isConnected) assertEquals(SyncState.Idle, view.state)
    assertTrue(view.loaded, "the journal is not loaded")
    held().forEach { assertTrue(it.error?.isExpected() == true, "$it") }
  }
}
