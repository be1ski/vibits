package space.be1ski.vibits.contract

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DailyHabitIdTest {
  @Test
  fun `when a new id is a short text without separators then it passes`() {
    listOf("reading", "drink_water", "зарядка", "10,000-steps", "daily", "config", "habit/x", "\uD83D\uDEB0").forEach { id ->
      assertTrue(isNewDailyHabitId(id), id)
    }
  }

  @Test
  fun `when a new id is empty or has a separator or whitespace anywhere then it is refused`() {
    val refused =
      listOf(
        '#',
        '|',
        ' ',
        '\t',
        '\n',
        '\r',
        '\u000B',
        '\u000C',
        '\u001C',
        '\u001D',
        '\u001E',
        '\u001F',
        '\u00A0',
        '\u2003',
        '\u2028',
        '\u3000',
      )

    assertFalse(isNewDailyHabitId(""))
    refused.forEach { char ->
      listOf("$char", "${char}water", "drink${char}water", "water$char").forEach { id ->
        assertFalse(isNewDailyHabitId(id), "U+${char.code.toString(16)} in '$id'")
      }
    }
  }
}
