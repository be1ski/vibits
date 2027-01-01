package space.be1ski.vibits.server.elapsed

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val SHORT = "#elapsed/haircut 2027-01-04T12:00:00 short"
private val JANUARY = YearMonth(2027, 1)

class ElapsedFormatTest {
  @Test
  fun `when a text of habits is read then it is written back byte for byte`() {
    listOf(
      "#elapsed/config\n\n$HAIRCUT\n",
      "#elapsed/config\n\n$HAIRCUT\nWatering the plants | #elapsed/plants | #4CAF50 | 2026-12-01T00:00:00\n",
      "#elapsed/config\n\n Water filter  | #elapsed/Фильтр-2/b | #00AAFF | 2026-12-01T08:30:59\n",
      "#elapsed/config\n\n\uD83D\uDC88\u200D & co. | #elapsed/x | #000000 | 0001-01-01T00:00:00\n",
      "#elapsed/config\n\n",
    ).forEach { text ->
      val parsed = parseHabits(text, "elapsed")
      assertEquals(emptyList(), parsed.reasons, text)
      assertEquals(text, writeHabits(parsed.rows, "elapsed"))
    }
  }

  @Test
  fun `when a text of events is read then it is written back byte for byte`() {
    listOf(
      "#elapsed/log 2027-01\n\n$SHORT\n",
      "#elapsed/log 2027-01\n\n#elapsed/plants 2027-01-01T00:00:00\n$SHORT\n",
      "#elapsed/log 2027-01\n\n#elapsed/plants 2027-01-31T23:59:59  two | spaces  inside\n",
      "#elapsed/log 2027-01\n\n",
    ).forEach { text ->
      val parsed = parseEvents(text, JANUARY, "elapsed")
      assertEquals(emptyList(), parsed.reasons, text)
      assertEquals(text, writeEvents(JANUARY, parsed.rows, "elapsed"))
    }
  }

  @Test
  fun `when a text is read then its rows hold every field`() {
    assertEquals(
      listOf(HabitRow("haircut", "Haircut", "#607D8B", LocalDateTime(2026, 11, 1, 12, 0, 0))),
      parseHabits("#other/config\n\nHaircut | #other/haircut | #607D8B | 2026-11-01T12:00:00\n", "other").rows,
    )
    assertEquals(
      listOf(
        EventRow("haircut", LocalDateTime(2027, 1, 4, 12, 0, 0), "short"),
        EventRow("haircut", LocalDateTime(2027, 1, 5, 0, 0, 0), null),
      ),
      parseEvents("#elapsed/log 2027-01\n\n$SHORT\n#elapsed/haircut 2027-01-05T00:00:00\n", JANUARY, "elapsed").rows,
    )
  }

  @Test
  fun `when a line of habits is wrong then the text is refused with the number of the line`() {
    listOf(
      "",
      " ",
      "$HAIRCUT ",
      "$HAIRCUT\r",
      "$HAIRCUT | x",
      "Haircut | #elapsed/haircut | #607D8B",
      "Haircut|#elapsed/haircut|#607D8B|2026-11-01T12:00:00",
      " | #elapsed/haircut | #607D8B | 2026-11-01T12:00:00",
      "   | #elapsed/haircut | #607D8B | 2026-11-01T12:00:00",
      "Hair#cut | #elapsed/haircut | #607D8B | 2026-11-01T12:00:00",
      "Hair|cut | #elapsed/haircut | #607D8B | 2026-11-01T12:00:00",
      "Hair\rcut | #elapsed/haircut | #607D8B | 2026-11-01T12:00:00",
      "Haircut | elapsed/haircut | #607D8B | 2026-11-01T12:00:00",
      "Haircut | #other/haircut | #607D8B | 2026-11-01T12:00:00",
      "Haircut | #elapsed/ | #607D8B | 2026-11-01T12:00:00",
      "Haircut | #elapsed/hair cut | #607D8B | 2026-11-01T12:00:00",
      "Haircut | #elapsed/hair\u00A0cut | #607D8B | 2026-11-01T12:00:00",
      "Haircut | #elapsed/hair#cut | #607D8B | 2026-11-01T12:00:00",
      "Haircut | #elapsed/logbook | #607D8B | 2026-11-01T12:00:00",
      "Haircut | #elapsed/config_2 | #607D8B | 2026-11-01T12:00:00",
      "Haircut | #elapsed/haircut | #607d8b | 2026-11-01T12:00:00",
      "Haircut | #elapsed/haircut | 607D8B | 2026-11-01T12:00:00",
      "Haircut | #elapsed/haircut | #607D8B | 2026-11-01",
      "Haircut | #elapsed/haircut | #607D8B | 2026-11-01T12:00",
      "Haircut | #elapsed/haircut | #607D8B | 2026-11-01T12:00:00Z",
      "Haircut | #elapsed/haircut | #607D8B | 2026-11-01 12:00:00",
      "Haircut | #elapsed/haircut | #607D8B | 2026-02-30T12:00:00",
      "Haircut | #elapsed/haircut | #607D8B | 2026-11-01T24:00:00",
      "Haircut | #elapsed/haircut | #607D8B | 2026-11-01T12:00:60",
    ).forEach { line ->
      val parsed = parseHabits("#elapsed/config\n\n$HAIRCUT\n$line\n", "elapsed")
      assertEquals(listOf("line 4 is not a habit"), parsed.reasons, line)
      assertEquals(listOf("haircut"), parsed.rows.map { it.id }, line)
    }
  }

