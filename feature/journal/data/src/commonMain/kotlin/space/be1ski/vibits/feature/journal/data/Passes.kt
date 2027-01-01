package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.journal.domain.JournalLogTags
import space.be1ski.vibits.feature.journal.domain.SyncState
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val PAUSES = listOf(5.seconds, 30.seconds, 2.minutes, 5.minutes)

/** When a pass runs: one at a time, in [scope]. Its functions are called inside [ShownCopy.change]. */
internal class Passes(
  private val api: VibitsApi,
  private val shown: ShownCopy,
  private val connection: () -> Credentials?,
  private val scope: CoroutineScope,
  private val clock: Clock,
) {
  /** The pass that runs and those that were asked for meanwhile. */
  private var running: Job? = null
  private var isOneMoreAsked = false
  private var delayed: Job? = null
  private var retry: Job? = null
  private var failures = 0

  /** During a pass it asks for one more after it. Null when there is nothing to start. */
  suspend fun start(copy: DeviceCopy): Job? {
    val pass = running
    val first = if (pass == null) usableConnection() else null
    return when {
      pass != null -> pass.also { isOneMoreAsked = true }
      first == null -> null
      !copy.load() -> null.also { shown.state = SyncState.Unreadable }
      else -> {
        begin()
        scope.launch { runAll(first) }.also { running = it }
      }
    }
  }

  /** The delay begins anew with every call. */
  fun startAfter(delay: Duration) {
    delayed?.cancel()
    delayed = startIn(delay)
  }

  /** Ends the running pass and forgets the starts that were set. */
  suspend fun stop() {
    running?.let {
      it.cancelAndJoin()
      running = null
      end(SyncState.NoConnection)
    }
    delayed?.cancel()
    retry?.cancel()
    failures = 0
  }

  /** For a caller who starts the next pass. Should that not come, as when the mode could not be stored, one starts by itself. */
  fun startUnasked() {
    retry = startIn(PAUSES.first())
  }

  private fun begin() {
    delayed?.cancel()
    retry?.cancel()
    isOneMoreAsked = false
    shown.state = SyncState.Running
  }

  private suspend fun runAll(first: Credentials) {
    var next: Credentials? = first
    while (next != null) {
      val state = Pass(api, next, shown, onFreed = { isOneMoreAsked = true }).run()
      next =
        shown.change {
          end(state)
          val more = if (isOneMoreAsked) usableConnection() else null
          if (more == null) running = null else begin()
          more
        }
    }
  }

  /** Null when no pass can start. One whose connection does not read has begun and ended without one, so it is tried again. */
  private suspend fun usableConnection(): Credentials? =
    runSuspendCatching { connection() }.getOrElse {
      Log.w(JournalLogTags.JOURNAL, "The connection does not read: ${it.logName()}")
      begin()
      end(SyncState.NoConnection)
      null
    }

  private fun end(state: SyncState) {
    Log.i(JournalLogTags.JOURNAL, "A pass ended: ${state.forLog()}")
    shown.state = state
    shown.passEndedAt = clock.now()
    if (state is SyncState.NoConnection || state is SyncState.Storage) tryAgain() else failures = 0
  }

  private fun tryAgain() {
    retry = startIn(PAUSES.getOrElse(failures++) { PAUSES.last() })
  }

  private fun startIn(pause: Duration): Job =
    scope.launch {
      delay(pause)
      shown.change { start(this) }
    }
}

/** The log gets no word that is not of the contract. */
private fun SyncState.forLog(): SyncState = if (this is SyncState.Storage && reason !in knownReasons) copy(reason = "other") else this
