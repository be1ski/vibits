package space.be1ski.vibits.server

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DeletedAnswer
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.Thoughts
import java.nio.file.Path
import kotlin.io.path.createDirectory
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.readLines
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val COMMAND = "e81b5f0c-2a47-4c6d-b3f9-5d0e7a9c1b33"
private val CLOCK = clockAt("2027-01-05T17:21:03Z")

/** The writing rule with steps of its own: a command adds its text as a word to every record that does not have it. */
@OptIn(ExperimentalCoroutinesApi::class)
class CommandsTest {
  private val folder: Path = createTempDirectory("old-texts")
  private val file: Path = folder.resolve("2027-01.jsonl")

  private fun stepsOf(command: Command): CommandSteps {
    val word = assertIs<PutThought>(command).text
    return CommandSteps(
      query = Query.Own(null),
      plan = { records -> Plan.Carry(records.filterNot { word in it.content }.map { Write.Edit(it, "${it.content} $word") }) },
      answer = { records, changed ->
        records.forEach { check(word in it.content) }
        DeletedAnswer(changed)
      },
    )
  }

  private fun word(text: String) = PutThought(COMMAND, "any", text, Moment(CLOCK.now()), null)

  private fun commands(memos: FakeMemos) =
    Commands(memos.client(), OldTexts(folder, CLOCK), "elapsed", CLOCK) { command, _ -> stepsOf(command) }

  private fun TestScope.memos(vararg ids: String) = fakeMemos(ids.map { StoredRecord(it, "The river", Moment(CLOCK.now())) })

  private suspend fun Commands.reasonOf(command: Command): String =
    assertIs<ApiError.Unavailable>(assertFailsWith<Refusal> { carryOut("phone", command) }.error).reason

  private val FakeMemos.texts get() = records.map { it.content }

  @Test
  fun `when the second of two writes fails then the repeat writes the second only`() =
    runTest {
      val memos = memos("a", "b")
      val commands = commands(memos)
      memos.disturb = { if (it.isWrite && memos.writes.size == 2) MemosReply(502, "") else it.answer() }

      assertEquals("unreachable", commands.reasonOf(word("rises")))
      assertEquals(listOf("The river rises", "The river"), memos.texts)

      memos.disturb = { it.answer() }
      assertEquals(DeletedAnswer(true), commands.carryOut("phone", word("rises")))
      assertEquals(listOf("The river rises", "The river rises"), memos.texts)
      assertEquals(listOf("PATCH a The river rises", "PATCH b The river rises", "PATCH b The river rises"), memos.writes)
    }

  @Test
  fun `when the first of two writes fails in any way then the second is not sent`() =
    runTest {
      listOf(
        MemosReply(502, "") to "unreachable",
        ok("<html>") to "unexpected",
        ok(StoredRecord("a", "another text", Moment(CLOCK.now())).toJson()) to "unexpected",
        UNAUTHENTICATED to "refused",
        RATE_LIMITED to "limited",
        NO_SUCH_MEMO to "unexpected",
      ).forEach { (reply, reason) ->
        val memos = memos("a", "b")
        memos.disturb = { if (it.isWrite) reply else it.answer() }

        assertEquals(reason, commands(memos).reasonOf(word("rises")), reason)
        assertEquals(listOf("PATCH a The river rises"), memos.writes, reason)
      }
    }

  @Test
  fun `when there is nothing to do then nothing is written and no line is kept`() =
    runTest {
      val memos = memos("a")

      assertEquals(DeletedAnswer(false), commands(memos).carryOut("phone", word("river")))

      assertEquals(emptyList(), memos.writes)
      assertFalse(file.exists())
    }

  @Test
  fun `when a write is sent then the lines of all writes are already kept`() =
    runTest {
      val memos = memos("a", "b")
      var kept: List<String?>? = null
      memos.disturb = { call ->
        if (call.isWrite && kept == null) {
          kept =
            file.readLines().filter { it.isNotEmpty() }.map {
              Json
                .parseToJsonElement(it)
                .jsonObject["memo"]
                ?.jsonPrimitive
                ?.content
            }
        }
        call.answer()
      }

      commands(memos).carryOut("phone", word("rises"))

      assertEquals(listOf<String?>("a", "b"), kept)
    }

  @Test
  fun `when the old texts cannot be kept then nothing is sent until they can`() =
    runTest {
      val memos = memos("a")
      val commands = commands(memos)
      folder.deleteExisting()

      repeat(2) { assertEquals("disk", commands.reasonOf(word("rises"))) }
      assertEquals(emptyList(), memos.writes)

      folder.createDirectory()
      assertEquals(DeletedAnswer(true), commands.carryOut("phone", word("rises")))
      assertEquals(listOf("The river rises"), memos.texts)
    }

