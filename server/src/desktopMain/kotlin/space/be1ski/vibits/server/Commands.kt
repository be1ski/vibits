package space.be1ski.vibits.server

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.CommandAnswer
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Less than the 40 seconds a sender waits. */
internal val REQUEST_LIMIT = 30.seconds

/**
 * Carries out one command at a time. Once a write may have left the server every surprise ends the command as unavailable:
 * nothing is looked up, tried again or remembered, as the repeat reads what stands there.
 */
internal class Commands(
  private val memos: MemosClient,
  private val oldTexts: OldTexts,
  private val prefix: String,
  private val clock: Clock,
  private val stepsOf: (Command, Instant) -> CommandSteps,
) {
  private val turn = Mutex()

  suspend fun carryOut(
    keyName: String,
    command: Command,
  ): CommandAnswer {
    var hasTurn = false
    val answer =
      withTimeoutOrNull(REQUEST_LIMIT) {
        turn.withLock {
          hasTurn = true
          carryOutNow(keyName, command)
        }
      }
    return answer ?: throw if (hasTurn) {
      unreachable("the time of the command is over")
    } else {
      Refusal(ApiError.Unavailable("The server is busy with other commands", "busy"))
    }
  }

  private suspend fun carryOutNow(
    keyName: String,
    command: Command,
  ): CommandAnswer {
    val steps = stepsOf(command, clock.now())
    val records = memos.records(steps.query)
    val writes =
      when (val plan = steps.plan(records)) {
        is Plan.Refuse -> throw Refusal(plan.error)
        is Plan.Carry -> plan.writes
      }
    if (writes.isNotEmpty()) oldTexts.keep(keyName, command.id, writes)
    val left = writes.fold(records) { left, write -> left.after(write, send(write)) }
    return steps.answer(left, writes.isNotEmpty())
  }

  private suspend fun send(write: Write): Record? =
    try {
      memos.carryOut(write)
    } catch (expected: IdTaken) {
      throw refusalOf(expected.write)
    }

  /** A repeat finds a record of the kind this command makes. Anything else would take the id for ever. */
  private suspend fun refusalOf(taken: Write.Create): Refusal {
    val there = memos.records(Query.One(taken.id)).firstOrNull()
    return if (there != null && recordKind(there.content, prefix) == recordKind(taken.content, prefix)) {
      unexpected("a new record found its id taken")
    } else {
      Refusal(ApiError.Invalid("The id belongs to another record"))
    }
  }
}
