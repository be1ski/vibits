package space.be1ski.vibits.server

import kotlinx.coroutines.withTimeoutOrNull
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.contract.ReadAnswer
import java.security.MessageDigest
import kotlin.time.Clock

private const val API = 1
private const val ACCOUNT_LENGTH = 16

/** Reads do not wait for the turn of a command. */
internal class Reads(
  private val memos: MemosClient,
  private val settings: ElapsedSettings,
  private val version: String,
  private val clock: Clock,
  private val log: (String) -> Unit,
) {
  suspend fun answer(read: Read): ReadAnswer =
    when (read) {
      Read.Meta -> meta()
      is Read.OfRecords ->
        inTime {
          val steps = stepsOf(read, settings, clock.now())
          steps.answer(memos.records(steps.query))
        }
    }

  private suspend fun meta(): Meta =
    try {
      val storage = inTime { memos.storage() }
      Meta(API, version, storage = "ok", account = accountOf(storage.createTime), memos = storage.version)
    } catch (e: Refusal) {
      val reason = (e.error as? ApiError.Unavailable)?.reason ?: throw e
      // This is an answer and no error, so nobody else tells the operator what was wrong.
      log("The storage is $reason: ${e.detail}")
      Meta(API, version, storage = reason, account = null, memos = null)
    }

  private suspend fun <T : Any> inTime(block: suspend () -> T): T =
    withTimeoutOrNull(REQUEST_LIMIT) { block() } ?: throw unreachable("the time of the read is over")
}

/** Not made from the name of the owner, which can change: devices would take the same data for somebody else's. */
private fun accountOf(createTime: String): String =
  MessageDigest
    .getInstance("SHA-256")
    .digest(createTime.encodeToByteArray())
    .toHexString()
    .take(ACCOUNT_LENGTH)
