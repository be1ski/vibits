package space.be1ski.vibits.feature.memos.domain.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PostTagsExtensionsTest {
  private fun String.isDailyMemo(): Boolean = MemoHeader.parse(this) is MemoHeader.Daily

  @Test
  fun `isConfigMemo when header is HABITS_CONFIG then returns true`() {
    val content = "#habits/config\nExercise | #habits/exercise"

    assertTrue(content.isConfigMemo())
  }

  @Test
  fun `isConfigMemo when header is HABITS_CONFIG_ALT then returns true`() {
    val content = "#habits_config\nExercise"

    assertTrue(content.isConfigMemo())
  }

  @Test
  fun `isConfigMemo when no config tag then returns false`() {
    val content = "#habits/exercise"

    assertFalse(content.isConfigMemo())
  }

  @Test
  fun `isConfigMemo when config marker is below the header then returns false`() {
    assertFalse("Some text\n#habits/config\nMore text".isConfigMemo())
    assertFalse("Exercise | #habits/exercise\n#habits/config".isConfigMemo())
    assertFalse("Some content #habits_config more text".isConfigMemo())
  }

  @Test
  fun `isConfigMemo when daily memo lists habit tagged habits config then returns false`() {
    val content = "#habits/daily 2026-11-29\n\n#habits/config\n"

    assertFalse(content.isConfigMemo())
  }

  @Test
  fun `isConfigMemo when config header has different case then returns true`() {
    assertTrue("#Habits_Config\nExercise | #habits/exercise\nDaily | #habits/daily".isConfigMemo())
    assertTrue("#HABITS/CONFIG\nExercise | #habits/exercise".isConfigMemo())
  }

  @Test
  fun `isDailyMemo when contains HABITS_DAILY then returns true`() {
    val content = "#habits/daily 2024-01-15"

    assertTrue(content.isDailyMemo())
  }

  @Test
  fun `isDailyMemo when contains DAILY then returns true`() {
    val content = "#daily 2024-01-15"

    assertTrue(content.isDailyMemo())
  }

  @Test
  fun `isDailyMemo when no daily tag then returns false`() {
    val content = "#habits/exercise"

    assertFalse(content.isDailyMemo())
  }

  @Test
  fun `isDailyMemo when config lists daily walk habit then returns false`() {
    val content = "#habits/config\n\nDaily walk | #habits/daily_walk | #4CAF50\n"

    assertFalse(content.isDailyMemo())
  }

  @Test
  fun `isDailyMemo when config lists habit tagged habits daily then returns false`() {
    val content = "#habits/config\n\ndaily | #habits/daily | #4CAF50\n"

    assertFalse(content.isDailyMemo())
  }

  @Test
  fun `isDailyMemo when tag only starts with daily then returns false`() {
    assertFalse("Notes #daily_journal".isDailyMemo())
    assertFalse("Notes #dailyreading 2026-11-29".isDailyMemo())
    assertFalse("Notes #daily/journal".isDailyMemo())
    assertFalse("#dailyreading 2026-11-29".isDailyMemo())
  }

  @Test
  fun `isDailyMemo when header is a habit tag starting with daily then returns false`() {
    assertFalse("#habits/daily_walk".isDailyMemo())
    assertFalse("#habits/daily_walk 2026-11-29\n".isDailyMemo())
  }

  @Test
  fun `isDailyMemo when daily marker is inside a link then returns false`() {
    assertFalse("https://example.org/log#daily".isDailyMemo())
    assertFalse("See https://example.org/log#daily 2026-11-29".isDailyMemo())
    assertFalse("foo#daily 2026-11-29".isDailyMemo())
  }

  @Test
  fun `isDailyMemo when daily marker is below the header then returns false`() {
    assertFalse("Today's habits #daily".isDailyMemo())
    assertFalse("Notes\n#habits/daily 2026-11-29\n#habits/exercise".isDailyMemo())
  }

  @Test
  fun `isDailyMemo when daily marker is followed by whitespace and date then returns true`() {
    assertTrue("#habits/daily 2026-11-29\n\n#habits/daily_walk\n".isDailyMemo())
    assertTrue("#habits/daily 2026-11-29\r\n#habits/exercise".isDailyMemo())
    assertTrue("#habits/daily\t2026-11-29".isDailyMemo())
    assertTrue("\n\n  #habits/daily 2026-11-29".isDailyMemo())
  }

  @Test
  fun `isDailyMemo when daily marker has no valid date after it then returns false`() {
    assertFalse("#daily Met Ann, long talk".isDailyMemo())
    assertFalse("#daily".isDailyMemo())
    assertFalse("#habits/daily".isDailyMemo())
    assertFalse("#habits/daily not-a-date\n#habits/exercise".isDailyMemo())
    assertFalse("#habits/daily 2026-13-45".isDailyMemo())
    assertFalse("#daily\n2026-11-29".isDailyMemo())
  }

  @Test
  fun `isDailyMemo when daily marker is followed by no-break space then returns true`() {
    assertTrue("#daily 2026-11-29".isDailyMemo())
    assertTrue("#habits/daily 2026-11-29\n#habits/exercise".isDailyMemo())
  }

  @Test
  fun `isDailyMemo when daily header has different case then returns true`() {
    assertTrue("#DAILY 2026-11-29".isDailyMemo())
    assertTrue("#Habits/Daily 2026-11-29".isDailyMemo())
    assertTrue("#DAİLY 2026-11-29".isDailyMemo())
  }

  @Test
  fun `isDailyMemo when daily memo lists habit tagged habits config then returns true`() {
    val content = "#habits/daily 2026-11-29\n\n#habits/config\n"

    assertTrue(content.isDailyMemo())
  }

  @Test
  fun `isDailyMemo when daily memo lists habit tagged habits config_backup then returns true`() {
    val content = "#habits/daily 2026-11-29\n\n#habits/config_backup\n"

    assertTrue(content.isDailyMemo())
  }

  @Test
  fun `isDailyMemo when config header has different case and lists habit tagged habits daily then returns false`() {
    val content = "#Habits_Config\nExercise | #habits/exercise\nDaily | #habits/daily"

    assertFalse(content.isDailyMemo())
  }

  @Test
  fun `isConfigMemo when daily memo lists habit tagged habits config_backup then returns false`() {
    val content = "#habits/daily 2026-11-29\n\n#habits/config_backup\n"

    assertFalse(content.isConfigMemo())
  }

  @Test
  fun `isConfigMemo when tag only starts with config marker then returns false`() {
    assertFalse("Notes #habits/configure".isConfigMemo())
    assertFalse("Notes #habits_configuration".isConfigMemo())
    assertFalse("#habits/configure the app".isConfigMemo())
    assertFalse("#habits/config_backup".isConfigMemo())
  }

  @Test
  fun `isConfigMemo when config marker is followed by whitespace or end then returns true`() {
    assertTrue("#habits/config\n\nExercise | #habits/exercise | #4CAF50\n".isConfigMemo())
    assertTrue("#habits/config\nExercise | #habits/exercise".isConfigMemo())
    assertTrue("#habits_config\r\nExercise | #habits/exercise".isConfigMemo())
    assertTrue("#habits/config".isConfigMemo())
    assertTrue("#habits/config   \nExercise".isConfigMemo())
    assertTrue("\n  #habits/config\nExercise".isConfigMemo())
  }

  @Test
  fun `stripHabitPrefixes when has HABITS_PREFIX then removes it`() {
    val tag = "#habits/exercise"

    val result = tag.stripHabitPrefixes()

    kotlin.test.assertEquals("exercise", result)
  }

  @Test
  fun `stripHabitPrefixes when has HABIT_PREFIX then removes it`() {
    val tag = "#habit/reading"

    val result = tag.stripHabitPrefixes()

    kotlin.test.assertEquals("reading", result)
  }

  @Test
  fun `stripHabitPrefixes when has no prefix then returns original`() {
    val tag = "exercise"

    val result = tag.stripHabitPrefixes()

    kotlin.test.assertEquals("exercise", result)
  }
}
