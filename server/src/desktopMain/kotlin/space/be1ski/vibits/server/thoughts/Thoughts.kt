package space.be1ski.vibits.server.thoughts

import kotlinx.serialization.json.JsonPrimitive
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.DeletedAnswer
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.contract.ThoughtAnswer
import space.be1ski.vibits.contract.ThoughtCommand
import space.be1ski.vibits.contract.Thoughts
import space.be1ski.vibits.server.CommandSteps
import space.be1ski.vibits.server.Plan
import space.be1ski.vibits.server.Query
import space.be1ski.vibits.server.ReadSteps
import space.be1ski.vibits.server.Record
import space.be1ski.vibits.server.RecordKind
import space.be1ski.vibits.server.Write
import space.be1ski.vibits.server.hasElapsedTag
import space.be1ski.vibits.server.isUuid
import space.be1ski.vibits.server.recordKind

internal fun thoughtSteps(
  command: ThoughtCommand,
  prefix: String,
): CommandSteps =
  when (command) {
    is PutThought ->
      CommandSteps(
        query = Query.One(command.thought),
        plan = { records -> putThought(command, records.firstOrNull(), prefix) },
        answer = { records, changed -> ThoughtAnswer(changed, records.single().toThought()) },
      )
    is DeleteThought ->
      CommandSteps(
        query = Query.One(command.thought),
        plan = { records -> deleteThought(command, records.firstOrNull { it.isThought(prefix) }) },
        answer = { _, changed -> DeletedAnswer(changed) },
      )
  }

private fun putThought(
  command: PutThought,
  now: Record?,
  prefix: String,
): Plan =
  when {
    command.text.isBlank() -> Plan.Refuse(ApiError.Invalid("The text is blank"))
    recordKind(command.text, prefix) != RecordKind.Thought || hasElapsedTag(command.text, prefix) ->
      Plan.Refuse(ApiError.ReservedText("The text would be read as another record"))
    now != null && !now.isThought(prefix) ->
      Plan.Refuse(ApiError.Invalid("The id belongs to another record"))
    now?.content == command.text -> Plan.Carry(emptyList())
    now?.content != command.base -> conflict(now)
    now != null -> Plan.Carry(listOf(Write.Edit(now, command.text)))
    !isUuid(command.thought) -> Plan.Refuse(ApiError.Invalid("A new id is a UUID in lower case"))
    else -> Plan.Carry(listOf(Write.Create(command.thought, command.text, command.writtenAt.instant)))
  }

private fun deleteThought(
  command: DeleteThought,
  now: Record?,
): Plan =
  when {
    now == null -> Plan.Carry(emptyList())
    now.content != command.base -> conflict(now)
    now.hiddenContent -> Plan.Refuse(ApiError.HiddenContent("The thought has files, comments or links"))
    else -> Plan.Carry(listOf(Write.Delete(now)))
  }

private fun conflict(now: Record?): Plan = Plan.Refuse(ApiError.Conflict("The thought has changed", JsonPrimitive(now?.content)))

internal fun readThoughts(prefix: String): ReadSteps =
  ReadSteps(Query.Own(null)) { records ->
    Thoughts(
      records
        .filter { it.isThought(prefix) }
        .sortedWith(compareBy(Record::createTime, Record::id))
        .map { it.toThought() },
    )
  }

private fun Record.isThought(prefix: String) = recordKind(content, prefix) == RecordKind.Thought

private fun Record.toThought() = Thought(id, content, Moment(createTime), hiddenContent)
