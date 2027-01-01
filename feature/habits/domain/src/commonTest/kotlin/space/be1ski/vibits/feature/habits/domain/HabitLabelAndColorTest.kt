package space.be1ski.vibits.feature.habits.domain

import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HabitLabelAndColorTest {
  @Test
  fun `when name has line breaks then its lines are joined with one space`() {
    assertEquals("Gym Legs Arms", singleLineLabel(" Gym \r\n\r\n Legs\nArms\n"))
  }

  @Test
  fun `when name is one line then it is only trimmed`() {
    assertEquals("Gym |  evening", singleLineLabel(" Gym |  evening "))
  }

  @Test
  fun `when name has any of the line ends that the server refuses then it is one line too`() {
    listOf('\n', '\r', '\u000B', '\u000C', '\u0085', '\u2028', '\u2029').forEach { lineEnd ->
      assertEquals("Gym Legs", singleLineLabel("Gym${lineEnd}Legs$lineEnd"), "U+${lineEnd.code.toString(16)}")
    }
  }

  @Test
  fun `when hex color is valid 6 digits then parses with alpha`() {
    val result = parseHexColor("#FF5733")
    assertEquals(0xFFFF5733L, result) // Adds 0xFF alpha
  }

  @Test
  fun `when hex color without hash then parses with alpha`() {
    val result = parseHexColor("FF5733")
    assertEquals(0xFFFF5733L, result)
  }

  @Test
  fun `when hex color is invalid then returns null`() {
    assertNull(parseHexColor("invalid"))
    assertNull(parseHexColor("#GGG"))
  }

  @Test
  fun `when hex color is empty then returns null`() {
    assertNull(parseHexColor(""))
  }

  @Test
  fun `when hex color is 8 digits with alpha then parses correctly`() {
    val result = parseHexColor("#80FF5733")
    assertEquals(0x80FF5733L, result)
  }

  @Test
  fun `when color is valid then formats with hash and uppercase`() {
    val result = formatHexColor(HabitColor(0xFF5733L))
    assertEquals("#FF5733", result)
  }

  @Test
  fun `when color has leading zeros then pads correctly`() {
    val result = formatHexColor(HabitColor(0x000033L))
    assertEquals("#000033", result)
  }
}
