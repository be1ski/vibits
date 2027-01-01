package space.be1ski.vibits.feature.journal.domain.test

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.Kept
import space.be1ski.vibits.feature.journal.domain.OnlineJournal
import space.be1ski.vibits.feature.journal.domain.unreadView

/** Changes nothing by itself: a test sets [view] and reads [calls]. */
class FakeJournalRepository(
  view: JournalView = unreadView,
) : OnlineJournal {
  override val view = MutableStateFlow(view)
  val calls = mutableListOf<String>()
  val sent = mutableListOf<Pair<Command, String?>>()

  /** What `send`, `replace` and `dropCopy` answer. */
  var isWritten = true

  /** `send` and `synchronize` wait for it. */
  var gate = CompletableDeferred(Unit)
  var keptResult: () -> Kept = { Kept(account = this.view.value.owner, unsent = this.view.value.unsent.size) }

  override suspend fun send(
    command: Command,
    owner: String?,
  ): Boolean {
    gate.await()
    sent += command to owner
    return isWritten
  }

  override suspend fun synchronize() {
    calls += "synchronize"
    gate.await()
  }

  override suspend fun sendAgain(commandId: String) {
    calls += "sendAgain $commandId"
  }

  override suspend fun replace(
    commandId: String,
    command: Command,
  ): Boolean {
    calls += "replace $commandId"
    sent += command to view.value.owner
    return isWritten
  }

  override suspend fun discard(commandId: String) {
    calls += "discard $commandId"
  }

  override suspend fun dropCopy(): Boolean {
    calls += "dropCopy"
    return isWritten
  }

  override suspend fun kept(): Kept = keptResult()

  override suspend fun endPass() {
    calls += "endPass"
  }
}
