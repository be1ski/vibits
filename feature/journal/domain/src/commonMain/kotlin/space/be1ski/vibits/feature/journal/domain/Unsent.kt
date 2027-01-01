package space.be1ski.vibits.feature.journal.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.Moment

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
