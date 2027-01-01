package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.JournalLogTags
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.Kept
import space.be1ski.vibits.feature.journal.domain.OnlineJournal
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.Unsent
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * The journal of Online. What the person does goes into a queue on the disk, and a pass sends it.
 *
 * [connection] gives null unless the app is in Online and has an address with its key: without one no pass starts.
 * [scope] is that of the app: a pass goes on when the caller who asked for it is cancelled.
 */
class ServerJournal(
  api: VibitsApi,
  documents: Documents,
  connection: () -> Credentials?,
  private val sendDelay: () -> Duration,
  scope: CoroutineScope,
  private val clock: Clock,
) : OnlineJournal {
  private val shown = ShownCopy(documents)
  private val passes = Passes(api, shown, connection, scope, clock)

  override val view: StateFlow<JournalView> get() = shown.view

  override suspend fun send(
    command: Command,
    owner: String?,
  ): Boolean =
    shown.change {
      val news = if (isLoaded) command.newTo(journal) else command
      when {
        owner == null || owner != account -> false
        news == null -> true
        else -> keep(unsent = unsent + unsentNow(news)).also { if (it) passes.startAfter(sendDelay.orNone()) }
      }
    }

  /** Returns when no pass runs any more. */
  override suspend fun synchronize() {
    shown.change { passes.start(this) }?.join()
  }

  override suspend fun sendAgain(commandId: String) {
    answerHeld(commandId) { it.copy(error = null) }
  }

  override suspend fun replace(
    commandId: String,
    command: Command,
  ): Boolean = answerHeld(commandId) { unsentNow(command) }

  override suspend fun discard(commandId: String) {
    answerHeld(commandId) { null }
  }

  private suspend fun answerHeld(
    commandId: String,
    answer: (Unsent) -> Unsent?,
  ): Boolean =
    shown.change {
      val held = unsent.find { it.command.id == commandId && it.error != null }
      val isKept = held != null && keep(unsent = unsent.mapNotNull { if (it == held) answer(it) else it })
      if (isKept) passes.start(this)
      isKept
    }

  override suspend fun dropCopy(): Boolean =
    shown.change {
      passes.stop()
      val isDropped = delete()
      if (isDropped) {
        // As before the first pass.
        shown.state = SyncState.Running
        shown.meta = null
      }
      passes.startUnasked()
      isDropped
    }

  override suspend fun kept(): Kept =
    shown.change {
      check(readQueue()) { "The queue does not read" }
      Kept(account, unsent.size)
    }

  override suspend fun endPass() =
    shown.change {
      passes.stop()
      passes.startUnasked()
    }

  private fun unsentNow(command: Command) = Unsent(command, Moment(Instant.fromEpochSeconds(clock.now().epochSeconds)), error = null)
}

/** One that does not read is none: it only makes one pass of a row of changes. */
private suspend fun (() -> Duration).orNone(): Duration =
  runSuspendCatching { this() }.getOrElse {
    Log.w(JournalLogTags.JOURNAL, "The delay does not read: ${it.logName()}")
    Duration.ZERO
  }

/** Without the marks that [journal] shows already, null when none is left. They would undo what another device does after them. */
private fun Command.newTo(journal: Journal): Command? =
  if (this is SetMarks) {
    val day = journal.days.find { it.date == date }
    val done =
      day
        ?.marks
        .orEmpty()
        .filter { it.done }
        .map { it.habit }
    marks.filter { it.done != it.habit in done }.ifEmpty { null }?.let { copy(marks = it) }
  } else {
    this
  }
