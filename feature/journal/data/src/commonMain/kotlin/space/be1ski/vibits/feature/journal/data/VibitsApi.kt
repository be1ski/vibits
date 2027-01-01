package space.be1ski.vibits.feature.journal.data

import kotlinx.serialization.json.JsonObject
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.CommandAnswer
import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.contract.Thoughts
import space.be1ski.vibits.feature.auth.domain.model.Credentials

/** The four requests. It throws nothing but the cancellation: every failure has its class. */
interface VibitsApi {
  suspend fun meta(connection: Credentials): Answer<Meta>

  suspend fun send(
    connection: Credentials,
    command: Command,
  ): Answer<CommandAnswer>

  suspend fun dailyHabits(connection: Credentials): Answer<DailyHabits>

  suspend fun thoughts(connection: Credentials): Answer<Thoughts>
}

sealed interface Answer<out T> {
  data class Done<T>(
    val value: T,
  ) : Answer<T>

  /** Only to a command: the error as it came. */
  data class Held(
    val error: JsonObject,
  ) : Answer<Nothing>

  data object Key : Answer<Nothing>

  /** [isHttpRefused]: this system does not send the key without HTTPS. */
  data class Later(
    val isHttpRefused: Boolean,
  ) : Answer<Nothing>
}
