package space.be1ski.vibits.exchange

import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant

/** A client of the server that acts at random, often on what it has read a while ago. */
internal class ServerClient(
  private val server: Http,
  private val dice: Dice,
  private val ledger: Ledger,
) {
  private var seen = readByServer(server)

  suspend fun act() {
    if (dice.chance(30)) seen = readByServer(server)
    when (dice.upTo(10)) {
      in 0..3 -> setMarks()
      4 -> putThought(newId(), base = null)
      5, 6 -> dice.oneOfLast(seen.thoughts)?.let { putThought(it.id, it.text) }
      7 -> dice.oneOfLast(seen.thoughts)?.let { deleteThought(it.id, it.text) }
      8 -> putList()
      9 -> dice.oneOf(seen.lists)?.let { deleteList(it.id, it.habits) }
    }
  }

  private fun setMarks() {
    val date = requireNotNull(dice.oneOf(dice.dates))
    val isUnknown = dice.chance(5)
    val known =
      seen.lists
        .flatMap { it.habits }
        .map { it.id }
        .distinct()
    val habits = dice.some(known) + if (known.isEmpty() || dice.chance(5)) listOf("nobody_knows") else emptyList()
    val marks = habits.map { ReadMark(it, isDone = it == "nobody_knows" || dice.chance(50)) }
    val answer =
      server.send("set_marks") {
        put("date", date.toString())
        put("marks", marks.toJson())
      }
    if (answer.isDone()) marks.forEach { ledger.mark(date, it.habit, it.isDone) } else answer.assertRefused("unknown_habit")
  }

  private fun putThought(
    id: String,
    base: String?,
  ) {
    val text = if (dice.chance(5)) dice.tooLongText() else dice.newText()
    val answer =
      server.send("put_thought") {
        put("thought", id)
        put("text", text)
        put("writtenAt", now().toString())
        put("base", JsonPrimitive(base))
      }
    when {
      answer.isDone() -> {
        ledger.settled(base)
        ledger.arrived(text)
      }
      answer.isConflict() -> {
        // What was deleted in between goes on under a new id.
        val now =
          answer.now
            .takeIf { it != JsonNull }
            ?.jsonPrimitive
            ?.content
        if (dice.chance(50)) putThought(if (now == null) newId() else id, now)
      }
      else -> answer.assertRefused("too_long")
    }
  }

  private fun deleteThought(
    id: String,
    base: String,
  ) {
    val answer =
      server.send("delete_thought") {
        put("thought", id)
        put("base", base)
      }
    when {
      answer.isDone() -> if (answer.hasChanged()) ledger.settled(base)
      answer.isConflict() -> if (dice.chance(50)) deleteThought(id, answer.now.jsonPrimitive.content)
      else -> answer.assertRefused("conflict")
    }
  }

  /** The newest list is changed when it is of today, otherwise a new one begins. */
  private suspend fun putList() {
    val newest = seen.lists.lastOrNull()
    dice.waitForNextList()
    if (newest == null || newest.since.toLocalDateTime(dice.zone).date < dice.today()) {
      putList(newId(), since = now(), base = newest?.habits)
    } else {
      putList(newest.id, since = null, base = newest.habits)
    }
  }

  private fun putList(
    id: String,
    since: Instant?,
    base: List<ReadHabit>?,
  ) {
    val habits = dice.newHabits()
    val answer =
      server.send("put_habit_list") {
        put("list", id)
        put("since", JsonPrimitive(since?.toString()))
        put("habits", habits.toJson())
        put("base", base?.toJson() ?: JsonNull)
      }
    when {
      answer.isDone() -> {
        if (since == null && answer.hasChanged()) ledger.settled(base?.let(::textOf))
        ledger.arrived(textOf(habits))
      }
      answer.isConflict() -> {
        val now = answer.now.takeIf { it != JsonNull }?.jsonObject
        if (now != null && dice.chance(50)) putList(now.text("id"), since = null, habitsIn(now.getValue("habits")))
      }
      else -> answer.assertRefused("conflict")
    }
  }

  private fun deleteList(
    id: String,
    base: List<ReadHabit>,
  ) {
    val answer =
      server.send("delete_habit_list") {
        put("list", id)
        put("base", base.toJson())
      }
    when {
      answer.isDone() -> if (answer.hasChanged()) ledger.settled(textOf(base))
      answer.isConflict() -> if (dice.chance(50)) deleteList(id, habitsIn(answer.now.jsonObject.getValue("habits")))
      else -> answer.assertRefused("conflict")
    }
  }

  private fun now() = Instant.fromEpochSeconds(Clock.System.now().epochSeconds)

  private fun Answer.isDone() = status == OK

  private fun Answer.hasChanged() = body.text("changed").toBoolean()

  private fun Answer.isConflict() = (code == "conflict").also { if (it) dice.count("conflicts of the server") }

  private fun Answer.assertRefused(code: String) {
    assertEquals(code, this.code, body.toString())
    dice.count("refusals of the server")
  }

  private fun List<ReadMark>.toJson(): JsonArray =
    buildJsonArray {
      forEach {
        addJsonObject {
          put("habit", it.habit)
          put("done", it.isDone)
        }
      }
    }
}

internal fun List<ReadHabit>.toJson(): JsonArray =
  buildJsonArray {
    forEach {
      addJsonObject {
        put("id", it.id)
        put("label", it.label)
        put("color", it.color)
      }
    }
  }
