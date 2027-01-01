package space.be1ski.vibits.feature.journal.domain

import kotlinx.coroutines.flow.StateFlow
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.core.platform.mode.AppMode

interface JournalRepository {
  val view: StateFlow<JournalView>

  /** False: the change is not kept, also when [owner] is not the one of this journal. */
  suspend fun send(
    command: Command,
    owner: String?,
  ): Boolean

  suspend fun synchronize()

  /** A held command, unchanged. */
  suspend fun sendAgain(commandId: String)

  /** [command] takes the place of a held one. False as in [send]. */
  suspend fun replace(
    commandId: String,
    command: Command,
  ): Boolean

  suspend fun discard(commandId: String)

  /** Deletes what this device holds of the account, the unsent commands too. False: a deletion failed, and it can be repeated. */
  suspend fun dropCopy(): Boolean
}

/** The journal of Online. Its queue is on the disk in every mode. */
interface OnlineJournal : JournalRepository {
  /** Throws when the queue cannot be read. */
  suspend fun kept(): Kept

  /** After another address or key was saved: ends the running pass. [Journals.enter] starts the next. */
  suspend fun endPass()
}

/** [account] is null when nothing was ever read from a server. */
data class Kept(
  val account: String?,
  val unsent: Int,
)

/** The owners of the two journals without an account. */
const val OFFLINE_OWNER = "offline"
const val DEMO_OWNER = "demo"

/** Whether a journal of [owner] belongs to this mode. Online has every account, and none as long as nothing was read. */
fun AppMode.owns(owner: String?): Boolean =
  when (this) {
    AppMode.OFFLINE -> owner == OFFLINE_OWNER
    AppMode.DEMO -> owner == DEMO_OWNER
    AppMode.ONLINE, AppMode.NOT_SELECTED -> owner != OFFLINE_OWNER && owner != DEMO_OWNER
  }

interface Journals {
  /** The journal of the mode the app is in. While no mode is chosen, that of Online, which then takes no change and runs no pass. */
  val current: StateFlow<JournalRepository>

  /** Starts to read what is entered, also after a connection from Online to Online. Demo gets a new journal with every call. */
  fun enter(mode: AppMode)
}

fun interface ServerCheck {
  suspend fun check(
    address: String,
    key: String,
  ): Checked
}

sealed interface Checked {
  data class Ready(
    val meta: Meta,
  ) : Checked

  data class StorageDown(
    val reason: String,
  ) : Checked

  data object UnknownKey : Checked

  data object NoServer : Checked

  data object HttpsRequired : Checked
}

interface OfflineData {
  /** The document as it lies, null when there is none. Throws when it does not open. */
  suspend fun text(): String?

  suspend fun delete()
}

/** An id for a command, a list or a thought: a UUID in lower case. */
fun interface NewId {
  operator fun invoke(): String
}
