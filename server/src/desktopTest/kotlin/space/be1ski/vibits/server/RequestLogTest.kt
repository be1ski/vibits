package space.be1ski.vibits.server

import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import space.be1ski.vibits.contract.ApiError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val SECRET = "secret-text"

class RequestLogTest {
  @Test
  fun `when a command is carried out then one line tells who did what and how long it took`() =
    testDoor {
      send(PUT_THOUGHT)

      assertEquals(listOf("2027-01-05T17:21:03Z phone POST /api/v1/commands put_thought $COMMAND_ID 200 - 42"), log)
    }

  @Test
  fun `when a read has parameters then they are not in its line`() =
    testDoor {
      ask("GET", "/api/v1/habits/elapsed?from=2027-01-01")
      ask("GET", "/api/v1/habits/elapsed?from=$SECRET")

      assertEquals(
        listOf("phone GET /api/v1/habits/elapsed - - 200 - 42", "phone GET /api/v1/habits/elapsed - - 400 invalid 42"),
        linesWithoutTime(),
      )
    }

  @Test
  fun `when something is not one of our words then a hyphen stands for it`() =
    testDoor {
      ask("GET", "/api/v1/meta", authorization = null)
      ask("GET", "/api/v1/meta", authorization = "Bearer $SECRET")
      ask("GET", "/api/v1/$SECRET")
      ask("PUT", COMMANDS)
      ask(SECRET, COMMANDS)
      ask("OPTIONS", COMMANDS)
      send(PUT_THOUGHT.replace("put_thought", SECRET))
      send(PUT_THOUGHT.replace(COMMAND_ID, SECRET))
      send(PUT_THOUGHT.replace("\"put_thought\"", "{}").replace("\"$COMMAND_ID\"", "[\"$COMMAND_ID\"]"))
      send("[$PUT_THOUGHT]")
      send(SECRET)

      assertEquals(
        listOf(
          "- GET /api/v1/meta - - 401 unauthorized 42",
          "- GET /api/v1/meta - - 401 unauthorized 42",
          "phone GET - - - 404 not_found 42",
          "phone - /api/v1/commands - - 404 not_found 42",
          "phone - /api/v1/commands - - 404 not_found 42",
          "phone OPTIONS /api/v1/commands - - 404 not_found 42",
          "phone POST /api/v1/commands - $COMMAND_ID 400 invalid 42",
          "phone POST /api/v1/commands put_thought - 400 invalid 42",
          "phone POST /api/v1/commands - - 400 invalid 42",
          "phone POST /api/v1/commands - - 400 invalid 42",
          "phone POST /api/v1/commands - - 400 invalid 42",
        ),
        linesWithoutTime(),
      )
    }

  @Test
  fun `when a body is refused then its type and its id are named if they are known`() =
    testDoor {
      val types =
        listOf(
          "set_marks",
          "put_habit_list",
          "delete_habit_list",
          "put_thought",
          "delete_thought",
          "put_elapsed_habit",
          "put_event",
          "delete_event",
        )
      types.forEach { send("""{"type":"$it","id":"$COMMAND_ID","$SECRET":"\ud800"}""") }

      assertEquals(types.map { "phone POST /api/v1/commands $it $COMMAND_ID 400 invalid 42" }, linesWithoutTime())
    }

  @Test
  fun `when a browser asks for permission then that has its line too`() =
    testDoor {
      val headers = mapOf(HttpHeaders.Origin to "https://vibits.example.org", HttpHeaders.AccessControlRequestMethod to "POST")
      ask("OPTIONS", COMMANDS, authorization = null, headers = headers)

      assertEquals(listOf("- OPTIONS /api/v1/commands - - 204 - 42"), linesWithoutTime())
    }

