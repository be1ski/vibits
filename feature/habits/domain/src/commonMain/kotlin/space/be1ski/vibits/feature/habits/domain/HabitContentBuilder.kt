package space.be1ski.vibits.feature.habits.domain

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.memos.domain.model.MemoHeader
import space.be1ski.vibits.feature.memos.domain.model.PostTags

/**
 * Builds the content for a daily habits memo.
 */
fun buildDailyContent(
  date: LocalDate,
  habitsConfig: List<HabitConfig>,
  selections: Map<HabitTag, IsSelected>,
): String =
  buildString {
    append(PostTags.HABITS_DAILY).append(" ").append(date).append("\n\n")
    habitsConfig.forEach { habit ->
      val done = selections[habit.tag] == true
      if (done) {
        append(habit.tag).append('\n')
      }
    }
  }

/**
 * Date for the tracking card summary: only a `#habits/daily` header has one; a `#daily` memo shows its text.
 */
fun extractDateFromTrackingContent(content: String): LocalDate? =
  (MemoHeader.parse(content) as? MemoHeader.Daily)?.takeIf { it.marker == PostTags.HABITS_DAILY }?.date

/**
 * Builds the content for a habits config memo from a list of HabitConfig entries.
 */
fun buildHabitsConfigContentFromList(entries: List<HabitConfig>): String =
  buildString {
    append(PostTags.HABITS_CONFIG).append("\n\n")
    entries.forEach { entry ->
      append(entry.label)
        .append(" | ")
        .append(entry.tag)
        .append(" | ")
        .append(formatHexColor(entry.color))
        .append('\n')
    }
  }

/**
 * Builds initial editor selections from a contribution day.
 */
fun buildHabitsEditorSelections(
  day: ContributionDay,
  habitsConfig: List<HabitConfig>,
): Map<HabitTag, IsSelected> =
  if (habitsConfig.isNotEmpty()) {
    habitsConfig.associate { habit ->
      habit.tag to (day.habitStatuses.firstOrNull { it.tag == habit.tag }?.done == true)
    }
  } else {
    day.habitStatuses.associate { it.tag to it.done }
  }
