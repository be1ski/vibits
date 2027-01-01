package space.be1ski.vibits.feature.feed.presentation

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.moment

internal val heldEdit =
  PutThought("edit", thought = "milk", text = "Oat milk", writtenAt = moment("2027-01-05T08:00:00Z"), base = "Buy milk")
internal val heldDeletion = DeleteThought("deletion", thought = "milk", base = "Buy milk")
internal val heldListDeletion = DeleteHabitList("list deletion", list = "list", base = emptyList())
internal val heldMarks =
  day("2027-01-05", "water").let { SetMarks("marks", it.date, it.marks) }

internal const val THOUGHT_CHANGED = """{"code": "conflict", "message": "Changed", "now": "Soy milk"}"""
internal const val THOUGHT_DELETED = """{"code": "conflict", "message": "Changed", "now": null}"""
internal const val LIST_CHANGED =
  """{"code": "conflict", "message": "Changed", "now": {"id": "list", "since": "2027-01-05T08:00:00Z", "habits": []}}"""
internal const val LIST_DELETED = THOUGHT_DELETED
internal const val TOO_LONG = """{"code": "too_long", "message": "Too long", "limit": 8192, "size": 9000}"""
internal const val RESERVED_TEXT = """{"code": "reserved_text", "message": "Reserved"}"""

/** [error] is the object under `error` of the answer, null for an entry that waits. */
internal fun Command.entry(error: String?): Unsent =
  Unsent(this, madeAt = moment("2027-01-05T09:00:00Z"), error = error?.let { Json.parseToJsonElement(it).jsonObject })