  @Test
  fun `when the disk takes longer than the time of the command then nothing is sent afterwards`() =
    runTest {
      val memos = memos("a")
      val slow = OldTexts(folder, CLOCK) { testScheduler.advanceTimeBy(31.seconds) }
      val commands = Commands(memos.client(), slow, "elapsed", CLOCK) { command, _ -> stepsOf(command) }

      assertEquals("unreachable", commands.reasonOf(word("rises")))

      assertEquals(emptyList(), memos.writes)
      assertEquals(listOf("The river"), memos.texts)
    }

  @Test
  fun `when two commands change one record at the same time then both changes stay`() =
    runTest {
      val memos = memos("a")
      val commands = commands(memos)
      memos.disturb = {
        delay(1.seconds)
        it.answer()
      }

      val answers = listOf("rises", "falls").map { async { commands.carryOut("phone", word(it)) } }.awaitAll()

      assertEquals(listOf(DeletedAnswer(true), DeletedAnswer(true)), answers)
      assertEquals(listOf("The river rises falls"), memos.texts)
    }

  @Test
  fun `when Memos says nothing for ten seconds then a stored write is found by the repeat`() =
    runTest {
      val memos = memos("a")
      val commands = commands(memos)
      memos.disturb = { call -> call.answer().also { if (call.isWrite) delay(11.seconds) } }

      assertEquals("unreachable", commands.reasonOf(word("rises")))
      assertEquals(10.seconds.inWholeMilliseconds, testScheduler.currentTime)

      memos.disturb = { it.answer() }
      assertEquals(DeletedAnswer(false), commands.carryOut("phone", word("rises")))
      assertEquals(listOf("PATCH a The river rises"), memos.writes)
    }

  @Test
  fun `when the turn does not come in time then the command is never carried out until it is repeated`() =
    runTest {
      val memos = memos("a")
      val commands = commands(memos)
      memos.disturb = {
        delay(9.seconds)
        it.answer()
      }
      // Three calls: the first command needs 27 seconds, and the time of the second ends three seconds after its turn came.
      val first = async { commands.carryOut("phone", word("rises")) }
      val second = async { commands.reasonOf(word("falls")) }
      runCurrent()

      assertEquals("busy", commands.reasonOf(word("freezes")))

      assertEquals(30.seconds.inWholeMilliseconds, testScheduler.currentTime)
      assertEquals(DeletedAnswer(true), first.await())
      assertEquals("unreachable", second.await())
      delay(60.seconds)
      assertEquals(listOf("The river rises"), memos.texts)

      memos.disturb = { it.answer() }
      assertEquals(DeletedAnswer(true), commands.carryOut("phone", word("freezes")))
      assertEquals(listOf("The river rises freezes"), memos.texts)
    }

  @Test
  fun `when the time ends between two writes then the turn comes free and the repeat does the rest`() =
    runTest {
      val memos = memos("a", "b")
      val commands = commands(memos)
      memos.disturb = {
        delay(9.seconds)
        it.answer()
      }

      assertEquals("unreachable", commands.reasonOf(word("rises")))
      assertEquals(30.seconds.inWholeMilliseconds, testScheduler.currentTime)
      delay(60.seconds)
      assertEquals(listOf("The river rises", "The river"), memos.texts)

      memos.disturb = { it.answer() }
      assertEquals(DeletedAnswer(true), commands.carryOut("phone", word("rises")))
      assertEquals(listOf("The river rises", "The river rises"), memos.texts)
    }

  @Test
  fun `when a command holds the turn then a read does not wait`() =
    runTest {
      val memos = memos("a")
      val commands = commands(memos)
      val isStored = CompletableDeferred<Unit>()
      memos.disturb = { call ->
        if (call.isWrite) isStored.await()
        call.answer()
      }
      val command = async { commands.carryOut("phone", word("rises")) }
      runCurrent()

      val thoughts = assertIs<Thoughts>(Reads(memos.client(), elapsedSettings, "1.0.0", CLOCK, ::println).answer(Read.Thoughts))

      assertEquals(listOf("The river"), thoughts.thoughts.map { it.text })
      isStored.complete(Unit)
      assertEquals(DeletedAnswer(true), command.await())
    }

  @Test
  fun `when the time of the command comes then it is that of its turn`() =
    runTest {
      val memos = memos("a")
      val times = mutableListOf<Instant>()
      var now = CLOCK.now()
      val clock =
        object : kotlin.time.Clock {
          override fun now() = now
        }
      val commands =
        Commands(memos.client(), OldTexts(folder, clock), "elapsed", clock) { command, time ->
          times += time
          stepsOf(command)
        }
      memos.disturb = {
        delay(1.seconds)
        now += 1.seconds
        it.answer()
      }

      listOf("rises", "falls").map { async { commands.carryOut("phone", word(it)) } }.awaitAll()

      assertEquals(listOf(CLOCK.now(), CLOCK.now() + 3.seconds), times)
      assertEquals(6.seconds, testScheduler.currentTime.milliseconds)
    }
}
