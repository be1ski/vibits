package space.be1ski.vibits.server

import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RecordKindTest {
  @Test
  fun `when a memo starts with a header of the list then it is the list of habits`() {
    listOf(
      "#habits/config\nExercise | #habits/exercise",
      "#habits_config\nExercise",
      "#Habits_Config\nExercise | #habits/exercise\nDaily | #habits/daily",
      "#HABITS/CONFIG\nExercise | #habits/exercise",
      "#habits/config\n\nDaily walk | #habits/daily_walk | #4CAF50\n",
      "#habits/config\n\ndaily | #habits/daily | #4CAF50\n",
      "#habits/config\n\nExercise | #habits/exercise | #4CAF50\n",
      "#habits_config\r\nExercise | #habits/exercise",
      "#habits/config",
      "#habits/config   \nExercise",
      "\n  #habits/config\nExercise",
    ).forEach { text -> assertEquals(RecordKind.HabitList, recordKind(text, "elapsed"), text) }
  }

  @Test
  fun `when a memo starts with a daily header and a date then it is the day of that date`() {
    listOf(
      "#habits/daily 2024-01-15" to LocalDate(2024, 1, 15),
      "#daily 2024-01-15" to LocalDate(2024, 1, 15),
      "#habits/daily 2026-11-29\n\n#habits/daily_walk\n" to LocalDate(2026, 11, 29),
      "#habits/daily 2026-11-29\r\n#habits/exercise" to LocalDate(2026, 11, 29),
      "#habits/daily\t2026-11-29" to LocalDate(2026, 11, 29),
      "\n\n  #habits/daily 2026-11-29" to LocalDate(2026, 11, 29),
      "#daily\u00A02026-11-29" to LocalDate(2026, 11, 29),
      "#habits/daily\u00A02026-11-29\n#habits/exercise" to LocalDate(2026, 11, 29),
      "#DAILY 2026-11-29" to LocalDate(2026, 11, 29),
      "#Habits/Daily 2026-11-29" to LocalDate(2026, 11, 29),
      "#DA\u0130LY 2026-11-29" to LocalDate(2026, 11, 29),
      "#habits/daily 2026-11-29\n\n#habits/config\n" to LocalDate(2026, 11, 29),
      "#habits/daily 2026-11-29\n\n#habits/config_backup\n" to LocalDate(2026, 11, 29),
      "\n\n\n#habits/daily 2027-01-05\n\n#habits/reading\n" to LocalDate(2027, 1, 5),
    ).forEach { (text, date) -> assertEquals(RecordKind.Day(date), recordKind(text, "elapsed"), text) }
  }

  @Test
  fun `when a memo has no header on its first line then it is a thought`() {
    listOf(
      "#habits/exercise",
      "Some text\n#habits/config\nMore text",
      "Exercise | #habits/exercise\n#habits/config",
      "Some content #habits_config more text",
      "Notes #daily_journal",
      "Notes #dailyreading 2026-11-29",
      "Notes #daily/journal",
      "#dailyreading 2026-11-29",
      "#habits/daily_walk",
      "#habits/daily_walk 2026-11-29\n",
      "https://example.org/log#daily",
      "See https://example.org/log#daily 2026-11-29",
      "foo#daily 2026-11-29",
      "Today's habits #daily",
      "Notes\n#habits/daily 2026-11-29\n#habits/exercise",
      "#daily Met Ann, long talk",
      "#daily",
      "#habits/daily",
      "#habits/daily not-a-date\n#habits/exercise",
      "#habits/daily 2026-13-45",
      "#daily\n2026-11-29",
      "Notes #habits/configure",
      "Notes #habits_configuration",
      "#habits/configure the app",
      "#habits/config_backup",
      "",
      "A walk\n#elapsed/config",
      "A walk\n#habits/daily 2027-01-05",
      "#elapsed/logs",
      "#elapsed/logs 2027-01",
      "#elapsed/x",
      "#elapsed/configs",
      "#ELAPSED/config",
      "#other/config",
    ).forEach { text -> assertEquals(RecordKind.Thought, recordKind(text, "elapsed"), text) }
  }

  @Test
  fun `when a memo starts with the config tag of the prefix then it is the elapsed habits`() {
    listOf(
      "#elapsed/config\n\nHaircut | #elapsed/haircut | #607D8B | 2026-11-01T12:00:00\n" to "elapsed",
      "#elapsed/config" to "elapsed",
      "\n\n#elapsed/config\n" to "elapsed",
      "#other/config" to "other",
    ).forEach { (text, prefix) -> assertEquals(RecordKind.ElapsedHabits, recordKind(text, prefix), text) }
  }

  @Test
  fun `when the line of the log tag names a month then the memo is the events of that month`() {
    listOf(
      "#elapsed/log 2027-01\n\n#elapsed/haircut 2027-01-04T12:00:00 short\n",
      "#elapsed/log 2027-01",
    ).forEach { text -> assertEquals(RecordKind.ElapsedEvents(YearMonth(2027, 1)), recordKind(text, "elapsed"), text) }
  }

  @Test
  fun `when the line of the log tag names no month then the memo is events without a month`() {
    listOf(
      "#elapsed/log",
      "#elapsed/log 2027-13",
      "#elapsed/log January",
      "#elapsed/log\n\n#elapsed/haircut 2027-01-04T12:00:00\n",
      "#elapsed/log\n2027-01\n",
    ).forEach { text -> assertEquals(RecordKind.ElapsedEvents(null), recordKind(text, "elapsed"), text) }
  }

  @Test
  fun `when a text has a tag of the prefix anywhere then it has an elapsed tag`() {
    listOf(
      "#elapsed/haircut",
      "Went out #elapsed/haircut at noon",
      "x#elapsed/",
      "#ELAPSED/Haircut",
      "#Elapsed/haircut",
    ).forEach { text -> assertTrue(hasElapsedTag(text, "elapsed"), text) }
  }

  @Test
  fun `when a default ignorable character stands inside the tag then it is still an elapsed tag`() {
    listOf(
      0xAD..0xAD,
      0x34F..0x34F,
      0x61C..0x61C,
      0x115F..0x1160,
      0x17B4..0x17B5,
      0x180B..0x180F,
      0x200B..0x200F,
      0x202A..0x202E,
      0x2060..0x206F,
      0x3164..0x3164,
      0xFE00..0xFE0F,
      0xFEFF..0xFEFF,
      0xFFA0..0xFFA0,
      0xFFF0..0xFFF8,
      0x1BCA0..0x1BCA3,
      0x1D173..0x1D17A,
      0xE0000..0xE0FFF,
    ).flatMap { listOf(it.first, it.last) }.forEach { code ->
      val character = String(Character.toChars(code))
      assertTrue(hasElapsedTag("#elap" + character + "sed/x", "elapsed"), code.toString(16))
    }
  }

  @Test
  fun `when a combining mark follows the hash then it is still an elapsed tag`() {
    listOf("\u0301", "\u1AD0").forEach { mark -> assertTrue(hasElapsedTag("#" + mark + "elapsed/x", "elapsed"), mark) }
  }

  @Test
  fun `when a text has no tag of the prefix then it has no elapsed tag`() {
    listOf(
      "elapsed/haircut",
      "#elapsedx/haircut",
      "#elapsed",
      "# elapsed/haircut",
      "#elap sed/x",
      "",
    ).forEach { text -> assertFalse(hasElapsedTag(text, "elapsed"), text) }
  }
}
