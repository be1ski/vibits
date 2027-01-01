package space.be1ski.vibits.server

import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Moment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ChecksTest {
  @Test
  fun `when an id is a UUID in lower case then it passes and nothing else does`() {
    assertTrue(isUuid("41f7c2a8-9d3b-4e60-a1c5-7b8e2f6d0a94"))
    listOf(
      "",
      "41F7C2A8-9D3B-4E60-A1C5-7B8E2F6D0A94",
      "41f7c2a89d3b4e60a1c57b8e2f6d0a94",
      "41f7c2a8-9d3b-4e60-a1c5-7b8e2f6d0a9",
      "41f7c2a8-9d3b-4e60-a1c5-7b8e2f6d0a94?x",
      "{41f7c2a8-9d3b-4e60-a1c5-7b8e2f6d0a94}",
      "k7Yt2WmQ",
    ).forEach { assertFalse(isUuid(it), it) }
  }

  @Test
  fun `when a color has six capital digits then it passes and nothing else does`() {
    assertTrue(isColor("#4CAF50"))
    listOf("", "#4caf50", "4CAF50", "#4CAF5", "#4CAF500", "#FF4CAF50", "#GGGGGG", "#4CAF50 ").forEach { assertFalse(isColor(it), it) }
  }

  @Test
  fun `when a text is one line without spaces at its ends then it passes and nothing else does`() {
    listOf("Reading", "Drink  water", "a | b # c", "\uD83D\uDC69\u200D\uD83D\uDD2C").forEach { assertTrue(isOneLine(it), it) }
    listOf("", " ", "\t", " Reading", "Reading ", "Reading\u00A0", "\n").forEach { assertFalse(isOneLine(it), it) }
    listOf('\n', '\r', '\u000B', '\u000C', '\u0085', '\u2028', '\u2029').forEach { end ->
      assertFalse(isOneLine("Read${end}ing"), end.code.toString())
    }
  }

  @Test
  fun `when a moment is at most five minutes ahead then the clock is right`() {
    val now = Instant.parse("2027-01-05T06:20:00Z")

    assertNull(clockError("since", Moment(Instant.parse("2027-01-05T06:25:00Z")), now))
    assertNull(clockError("since", Moment(Instant.parse("2026-01-05T06:25:00Z")), now))
  }

  @Test
  fun `when a moment is more than five minutes ahead then the error has the time of the server in whole seconds`() {
    val now = Instant.parse("2027-01-05T06:20:00.700Z")

    assertEquals(
      ApiError.Clock("since lies in the future", Moment(Instant.parse("2027-01-05T06:20:00Z"))),
      clockError("since", Moment(Instant.parse("2027-01-05T06:25:01Z")), now),
    )
  }
}
