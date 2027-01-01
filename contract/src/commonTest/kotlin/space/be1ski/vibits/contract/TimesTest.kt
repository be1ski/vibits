package space.be1ski.vibits.contract

import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class TimesTest {
  @Test
  fun `when a moment is not in the one form then it is refused`() {
    listOf(
      "",
      "2027-01-05",
      "2027-01-05T08:00:00.5Z",
      "2027-01-05T08:00:00.000Z",
      "2027-01-05T08:00:00",
      "2027-01-05T08:00Z",
      "2027-01-05t08:00:00Z",
      "2027-01-05T08:00:00z",
      "2027-01-05 08:00:00Z",
      "2027-01-05T08:00:00+0300",
      "2027-01-05T08:00:00+03",
      "2027-01-05T08:00:00+19:00",
      "2027-01-05T08:00:60Z",
      "2027-01-05T24:00:00Z",
      "2027-02-30T08:00:00Z",
      "+12027-01-05T08:00:00Z",
      " 2027-01-05T08:00:00Z",
      "2027-01-05T08:00:00Z\n",
    ).forEach { text ->
      assertNull(Moment.parseOrNull(text), text)
      assertFailsWith<SerializationException>(text) { Json.decodeFromString<Moment>(Json.encodeToString(text)) }
    }
  }

  @Test
  fun `when a moment has a year of other than four digits in UTC then it is refused`() {
    assertNull(Moment.parseOrNull("9999-12-31T23:59:59-01:00"))
    assertNull(Moment.parseOrNull("0000-01-01T00:00:00+01:00"))
    assertEquals("9999-12-31T23:59:59Z", Moment.parseOrNull("9999-12-31T23:59:59Z").toString())
  }

  @Test
  fun `when two moments are the same second then they are equal and keep their offset`() {
    val berlin = requireNotNull(Moment.parseOrNull("2027-01-05T09:00:00+01:00"))
    val utc = requireNotNull(Moment.parseOrNull("2027-01-05T08:00:00Z"))

    assertEquals(utc, berlin)
    assertEquals(utc.hashCode(), berlin.hashCode())
    assertEquals("2027-01-05T09:00:00+01:00", berlin.toString())
    assertEquals("2027-01-05T08:00:00Z", utc.toString())
  }

  @Test
  fun `when moments differ then they are ordered by time and not by text`() {
    val early = requireNotNull(Moment.parseOrNull("2027-01-05T09:00:00+03:00"))
    val late = requireNotNull(Moment.parseOrNull("2027-01-05T08:00:00Z"))

    assertNotEquals(early, late)
    assertTrue(early < late)
  }

  @Test
  fun `when an instant has a fraction of a second then it makes no moment`() {
    assertFailsWith<IllegalArgumentException> { Moment(Instant.parse("2027-01-05T08:00:00.5Z")) }
  }

  @Test
  fun `when a date is not in the one form then it is refused`() {
    listOf("", "2027-1-5", "+12027-01-05", "2027-02-30", "20270105", "2027-01-05T08:00:00Z", "2027-01-05 ").forEach { text ->
      assertNull(parseDateOrNull(text), text)
      assertFailsWith<SerializationException>(text) { Json.decodeFromString(DateSerializer, Json.encodeToString(text)) }
    }
  }

  @Test
  fun `when a date is in the one form then it is read and written back`() {
    assertEquals(LocalDate(2027, 1, 5), parseDateOrNull("2027-01-05"))
    assertEquals("\"2027-01-05\"", Json.encodeToString(DateSerializer, LocalDate(2027, 1, 5)))
  }
}
