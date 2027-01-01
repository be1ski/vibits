package space.be1ski.vibits.exchange

import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant

private const val UNPROCESSABLE = 422

/**
 * A client of the server that acts at random, often on what it has read a while ago. Nobody else acts at the same time, so what
 * the server has to answer is known before, and what it has done is read again after.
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
    when (dice.upTo(10)) {
      in 0..3 -> setMarks()
      4 -> putThought(newId(), base = null)
      5, 6 -> dice.oneOfNewest(seen.thoughts) { it.text }?.let { putThought(it.id, it.text) }
      7 -> dice.oneOfNewest(seen.thoughts) { it.text }?.let { deleteThought(it.id, it.text) }
      8 -> putList()
      9 -> dice.oneOf(seen.lists)?.let { deleteList(it.id, it.habits) }
    }
  }

  private fun setMarks() {
    val date = requireNotNull(dice.oneOf(dice.dates))
    val seenHabits =
      seen.lists
        .flatMap { it.habits }
        .map { it.id }
        .distinct()
    val habits = dice.some(seenHabits) + if (seenHabits.isEmpty() || dice.chance(5)) listOf("nobody_knows") else emptyList()
    val marks = habits.map { ReadMark(it, isDone = it == "nobody_knows" || dice.chance(50)) }
    val answer =
      server.send("set_marks") {
        put("date", date.toString())
        put("marks", marks.toJson())
      }

    val inLists = there.lists.flatMap { it.habits }.map { it.id }
    val inDay =
      there.days
        .filter { it.date == date }
        .flatMap { it.marks }
        .map { it.habit }
    if (marks.any { it.isDone && it.habit !in inLists + inDay }) return answer.assertRefused("unknown_habit")
    answer.assertDone()
    marks.forEach { ledger.mark(date, it.habit, it.isDone) }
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

    val found = textOfThought(id, there)
    if (found != base) {
      answer.assertConflict()
      assertEquals(JsonPrimitive(found), answer.now)
      // What was deleted in between goes on under a new id.
      if (dice.chance(50)) putThought(if (found == null) newId() else id, found)
      return
    }
    if (text.length > MOST_BYTES) return answer.assertRefused("too_long")
    answer.assertDone(hasChanged = true)
    assertEquals(text, textOfThought(id, readByServer(server)))
    ledger.settled(base)
    ledger.arrived(text)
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

    val found = textOfThought(id, there)
    if (found != null && found != base) {
      answer.assertConflict()
      assertEquals(JsonPrimitive(found), answer.now)
      if (dice.chance(50)) deleteThought(id, found)
      return
    }
    answer.assertDone(hasChanged = found != null)
    assertNull(textOfThought(id, readByServer(server)))
    if (found != null) ledger.settled(base)
  }

  private fun textOfThought(
    id: String,
    reading: Reading,
  ) = reading.thoughts.find { it.id == id }?.text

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

    // A new list is held against the newest one.
    val found = if (since == null) listCalled(id, there) else there.lists.lastOrNull()
    if (found?.habits == habits) return answer.assertDone(hasChanged = false)
    if (found?.habits != base) {
      answer.assertConflict()
      assertEquals(
        found,
        answer.now
          .takeIf { it != JsonNull }
          ?.jsonObject
          ?.toReadList(),
      )
      if (found != null && dice.chance(50)) putList(found.id, since = null, base = found.habits)
      return
    }
    answer.assertDone(hasChanged = true)
    assertEquals(habits, listCalled(id, readByServer(server))?.habits)
    if (since == null) ledger.settled(base?.let(::textOf))
    ledger.arrived(textOf(habits))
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

    val found = listCalled(id, there)
    if (found != null && found.habits != base) {
      answer.assertConflict()
      assertEquals(found, answer.now.jsonObject.toReadList())
      if (dice.chance(50)) deleteList(id, found.habits)
      return
    }
    answer.assertDone(hasChanged = found != null)
    assertNull(listCalled(id, readByServer(server)))
    if (found != null) ledger.settled(textOf(base))
  }

  private fun listCalled(
    id: String,
    reading: Reading,
  ) = reading.lists.find { it.id == id }

  private fun now() = Instant.fromEpochSeconds(Clock.System.now().epochSeconds)

  private fun Answer.assertDone() = assertEquals(OK, status, body.toString())

  private fun Answer.assertDone(hasChanged: Boolean) {
    assertDone()
    assertEquals(hasChanged, body.text("changed").toBoolean(), body.toString())
  }

  private fun Answer.assertConflict() {
    assertEquals(CONFLICT to "conflict", status to code, body.toString())
    dice.count("conflicts of the server")
  }

  private fun Answer.assertRefused(code: String) {
    assertEquals(UNPROCESSABLE to code, status to this.code, body.toString())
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
