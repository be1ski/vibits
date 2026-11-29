package space.be1ski.vibits.feature.memos.domain.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PostTagsExtensionsTest {
  @Test
  fun `isConfigMemo when contains HABITS_CONFIG then returns true`() {
    val content = "Some text\n#habits/config\nMore text"

    assertTrue(content.isConfigMemo())
  }

  @Test
  fun `isConfigMemo when contains HABITS_CONFIG_ALT then returns true`() {
    val content = "Some text\n#habits_config\nMore text"

    assertTrue(content.isConfigMemo())
  }

  @Test
  fun `isConfigMemo when no config tag then returns false`() {
    val content = "#habits/exercise"

    assertFalse(content.isConfigMemo())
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
  }

  @Test
  fun `isDailyMemo when daily marker is followed by whitespace or end then returns true`() {
    assertTrue("#habits/daily 2026-11-29\n\n#habits/daily_walk\n".isDailyMemo())
    assertTrue("#habits/daily 2026-11-29\r\n#habits/exercise".isDailyMemo())
    assertTrue("#daily\n- task".isDailyMemo())
    assertTrue("Today's habits #daily".isDailyMemo())
  }

  @Test
  fun `isDailyMemo when daily memo lists habit tagged habits config_backup then returns true`() {
    val content = "#habits/daily 2026-11-29\n\n#habits/config_backup\n"

    assertTrue(content.isDailyMemo())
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
  }

  @Test
  fun `isConfigMemo when config marker is followed by whitespace or end then returns true`() {
    assertTrue("#habits/config\n\nExercise | #habits/exercise | #4CAF50\n".isConfigMemo())
    assertTrue("#habits/config\nExercise | #habits/exercise".isConfigMemo())
    assertTrue("#habits_config\r\nExercise | #habits/exercise".isConfigMemo())
    assertTrue("Exercise | #habits/exercise\n#habits/config".isConfigMemo())
  }

  @Test
  fun `isConfigTag when starts with HABITS_CONFIG then returns true`() {
    val tag = "#habits/config"

    assertTrue(tag.isConfigTag())
  }

  @Test
  fun `isConfigTag when starts with HABITS_CONFIG_ALT then returns true`() {
    val tag = "#habits_config"

    assertTrue(tag.isConfigTag())
  }

  @Test
  fun `isConfigTag when does not start with config prefix then returns false`() {
    val tag = "#habits/exercise"

    assertFalse(tag.isConfigTag())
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