  @Test
  fun `when a refusal has a detail then the log gets it and no frames`() =
    testDoor {
      carryOut = { throw Refusal(ApiError.Unavailable("Memos answers strangely", "unexpected"), "GET /api/memos commentCount") }
      send(PUT_THOUGHT)
      carryOut = { throw Refusal(ApiError.Unavailable("Memos does not answer", "unreachable")) }
      send(PUT_THOUGHT)

      assertEquals(
        listOf(
          "phone POST /api/v1/commands put_thought $COMMAND_ID 503 unavailable 42\n  GET /api/memos commentCount",
          "phone POST /api/v1/commands put_thought $COMMAND_ID 503 unavailable 42",
        ),
        linesWithoutTime(),
      )
    }

  @Test
  fun `when something else is thrown then the log gets the frames of it and of its cause and no message`() =
    testDoor {
      carryOut = { failWithCause() }
      send(PUT_THOUGHT)

      val lines = log.single().lines()
      assertEquals("2027-01-05T17:21:03Z phone POST /api/v1/commands put_thought $COMMAND_ID 500 defect 42", lines.first())
      assertTrue(lines.any { "failWithCause" in it && "RequestLogTest.kt" in it }, log.single())
      assertTrue(lines.any { "failDeeper" in it }, log.single())
      assertTrue(lines.drop(1).all { it.startsWith("  ") }, log.single())
      listOf(SECRET, "IllegalStateException", "IllegalArgumentException").forEach { assertFalse(it in log.single(), log.single()) }
    }

  @Test
  fun `when causes go round in a circle then the log still ends`() =
    testDoor {
      val first = IllegalStateException(SECRET)
      first.initCause(IllegalStateException(SECRET, first))
      carryOut = { throw first }

      assertEquals(500, send(PUT_THOUGHT).status.value)
      assertEquals(1, log.size)
    }

  @Test
  fun `when a request is cancelled then its line has no status`() =
    testDoor {
      carryOut = { throw CancellationException(SECRET) }
      send(PUT_THOUGHT)

      assertEquals(listOf("phone POST /api/v1/commands put_thought $COMMAND_ID - - 42"), linesWithoutTime())
    }

  @Test
  fun `when a secret stands anywhere in a request then the log does not hold it`() =
    testDoor {
      carryOut = { throw IllegalStateException(SECRET, IllegalArgumentException(SECRET)) }
      read = { throw IllegalStateException(SECRET, IllegalArgumentException(SECRET)) }
      val origin = mapOf(HttpHeaders.Origin to "https://$SECRET.example.org")
      send(PUT_THOUGHT.replace("river", SECRET))
      send(PUT_THOUGHT.replace("river", "$SECRET\\ud800"))
      send(PUT_THOUGHT.replace("put_thought", SECRET))
      send(PUT_THOUGHT.replace(COMMAND_ID, SECRET))
      send(PUT_THOUGHT.replace("\"text\"", "\"$SECRET\""))
      send("$SECRET$PUT_THOUGHT")
      ask(SECRET, "/api/v1/thoughts")
      ask("GET", "/api/v1/$SECRET?$SECRET=$SECRET")
      ask("GET", "/api/v1/thoughts?$SECRET=$SECRET")
      ask("GET", "/api/v1/habits/daily/summary?from=2027-01-04&to=2027-01-09&zone=$SECRET")
      ask("GET", "/api/v1/thoughts", authorization = "Bearer $SECRET")
      ask("GET", "/api/v1/thoughts", authorization = SECRET)
      ask("GET", "/api/v1/thoughts", headers = origin)
      ask("OPTIONS", COMMANDS, authorization = null, headers = origin + (HttpHeaders.AccessControlRequestMethod to SECRET))

      assertEquals(14, log.size)
      log.forEach { assertFalse(SECRET in it.lowercase(), it) }
    }

  private fun TestedDoor.linesWithoutTime(): List<String> = log.map { it.substringAfter(' ') }

  private fun failWithCause(): Nothing =
    try {
      failDeeper()
    } catch (e: IllegalArgumentException) {
      throw IllegalStateException(SECRET, e)
    }

  private fun failDeeper(): Nothing = throw IllegalArgumentException(SECRET)
}