  @Test
  fun `when a line of events is wrong then the text is refused with the number of the line`() {
    listOf(
      "",
      "$SHORT ",
      "$SHORT\r",
      "$SHORT #long",
      "$SHORT\u2028long",
      "$SHORT\u2029long",
      "$SHORT\u0085long",
      "$SHORT\u000Blong",
      "$SHORT\u000Clong",
      " $SHORT",
      "#elapsed/haircut",
      "#elapsed/haircut short",
      "#elapsed/haircut  2027-01-04T12:00:00",
      "#elapsed/haircut 2027-01-04T12:00:00 ",
      "#elapsed/haircut 2027-01-04T12:00:00short",
      "#elapsed/haircut 2027-01-04T12:00",
      "#elapsed/haircut 2027-01-32T12:00:00",
      "#elapsed/haircut 2027-02-01T00:00:00",
      "#elapsed/haircut 2026-12-31T23:59:59",
      "haircut 2027-01-04T12:00:00",
      "#other/haircut 2027-01-04T12:00:00",
      "#elapsed/ 2027-01-04T12:00:00",
      "#elapsed/log 2027-01-04T12:00:00",
      "#elapsed/configs 2027-01-04T12:00:00",
    ).forEach { line ->
      val parsed = parseEvents("#elapsed/log 2027-01\n\n$line\n$SHORT\n", JANUARY, "elapsed")
      assertEquals(listOf("line 3 is not an event of the month"), parsed.reasons, line)
      assertEquals(listOf("haircut"), parsed.rows.map { it.habit }, line)
    }
  }

  @Test
  fun `when the lines above and the end are wrong then each of them is a reason`() {
    val header = "line 1 is not the header alone"
    val second = "line 2 is missing or not empty"
    val end = "the text does not end with a line feed"
    mapOf(
      "#elapsed/config\n\n$HAIRCUT" to listOf(end),
      "#elapsed/config\n$HAIRCUT\n" to listOf(second),
      "#elapsed/config\n \n$HAIRCUT\n" to listOf(second),
      "#elapsed/config \n\n$HAIRCUT\n" to listOf(header),
      "#elapsed/config habits\n\n$HAIRCUT\n" to listOf(header),
      "#elapsed/config\n" to listOf(second),
      "#elapsed/config" to listOf(second, end),
      "\n#elapsed/config\n\n" to listOf(header, second, "line 3 is not a habit"),
      "#elapsed/config\r\n\r\n$HAIRCUT\r\n" to listOf(header, second, "line 3 is not a habit"),
    ).forEach { (text, reasons) -> assertEquals(reasons, parseHabits(text, "elapsed").reasons, text) }
  }

  @Test
  fun `when the first line of events does not name the month exactly then it is a reason`() {
    listOf(
      "#elapsed/log  2027-01" to JANUARY,
      "#elapsed/log 2027-01 " to JANUARY,
      "#elapsed/log\t2027-01" to JANUARY,
      "#elapsed/log" to null,
      "#elapsed/log null" to null,
      "#elapsed/log +12027-01" to YearMonth(12027, 1),
    ).forEach { (header, month) ->
      assertEquals(listOf("line 1 is not the header alone"), parseEvents("$header\n\n", month, "elapsed").reasons, header)
    }
  }

  @Test
  fun `when an id can stand in a tag and is not reserved then it passes and nothing else does`() {
    listOf("haircut", "Фильтр", "a/b", "my-log", "Log", "\uD83E\uDEB4").forEach { assertTrue(isElapsedId(it), it) }
    listOf(
      "",
      " ",
      "hair cut",
      "hair\tcut",
      "hair\u00A0cut",
      "hair\u2028cut",
      "hair\u0085cut",
      "#haircut",
      "hair|cut",
      "log",
      "logs",
      "config",
      "config_2",
    ).forEach { assertFalse(isElapsedId(it), it) }
  }
}
