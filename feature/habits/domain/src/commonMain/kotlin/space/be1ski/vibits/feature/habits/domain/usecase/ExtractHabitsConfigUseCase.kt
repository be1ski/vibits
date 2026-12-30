package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import space.be1ski.vibits.feature.habits.domain.model.HabitsConfigEntry
import space.be1ski.vibits.feature.habits.domain.parseConfigFromContent
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.isConfigMemo

/**
 * Extracts habits configuration entries from memos.
 * Config memos are identified by a PostTags.HABITS_CONFIG or PostTags.HABITS_CONFIG_ALT header.
 */
object ExtractHabitsConfigUseCase {
  operator fun invoke(
    memos: List<Memo>,
    timeZone: TimeZone,
  ): List<HabitsConfigEntry> {
    val entries =
      memos.mapNotNull { memo ->
        if (!memo.content.isConfigMemo()) {
          return@mapNotNull null
        }
        // Use createTime for config memos to keep date stable when content is edited
        val instant = memo.createTime ?: return@mapNotNull null
        val date = instant.toLocalDateTime(timeZone).date
        HabitsConfigEntry(date = date, habits = parseConfigFromContent(memo.content), memo = memo) to instant
      }
    return entries
      .sortedBy { it.second.toEpochMilliseconds() }
      .map { it.first }
  }

  /**
   * Returns the most recent habits config entry at or before [date].
   */
  fun forDate(
    entries: List<HabitsConfigEntry>,
    date: LocalDate,
  ): HabitsConfigEntry? = entries.lastOrNull { entry -> entry.date <= date }

  /**
   * Returns the config memo created on [date], the one that saving the settings on that day changes.
   */
  fun memoOf(
    entries: List<HabitsConfigEntry>,
    date: LocalDate,
  ): Memo? = entries.lastOrNull { it.date == date }?.memo
}
