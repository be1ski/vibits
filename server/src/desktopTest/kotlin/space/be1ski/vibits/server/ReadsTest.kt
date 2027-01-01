package space.be1ski.vibits.server

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.contract.Moment
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

private val CLOCK = clockAt("2027-01-05T17:21:03Z")

@OptIn(ExperimentalCoroutinesApi::class)
class ReadsTest {
  private val log = mutableListOf<String>()

  private fun reads(memos: FakeMemos) = Reads(memos.client(), elapsedSettings, "1.0.0", CLOCK) { log += it }

  @Test
  fun `when Memos works then meta tells the account and the versions`() =
    runTest {
      val memos = fakeMemos(listOf(StoredRecord("a", "The river", Moment(CLOCK.now()))))

      // printf %s 2026-11-01T08:00:00Z | openssl dgst -sha256
      memos.disturb = { call ->
        if (call.name == "GET /api/memos") assertEquals("1", call.parameters["pageSize"])
        call.answer()
      }
      assertEquals(Meta(1, "1.0.0", "ok", "ad23f8e878e4efb9", "26.11.3"), reads(memos).answer(Read.Meta))
      assertEquals(listOf("GET /api/auth/me", "GET /api/memos", "GET /api/instance/profile"), memos.calls)
    }

  @Test
  fun `when one of the calls fails then meta tells the reason and nothing else`() =
    runTest {
      val withoutCount = StoredRecord("a", "The river", Moment(CLOCK.now())).toJson() - "commentCount"
      listOf<Triple<String, suspend () -> MemosReply, String>>(
        Triple("GET /api/auth/me", { throw IOException("refused") }, "unreachable"),
        Triple("GET /api/auth/me", { UNAUTHENTICATED }, "refused"),
        Triple("GET /api/memos", { MemosReply(502, "") }, "unreachable"),
        Triple("GET /api/memos", { ok(pageOf(listOf(JsonObject(withoutCount)))) }, "unexpected"),
        Triple("GET /api/memos", { RATE_LIMITED }, "limited"),
        Triple("GET /api/instance/profile", { ok("{}") }, "unexpected"),
      ).forEach { (name, reply, reason) ->
        val memos = fakeMemos()
        memos.disturb = { if (it.name == name) reply() else it.answer() }

        assertEquals(Meta(1, "1.0.0", reason, null, null), reads(memos).answer(Read.Meta), "$name $reason")
      }
      assertEquals(
        listOf(
          "The storage is unreachable: GET /api/auth/me has no answer",
          "The storage is refused: GET /api/auth/me 401",
          "The storage is unreachable: GET /api/memos 502",
          "The storage is unexpected: GET /api/memos commentCount",
          "The storage is limited: GET /api/memos 429",
          "The storage is unexpected: GET /api/instance/profile version",
        ),
        log,
      )
    }

  @Test
  fun `when a read takes more than thirty seconds then Memos is unreachable`() =
    runTest {
      val memos = fakeMemos()
      memos.disturb = {
        delay(9.seconds)
        ok(pageOf(emptyList(), "page ${memos.calls.size}"))
      }

      val refusal = assertFailsWith<Refusal> { reads(memos).answer(Read.Thoughts) }

      assertEquals("unreachable", assertIs<ApiError.Unavailable>(refusal.error).reason)
      assertEquals(30.seconds.inWholeMilliseconds, testScheduler.currentTime)
    }
}
