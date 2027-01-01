package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.JournalLogTags
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.OfflineData
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.conflicts
import space.be1ski.vibits.feature.journal.domain.effect
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.concurrent.Volatile

/**
 * The journal of Offline and of Demo over one document, in Offline the only copy there is. It is read once; from then on the
 * journal in memory counts, and every change writes it whole. Nothing waits here and nothing is held.
 *
 * [asksConflicts] is the net under a defect of a screen, which would otherwise replace a text unseen.
 */
class LocalJournal(
  private val documents: Documents,
  private val owner: String,
  private val asksConflicts: Boolean,
) : JournalRepository,
  OfflineData {
  private val lock = Mutex()
  private val shown = MutableStateFlow(unreadView.copy(owner = owner))
  override val view: StateFlow<JournalView> = shown.asStateFlow()

  /** A [synchronize] that waited behind a deletion finds another number. Else a change behind it would make the document anew. */
  @Volatile
  private var deletions = 0

  override suspend fun send(
    command: Command,
    owner: String?,
  ): Boolean =
    alone {
      val journal = shown.value.journal
      val after = effect(journal, command)
      val refusal =
        when {
          owner != this.owner -> "it belongs to another journal"
          !shown.value.loaded -> "nothing is loaded"
          asksConflicts && conflicts(journal, command) -> "it was made on something else"
          !after.isStrict() -> "it names something twice"
          after == journal -> null
          else -> runSuspendCatching { documents.write(DocumentName.OFFLINE, Json.encodeToString(after)) }.failure()
        }
      if (refusal == null) shown.value = shown.value.copy(journal = after) else log("A change is not kept: $refusal")
      refusal == null
    }

  /** Reads the document as long as that has not worked. */
  override suspend fun synchronize() {
    val begun = deletions
    alone {
      if (!shown.value.loaded && begun == deletions) {
        val read = runSuspendCatching { documents.read(DocumentName.OFFLINE)?.let(::strictJournal) ?: emptyJournal }
        read.failure()?.let { log("The document does not read: $it") }
        shown.value =
          read.fold(
            onSuccess = { shown.value.copy(journal = it, state = SyncState.Idle, loaded = true) },
            onFailure = { shown.value.copy(state = SyncState.Unreadable) },
          )
      }
    }
  }

  override suspend fun sendAgain(commandId: String) = Unit

  override suspend fun replace(
    commandId: String,
    command: Command,
  ): Boolean = false

  override suspend fun discard(commandId: String) = Unit

  /** What lies here is no copy. */
  override suspend fun dropCopy(): Boolean = true

  override suspend fun text(): String? = alone { documents.read(DocumentName.OFFLINE) }

  /** Nothing is loaded afterwards, until the journal is entered again. */
  override suspend fun delete() =
    alone {
      documents.delete(DocumentName.OFFLINE)
      deletions++
      shown.value = unreadView.copy(owner = owner)
    }

  /** Cancelled between the document and the view, the next change would write the older journal over the newer one. */
  private suspend fun <T> alone(block: suspend () -> T): T = lock.withLock { withContext(NonCancellable) { block() } }
}

private fun strictJournal(text: String): Journal = Json.decodeFromString<Journal>(text).also { require(it.isStrict()) }

/** No date and no id is there twice. What breaks this is neither read nor written. */
private fun Journal.isStrict(): Boolean {
  val names = listOf(lists.map { it.id }, days.map { it.date }, thoughts.map { it.id })
  val inner = lists.map { list -> list.habits.map { it.id } } + days.map { day -> day.marks.map { it.habit } }
  return (names + inner).all { it.size == it.toSet().size }
}

/** The kind alone: the message of a failure can hold a text. */
private fun Result<*>.failure(): String? = exceptionOrNull()?.let { "${it.logName()}" }

private fun log(message: String) = Log.w(JournalLogTags.JOURNAL, message)
