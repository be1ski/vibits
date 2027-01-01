package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.time.Instant

/** The copy of this device with its view. Everything mutable of the journal is used inside [change] alone. */
internal class ShownCopy(
  documents: Documents,
) {
  private val copy = DeviceCopy(documents)
  private val lock = Mutex()
  private val shown = MutableStateFlow(unreadView)
  val view: StateFlow<JournalView> = shown.asStateFlow()

  var state: SyncState = unreadView.state
  var meta: Meta? = null
  var passEndedAt: Instant? = null

  /** From reading the present state to publishing the view nothing else comes in between, and once begun it is not cancelled. */
  suspend fun <T> change(block: suspend DeviceCopy.() -> T): T =
    lock.withLock {
      currentCoroutineContext().ensureActive()
      withContext(NonCancellable) {
        copy.block().also {
          shown.value = JournalView(copy.journal, copy.account, copy.unsent, state, copy.isLoaded, meta, passEndedAt)
        }
      }
    }
}
