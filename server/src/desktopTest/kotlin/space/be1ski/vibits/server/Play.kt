package space.be1ski.vibits.server

import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.ErrorAnswer
import space.be1ski.vibits.contract.ThoughtCommand
import space.be1ski.vibits.contract.encodeAnswer
import space.be1ski.vibits.contract.parseDateOrNull
import space.be1ski.vibits.contract.status
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Instant

private const val OK = 200

/** The settings that all files of `contract/examples` and `records` are written for. */
internal val elapsedSettings = ElapsedSettings("elapsed", TimeZone.UTC)

internal inline fun <reified T : ApiError> assertRefused(
  plan: Plan,
  message: String? = null,
): T = assertIs<T>(assertIs<Plan.Refuse>(plan, message).error, message)

/** A file of `contract/examples`. */
@Serializable
private class Example(
  val command: JsonObject? = null,
  val read: String? = null,
  val status: Int,
  val answer: JsonObject,
  val before: JsonObject? = null,
  val after: JsonObject? = null,
)

private class Outcome(
  val status: Int,
  val answer: JsonElement,
  val left: List<Record>,
  val timedByMemos: Set<String> = emptySet(),
)

/**
 * Plays the example of the contract called [name] over its records, without HTTP and without Memos. Compares the status, the
 * answer, the records that are left and, where the example has them, the reads before and after.
 */
internal fun play(name: String) {
  val example = Json.decodeFromString<Example>(File("../contract/examples/$name.json").readText())
  val file = Json.decodeFromString<RecordsFile>(File("records/$name.json").readText())
  val records = file.before.map { it.toRecord() }
  val command = example.command?.let { Json.decodeFromJsonElement<Command>(it) }

  val outcome =
    if (command != null) {
      file.carryOut(command, records)
    } else {
      Outcome(OK, file.answer(readOf(assertNotNull(example.read)), records), records)
    }

  assertEquals(example.status, outcome.status, outcome.answer.toString())
  assertHolds(example.answer, outcome.answer, name)
  assertLeft(file, outcome)
  val around = if (command is ThoughtCommand) Read.Thoughts else Read.Daily
  example.before?.let { assertHolds(it, file.answer(around, records), "$name before") }
  example.after?.let { assertHolds(it, file.answer(around, outcome.left), "$name after") }
}

private fun RecordsFile.carryOut(
  command: Command,
  records: List<Record>,
): Outcome {
  val steps = stepsOf(command, elapsedSettings, now.instant)
  return when (val plan = steps.plan(found(steps.query, records))) {
    is Plan.Refuse -> Outcome(plan.error.status, Json.encodeToJsonElement(ErrorAnswer(plan.error)), records)
    is Plan.Carry -> {
      val left = plan.writes.fold(records) { all, write -> all.after(write, write.stored(now.instant)) }
      val answer = steps.answer(found(steps.query, left), plan.writes.isNotEmpty())
      val timedByMemos = plan.writes.filterIsInstance<Write.Create>().filter { it.createTime == null }
      Outcome(OK, Json.parseToJsonElement(Json.encodeAnswer(answer)), left, timedByMemos.map { it.id }.toSet())
    }
  }
}

private fun RecordsFile.answer(
  read: Read.OfRecords,
  records: List<Record>,
): JsonElement {
  val steps = stepsOf(read, elapsedSettings, now.instant)
  return Json.parseToJsonElement(Json.encodeAnswer(steps.answer(found(steps.query, records))))
}

private fun readOf(pathAndParameters: String): Read.OfRecords {
  val path = pathAndParameters.substringBefore('?')
  val parameters =
    pathAndParameters
      .substringAfter('?', "")
      .split('&')
      .filter { it.isNotEmpty() }
      .associate { it.substringBefore('=') to it.substringAfter('=') }
  val from = parameters["from"]?.let(::parseDateOrNull)
  val to = parameters["to"]?.let(::parseDateOrNull)
  return when (path) {
    "/api/v1/habits/daily" -> Read.Daily
    "/api/v1/habits/daily/summary" ->
      Read.Summary(assertNotNull(from), assertNotNull(to), TimeZoneContext.System.get(parameters.getValue("zone")))
    "/api/v1/habits/elapsed" -> Read.Elapsed(from, to)
    "/api/v1/thoughts" -> Read.Thoughts
    else -> error("No records are read for $path")
  }
}

/** Filters are not worked out: a part copes with more than it asked for. Only the tag of [Query.Everything] is exact. */
private fun RecordsFile.found(
  query: Query,
  records: List<Record>,
): List<Record> =
  records.filter { record ->
    val isThing = record.isOwn && !record.isArchived && !record.isComment
    when (query) {
      is Query.One -> isThing && record.id == query.id
      is Query.Own -> isThing
      is Query.Everything -> (before.firstOrNull { it.id == record.id } ?: record.toStored()).isTagged
    }
  }

private fun Write.stored(now: Instant): Record? =
  when (this) {
    is Write.Create -> record(id, content, createTime ?: now)
    is Write.Edit -> record.copy(content = content)
    is Write.Delete -> null
  }

private fun assertLeft(
  file: RecordsFile,
  outcome: Outcome,
) {
  val left = outcome.left.map { it.toStored() }.map { if (it.id in outcome.timedByMemos) it.copy(createTime = null) else it }
  assertEquals((file.after ?: file.before).sortedBy { it.id }, left.sortedBy { it.id })
}

/** [actual] may have more fields than the file, as fields are added to the contract. The text of a message is free. */
private fun assertHolds(
  expected: JsonElement,
  actual: JsonElement,
  where: String,
) {
  when (expected) {
    is JsonObject -> {
      assertIs<JsonObject>(actual, where)
      expected.forEach { (key, value) ->
        val found = assertNotNull(actual[key], "$where.$key")
        if (key != "message") assertHolds(value, found, "$where.$key")
      }
    }
    is JsonArray -> {
      assertIs<JsonArray>(actual, where)
      assertEquals(expected.size, actual.size, "$where $actual")
      expected.zip(actual).forEachIndexed { index, (one, other) -> assertHolds(one, other, "$where[$index]") }
    }
    else -> assertEquals(expected, actual, where)
  }
}
