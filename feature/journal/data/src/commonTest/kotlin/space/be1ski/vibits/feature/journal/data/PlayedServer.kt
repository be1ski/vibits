package space.be1ski.vibits.feature.journal.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.CommandAnswer
import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.DayAnswer
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.DeletedAnswer
import space.be1ski.vibits.contract.HabitListAnswer
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.contract.ThoughtAnswer
import space.be1ski.vibits.contract.Thoughts
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.conflicts
import space.be1ski.vibits.feature.journal.domain.effect
import space.be1ski.vibits.feature.journal.domain.emptyJournal

internal val goodMeta = Meta(api = 1, server = "1.0.0", storage = "ok", account = "account-1", memos = "26.11.3")

internal val noAnswer = Answer.Later(isHttpRefused = false)

/** A small server that keeps state: what it has carried out, its reads show. A test replaces single answers of [api]. */
internal class PlayedServer(
  var journal: Journal = emptyJournal,
) {
  /** Every command that arrived, repeats too. */
  val commands = mutableListOf<Command>()

  /** Those that were carried out. */
  val done = mutableSetOf<Command>()
  var meta = goodMeta
  val api =
    FakeVibitsApi().also {
      it.onMeta = { Answer.Done(meta) }
      it.onSend = ::carryOut
    }

  init {
    answerReads()
  }

  /** What went out, in order. */
  val asked: List<String> get() = api.asked.map { it.first }

  fun answerReads() {
    api.onDailyHabits = { Answer.Done(DailyHabits(journal.lists, journal.days)) }
    api.onThoughts = { Answer.Done(Thoughts(journal.thoughts)) }
  }

  fun carryOut(command: Command): Answer<CommandAnswer> {
    commands += command
    if (conflicts(journal, command)) return Answer.Held(conflict(standing(command)))
    val before = journal
    journal = effect(journal, command)
    done += command
    return Answer.Done(answer(command, isChanged = journal != before))
  }

  private fun answer(
    command: Command,
    isChanged: Boolean,
  ): CommandAnswer =
    when (command) {
      is SetMarks -> DayAnswer(isChanged, journal.days.find { it.date == command.date })
      is PutHabitList -> HabitListAnswer(isChanged, journal.lists.find { it.id == command.list } ?: journal.lists.last())
      is PutThought -> ThoughtAnswer(isChanged, journal.thoughts.first { it.id == command.thought })
      else -> DeletedAnswer(isChanged)
    }

  /** The thing the command is about. For a new list that is the newest one, as long as its own is not there. */
  private fun standing(command: Command): JsonElement =
    when (command) {
      is PutThought -> Json.encodeToJsonElement(textOf(command.thought))
      is DeleteThought -> Json.encodeToJsonElement(textOf(command.thought))
      is PutHabitList -> Json.encodeToJsonElement(listWith(command.list) ?: journal.lists.lastOrNull().takeIf { command.since != null })
      is DeleteHabitList -> Json.encodeToJsonElement(listWith(command.list))
      else -> error("$command has no conflict")
    }

  private fun textOf(thought: String) = journal.thoughts.find { it.id == thought }?.text

  private fun listWith(id: String) = journal.lists.find { it.id == id }
}

internal fun conflict(now: JsonElement): JsonObject =
  JsonObject(mapOf("code" to JsonPrimitive("conflict"), "message" to JsonPrimitive("It has changed"), "now" to now))

/** An error this version does not know, with a field of its own. */
internal val strangeError = JsonObject(mapOf("code" to JsonPrimitive("too_late"), "until" to JsonPrimitive("2027-01-04")))
