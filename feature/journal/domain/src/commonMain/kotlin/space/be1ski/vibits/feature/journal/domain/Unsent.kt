package space.be1ski.vibits.feature.journal.domain

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DailyCommand
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.ElapsedCommand
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.contract.ThoughtCommand

/**
 * A command the server has not confirmed. It waits while [error] is null. Otherwise it is held, and [error] is the object under
 * `error` of the answer as it came, so that one with a code this version does not know is kept too.
 */
@Serializable
data class Unsent(
  val command: Command,
  val madeAt: Moment,
  val error: JsonObject?,
)

private val json = Json { ignoreUnknownKeys = true }

/** Why the entry is held, null while it waits. */
fun Unsent.held(): Held? {
  val answered = error ?: return null
  val read =
    runCatching {
      when (val refusal = json.decodeFromJsonElement<ApiError>(answered)) {
        is ApiError.Conflict -> command.changed(refusal.now)
        else -> Held.Refused(codeOf(answered), refusal)
      }
    }.getOrNull()
  return read ?: Held.Refused(codeOf(answered), error = null)
}

/** What a conflict of this command found. Throws when [now] is no thing of its kind. Null for the commands that the app gets none for. */
fun Command.changed(now: JsonElement): Held? =
  when (this) {
    is ThoughtCommand -> Held.ThoughtChanged(json.decodeFromJsonElement<String?>(now))
    is PutHabitList, is DeleteHabitList -> Held.ListChanged(json.decodeFromJsonElement<HabitList?>(now))
    is SetMarks, is ElapsedCommand -> null
  }

private fun codeOf(error: JsonObject): String {
  val code = error["code"]
  return if (code is JsonPrimitive && code.isString) code.content else "unknown"
}

/**
 * The first entry that waits and is not blocked. An entry is blocked while an earlier one about the same thing is held or blocked.
 * [lists] are those of the cache.
 */
fun List<Unsent>.nextToSend(lists: List<HabitList>): Unsent? {
  val known = lists.flatMap { it.habits }.map { Thing.HabitOfList(it.id) }.toSet()
  val heldBack = mutableSetOf<Thing>()
  for (entry in this) {
    if (entry.error == null && entry.command.needs().none { it in heldBack }) return entry
    heldBack += entry.command.holdsBack() - known
  }
  return null
}

private sealed interface Thing {
  data class HabitOnDate(
    val habit: String,
    val date: LocalDate,
  ) : Thing

  data class HabitOfList(
    val habit: String,
  ) : Thing

  data class OneThought(
    val thought: String,
  ) : Thing

  data object AllLists : Thing
}

private fun Command.needs(): List<Thing> =
  when (this) {
    is SetMarks -> holdsBack() + marks.map { Thing.HabitOfList(it.habit) }
    is DailyCommand -> listOf(Thing.AllLists)
    is PutThought -> listOf(Thing.OneThought(thought))
    is DeleteThought -> listOf(Thing.OneThought(thought))
    is ElapsedCommand -> emptyList()
  }

private fun Command.holdsBack(): List<Thing> =
  when (this) {
    is SetMarks -> marks.map { Thing.HabitOnDate(it.habit, date) }
    is PutHabitList -> habits.map { Thing.HabitOfList(it.id) } + Thing.AllLists
    is DeleteHabitList, is ThoughtCommand, is ElapsedCommand -> needs()
  }
