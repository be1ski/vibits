package space.be1ski.vibits.exchange

import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import space.be1ski.vibits.core.utils.date.currentLocalDate
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant

private const val UNPROCESSABLE = 422

/**
 * A client of the server that acts at random, often on what it has read a while ago. Nobody else acts at the same time, so what
 * the server has to answer is known before, and everything that it reads after. Each command gives back what has to be there then.
 */
internal class ServerClient(
  private val server: Http,
  private val dice: Dice,
  private val ledger: Ledger,
) {
  private var seen = readByServer(server)
  private var there = seen

  suspend fun act() {
    there = readByServer(server)
    if (dice.chance(30)) seen = there
    val expected =
      when (dice.upTo(10)) {
        in 0..3 -> setMarks()
        4 -> putThought(newId(), base = null)
        5, 6 -> dice.oneOfNewest(seen.thoughts) { it.text }?.let { putThought(it.id, it.text) }
        7 -> dice.oneOfNewest(seen.thoughts) { it.text }?.let { deleteThought(it.id, it.text) }
        8 -> putList()
        else -> dice.oneOf(seen.lists)?.let { deleteList(it.id, it.habits) }
      }
    assertEquals(expected ?: there, readByServer(server))
  }

  private fun setMarks(): Reading {
    val date = dice.date()
    val seenHabits =
      seen.lists
        .flatMap { it.habits }
        .map { it.id }
        .distinct()
    val habits = dice.some(seenHabits) + if (seenHabits.isEmpty() || dice.chance(5)) listOf("nobody_knows") else emptyList()
    val marks = habits.map { ReadMark(it, isDone = it == "nobody_knows" || dice.chance(50)) }
    val answer = server.setMarks(date, marks)

    val inLists = there.lists.flatMap { it.habits }.map { it.id }
    val inDay =
      there.days
        .filter { it.date == date }
        .flatMap { it.marks }
        .map { it.habit }
    if (marks.any { it.isDone && it.habit !in inLists + inDay }) {
      answer.assertRefused("unknown_habit")
      return there
    }
    answer.assertDone()
    marks.forEach { ledger.mark(date, it.habit, it.isDone) }
    // The day itself is a matter of the ledger.
    val day = readByServer(server).days.filter { it.date == date }
    return there.copy(days = (there.days.filter { it.date != date } + day).sortedBy { it.date })
  }

  private fun putThought(
    id: String,
    base: String?,
  ): Reading {
    val text = if (dice.chance(5)) dice.tooLongText() else dice.newText()
    val writtenAt = now()
    val answer =
      server.send("put_thought") {
        put("thought", id)
        put("text", text)
        put("writtenAt", writtenAt.toString())
        put("base", JsonPrimitive(base))
      }

    val found = there.thoughts.find { it.id == id }
    if (found?.text != base) {
      answer.assertConflict()
      assertEquals(JsonPrimitive(found?.text), answer.now)
      // What was deleted in between goes on under a new id.
      return if (dice.chance(50)) putThought(if (found == null) newId() else id, found?.text) else there
    }
    if (text.length > MOST_BYTES) {
      answer.assertRefused("too_long")
      return there
    }
    answer.assertDone(hasChanged = true)
    ledger.settled(base)
    ledger.arrived(text)
    val thought = found?.copy(text = text) ?: ReadThought(id, text, writtenAt)
    return there.copy(
      thoughts = (there.thoughts - setOfNotNull(found) + thought).sortedWith(compareBy(ReadThought::writtenAt, ReadThought::id)),
    )
  }

  private fun deleteThought(
    id: String,
    base: String,
  ): Reading {
    val answer =
      server.send("delete_thought") {
        put("thought", id)
        put("base", base)
      }

    val found = there.thoughts.find { it.id == id }
    if (found != null && found.text != base) {
      answer.assertConflict()
      assertEquals(JsonPrimitive(found.text), answer.now)
      return if (dice.chance(50)) deleteThought(id, found.text) else there
    }
    answer.assertDone(hasChanged = found != null)
    if (found != null) ledger.settled(base)
    return there.copy(thoughts = there.thoughts - setOfNotNull(found))
  }

  /** The newest list is changed when it is of today, otherwise a new one begins. */
  private suspend fun putList(): Reading {
    val newest = seen.lists.lastOrNull()
    dice.waitForNextList()
    return if (newest == null || newest.since.toLocalDateTime(dice.zone).date < currentLocalDate()) {
      putList(newId(), since = now(), base = newest?.habits)
    } else {
      putList(newest.id, since = null, base = newest.habits)
    }
  }

  private fun putList(
    id: String,
    since: Instant?,
    base: List<ReadHabit>?,
  ): Reading {
    val habits = dice.newHabits()
    val answer =
      server.send("put_habit_list") {
        put("list", id)
        put("since", JsonPrimitive(since?.toString()))
        put("habits", habits.toJson())
        put("base", base?.toJson() ?: JsonNull)
      }

    // A new list is held against the newest one.
    val found = if (since == null) there.lists.find { it.id == id } else there.lists.lastOrNull()
    if (found?.habits == habits) {
      answer.assertDone(hasChanged = false)
      return there
    }
    if (found?.habits != base) {
      answer.assertConflict()
      assertEquals(
        found,
        answer.now
          .takeIf { it != JsonNull }
          ?.jsonObject
          ?.toReadList(),
      )
      return if (found != null && dice.chance(50)) putList(found.id, since = null, base = found.habits) else there
    }
    answer.assertDone(hasChanged = true)
    ledger.arrived(textOf(habits))
    if (since != null) return there.copy(lists = there.lists + ReadList(id, since, habits))
    ledger.settled(base?.let(::textOf))
    return there.copy(lists = there.lists.map { if (it.id == id) it.copy(habits = habits) else it })
  }

  private fun deleteList(
    id: String,
    base: List<ReadHabit>,
  ): Reading {
    val answer =
      server.send("delete_habit_list") {
        put("list", id)
        put("base", base.toJson())
      }

    val found = there.lists.find { it.id == id }
    if (found != null && found.habits != base) {
      answer.assertConflict()
      assertEquals(found, answer.now.jsonObject.toReadList())
      return if (dice.chance(50)) deleteList(id, found.habits) else there
    }
    answer.assertDone(hasChanged = found != null)
    if (found != null) ledger.settled(textOf(base))
    return there.copy(lists = there.lists - setOfNotNull(found))
  }

  private fun now() = Instant.fromEpochSeconds(Clock.System.now().epochSeconds)

  private fun Answer.assertDone() = assertEquals(OK, status, body.toString())

  private fun Answer.assertDone(hasChanged: Boolean) {
    assertDone()
    assertEquals(hasChanged, body.text("changed").toBoolean(), body.toString())
  }

  private fun Answer.assertConflict() = assertEquals(CONFLICT to "conflict", status to code, body.toString())

  private fun Answer.assertRefused(code: String) = assertEquals(UNPROCESSABLE to code, status to this.code, body.toString())
}

internal fun Http.setMarks(
  date: LocalDate,
  marks: List<ReadMark>,
): Answer =
  send("set_marks") {
    put("date", date.toString())
    putJsonArray("marks") {
      marks.forEach {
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
