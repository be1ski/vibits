package space.be1ski.vibits.feature.journal.data.exchange

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.contract.Thoughts
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.journal.data.Answer
import space.be1ski.vibits.feature.journal.data.VibitsApi
import space.be1ski.vibits.feature.journal.domain.Journal
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val expected = setOf("conflict", "unknown_habit", "too_long", "reserved_text")

/** Any other code says that the server or the app is wrong. */
internal fun JsonObject.isExpected(): Boolean = getValue("code").jsonPrimitive.content in expected

/** Somebody who sends commands and reads without a journal of their own. */
internal class Agent(
  private val api: VibitsApi,
  private val connection: Credentials,
) {
  suspend fun account(): String? = assertIs<Answer.Done<Meta>>(api.meta(connection)).value.account

  suspend fun does(command: Command) {
    val answer = api.send(connection, command)
    assertTrue(answer is Answer.Done, "$command: $answer")
  }

  /** What was made on an old read can be refused. */
  suspend fun tries(command: Command) {
    val answer = api.send(connection, command)
    assertTrue(answer is Answer.Done || answer is Answer.Held && answer.error.isExpected(), "$command: $answer")
  }

  suspend fun reads(): Journal {
    val habits = assertIs<Answer.Done<DailyHabits>>(api.dailyHabits(connection)).value
    val thoughts = assertIs<Answer.Done<Thoughts>>(api.thoughts(connection)).value
    return Journal(habits.lists, habits.days, thoughts.thoughts)
  }
}
