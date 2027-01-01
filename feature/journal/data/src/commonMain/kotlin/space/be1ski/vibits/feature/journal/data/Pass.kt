package space.be1ski.vibits.feature.journal.data

import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.journal.domain.SyncState

private const val STORAGE_OK = "ok"

/**
 * One pass: who is there, then the queue, then the two reads, so that they hold what this device has sent.
 * [onFreed] is called inside [ShownCopy.change], when a read has brought what an entry of the queue waited for.
 */
internal class Pass(
  private val api: VibitsApi,
  private val connection: Credentials,
  private val shown: ShownCopy,
  private val onFreed: () -> Unit,
) {
  /** Gives the state it ends with. */
  suspend fun run(): SyncState {
    val answer = ask { meta(it) }
    val end = if (answer is Answer.Done) shown.change { check(answer.value) } else answer.failure()
    return end ?: send() ?: read()
  }

  /** Null when the pass can go on. */
  private suspend fun DeviceCopy.check(meta: Meta): SyncState? {
    shown.meta = meta
    val theirs = meta.account
    return when {
      meta.storage != STORAGE_OK -> SyncState.Storage(meta.storage)
      theirs == null -> SyncState.NoConnection
      account == null -> if (keep(account = theirs)) null else SyncState.NoConnection
      account != theirs -> SyncState.OtherData
      else -> null
    }
  }

  /** Null when nothing is left that can be sent. */
  private suspend fun send(): SyncState? {
    while (true) {
      val command = shown.change { nextToSend() }?.command ?: return null
      val answer = ask { send(it, command) }
      val isKept =
        when (answer) {
          is Answer.Done -> shown.change { take(command, answer.value) }
          is Answer.Held -> shown.change { hold(command, answer.error) }
          else -> false
        }
      if (!isKept) return answer.failure()
    }
  }

  private suspend fun read(): SyncState {
    val habits =
      ask { dailyHabits(it) }.kept { answer ->
        val before = sendable()
        keep(answer).also { if (!before.containsAll(sendable())) onFreed() }
      }
    if (habits == SyncState.Key) return habits
    val thoughts = ask { thoughts(it) }.kept { keep(it) }
    return thoughts ?: habits ?: SyncState.Idle
  }

  /** A request that gives no answer of its own has the class "later". */
  private suspend fun <T> ask(request: suspend VibitsApi.(Credentials) -> Answer<T>): Answer<T> =
    runApart { api.request(connection) } ?: Answer.Later(isHttpRefused = false)

  /** Null when the document of the read holds its answer now. */
  private suspend fun <T> Answer<T>.kept(keep: suspend DeviceCopy.(T) -> Boolean): SyncState? =
    if (this is Answer.Done && shown.change { keep(value) }) null else failure()
}

/** How a pass ends after an answer that was not done or could not be written. */
private fun Answer<*>.failure(): SyncState = if (this is Answer.Key) SyncState.Key else SyncState.NoConnection
