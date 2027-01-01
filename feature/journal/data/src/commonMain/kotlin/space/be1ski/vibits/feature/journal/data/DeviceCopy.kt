package space.be1ski.vibits.feature.journal.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.CommandAnswer
import space.be1ski.vibits.contract.DailyCommand
import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.DayAnswer
import space.be1ski.vibits.contract.DeletedAnswer
import space.be1ski.vibits.contract.ElapsedCommand
import space.be1ski.vibits.contract.ElapsedHabitAnswer
import space.be1ski.vibits.contract.EventAnswer
import space.be1ski.vibits.contract.HabitListAnswer
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.contract.ThoughtAnswer
import space.be1ski.vibits.contract.ThoughtCommand
import space.be1ski.vibits.contract.Thoughts
import space.be1ski.vibits.contract.oldestListFirst
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.JournalLogTags
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.effect
import space.be1ski.vibits.feature.journal.domain.nextToSend
import space.be1ski.vibits.feature.journal.domain.oldestThoughtFirst

/**
 * What this device holds of an account: the cache, which is the last answer of each read, and the queue.
 * Only what is written stands here: a function that answers false has left the document and its value as they were.
 */
internal class DeviceCopy(
  private val documents: Documents,
) {
  private var habits: DailyHabits? = null
  private var thoughts: Thoughts? = null
  private var queue: Queue? = null

  val account: String? get() = queue?.account
  val unsent: List<Unsent> get() = queue?.unsent.orEmpty()
  val isLoaded: Boolean get() = habits != null && thoughts != null && queue != null

  /** The cache with the effect of every entry of the queue. */
  val journal: Journal get() = unsent.fold(cache) { journal, entry -> effect(journal, entry.command) }

  private val cache: Journal
    get() = Journal(habits?.lists.orEmpty(), habits?.days.orEmpty(), thoughts?.thoughts.orEmpty())

  /** False when the queue cannot be read, the only copy of what the person did. What cannot be read of the cache counts as none. */
  suspend fun load(): Boolean {
    val isQueueRead = succeeds("QUEUE does not read") { readQueue() }
    if (isQueueRead) {
      succeeds("HABITS does not read") { habits = habits ?: documents.get(DocumentName.HABITS) }
      succeeds("THOUGHTS does not read") { thoughts = thoughts ?: documents.get(DocumentName.THOUGHTS) }
    }
    return isQueueRead
  }

  /** Throws when it cannot be read. */
  suspend fun readQueue() {
    queue = queue ?: documents.get(DocumentName.QUEUE) ?: emptyQueue
  }

  suspend fun keep(
    account: String? = this.account,
    unsent: List<Unsent> = this.unsent,
  ): Boolean {
    val new = Queue(account, unsent)
    return documents.put(DocumentName.QUEUE, new).also { if (it) queue = new }
  }

  suspend fun keep(new: DailyHabits): Boolean = new == habits || documents.put(DocumentName.HABITS, new).also { if (it) habits = new }

  suspend fun keep(new: Thoughts): Boolean = new == thoughts || documents.put(DocumentName.THOUGHTS, new).also { if (it) thoughts = new }

  fun nextToSend(): Unsent? = unsent.nextToSend(cache.lists)

  /** Everything that nothing holds back. */
  fun sendable(): Set<Unsent> {
    val sendable = mutableSetOf<Unsent>()
    while (true) {
      sendable += (unsent - sendable).nextToSend(cache.lists) ?: return sendable
    }
  }

  /**
   * The cache goes first: between the two writes the command is in both, and not in none.
   * A document that could not be read has missed the answer, and is removed before it can be read again.
   */
  suspend fun take(
    command: Command,
    answer: CommandAnswer,
  ): Boolean {
    val after = cache.after(command, answer)
    val isCacheRight =
      when (command) {
        is DailyCommand -> if (habits == null) documents.remove(DocumentName.HABITS) else keep(DailyHabits(after.lists, after.days))
        is ThoughtCommand -> if (thoughts == null) documents.remove(DocumentName.THOUGHTS) else keep(Thoughts(after.thoughts))
        is ElapsedCommand -> true
      }
    return isCacheRight && keep(unsent = unsent.filter { it.command.id != command.id })
  }

  suspend fun hold(
    command: Command,
    error: JsonObject,
  ): Boolean = keep(unsent = unsent.map { if (it.command.id == command.id) it.copy(error = error) else it })

  /** The queue goes last, and the account with it: as long as something is left, it is known whose it is. */
  suspend fun delete(): Boolean =
    documents.remove(DocumentName.HABITS).also { if (it) habits = null } &&
      documents.remove(DocumentName.THOUGHTS).also { if (it) thoughts = null } &&
      documents.remove(DocumentName.QUEUE).also { if (it) queue = emptyQueue }
}

@Serializable
private data class Queue(
  val account: String?,
  val unsent: List<Unsent>,
)

private val emptyQueue = Queue(account = null, unsent = emptyList())

/** Throws when the document cannot be read. */
private suspend inline fun <reified T> Documents.get(name: DocumentName): T? = read(name)?.let { Json.decodeFromString<T>(it) }

private suspend inline fun <reified T> Documents.put(
  name: DocumentName,
  value: T,
): Boolean = succeeds("$name was not written") { write(name, Json.encodeToString(value)) }

private suspend fun Documents.remove(name: DocumentName): Boolean = succeeds("$name was not deleted") { delete(name) }

/** The log gets the kind of the failure only: its message can hold a text of the person. */
private suspend fun succeeds(
  failure: String,
  block: suspend () -> Unit,
): Boolean {
  val result = runApart { runSuspendCatching { block() } }
  val isSuccess = result?.isSuccess == true
  if (!isSuccess) Log.w(JournalLogTags.JOURNAL, "$failure: ${result?.exceptionOrNull()?.logName() ?: "it was cancelled"}")
  return isSuccess
}

/** The thing of the answer in place of the one with its id or date. The answer counts and not the effect: the two can differ. */
private fun Journal.after(
  command: Command,
  answer: CommandAnswer,
): Journal =
  when (answer) {
    is DayAnswer -> {
      val date = (command as? SetMarks)?.date
      copy(days = (days.filter { it.date != date } + listOfNotNull(answer.day)).sortedBy { it.date })
    }
    is HabitListAnswer -> copy(lists = (lists.filter { it.id != answer.list.id } + answer.list).sortedWith(oldestListFirst))
    is ThoughtAnswer -> copy(thoughts = (thoughts.filter { it.id != answer.thought.id } + answer.thought).sortedWith(oldestThoughtFirst))
    is DeletedAnswer -> effect(this, command)
    is ElapsedHabitAnswer, is EventAnswer -> this
  }
