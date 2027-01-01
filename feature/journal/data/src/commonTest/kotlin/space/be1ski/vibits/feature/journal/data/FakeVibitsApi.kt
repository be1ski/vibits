package space.be1ski.vibits.feature.journal.data

import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.CommandAnswer
import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.contract.Thoughts
import space.be1ski.vibits.feature.auth.domain.model.Credentials

/** A server as a test plays it: the four functions are its script, [asked] is what went out, in order. */
class FakeVibitsApi : VibitsApi {
  val asked = mutableListOf<Pair<String, Credentials>>()
  var onMeta: suspend () -> Answer<Meta> = { noAnswer }
  var onSend: suspend (Command) -> Answer<CommandAnswer> = { noAnswer }
  var onDailyHabits: suspend () -> Answer<DailyHabits> = { noAnswer }
  var onThoughts: suspend () -> Answer<Thoughts> = { noAnswer }

  override suspend fun meta(connection: Credentials): Answer<Meta> {
    asked += "meta" to connection
    return onMeta()
  }

  override suspend fun send(
    connection: Credentials,
    command: Command,
  ): Answer<CommandAnswer> {
    asked += command.id to connection
    return onSend(command)
  }

  override suspend fun dailyHabits(connection: Credentials): Answer<DailyHabits> {
    asked += "dailyHabits" to connection
    return onDailyHabits()
  }

  override suspend fun thoughts(connection: Credentials): Answer<Thoughts> {
    asked += "thoughts" to connection
    return onThoughts()
  }

  private companion object {
    val noAnswer = Answer.Later(isHttpRefused = false)
  }
}
