package space.be1ski.vibits.feature.habits.domain

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.DailyMemoChange
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractDailyMemosUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo

/**
 * Statuses of a day: a habit is done when any of its [dailyMemos] has it done.
 */
fun buildDayStatuses(
  dailyMemos: List<Memo>,
  habits: List<HabitConfig>,
): List<HabitStatus> {
  val done = doneHabitTags(dailyMemos)
  return habits.map { HabitStatus(tag = it.tag, label = it.label, done = it.tag in done) }
}

/**
 * The writes that set [marks] on [date], whatever else is in [memos].
 *
 * A new mark goes to the main memo. A removed one leaves every memo of the date that has it done, or it would still show.
 * Only the single memo of a date is deleted, when nothing but its header is left.
 * Once all changes are carried out the same marks change nothing more, so marks can be sent until that is the case.
 */
fun dailyMemoChanges(
  memos: List<Memo>,
  date: LocalDate,
  marks: Map<HabitTag, IsSelected>,
): List<DailyMemoChange> {
  val dailyMemos = ExtractDailyMemosUseCase.forDate(memos, date)
  val done = doneHabitTags(dailyMemos)
  val readable = marks.filterKeys { isReadBack(it, date) }
  val removed = readable.filterValues { selected -> !selected }
  val added = readable.filter { (tag, selected) -> selected && tag !in done }
  if (dailyMemos.isEmpty()) {
    return if (added.isEmpty()) emptyList() else listOf(DailyMemoChange.Create(setHabitMarks(emptyDailyContent(date), added)))
  }
  return dailyMemos.mapIndexedNotNull { index, memo ->
    val content = setHabitMarks(memo.content, if (index == 0) removed + added else removed)
    when {
      content == memo.content -> null
      dailyMemos.size == 1 && hasOnlyDailyHeader(content) -> DailyMemoChange.Delete(memo.name)
      else -> DailyMemoChange.Update(memo.name, content)
    }
  }
}

/** A tag that the parser reads as another one or not at all, like `#habits/` alone, would be added anew each time. */
private fun isReadBack(
  tag: HabitTag,
  date: LocalDate,
): Boolean = extractDoneHabitTags(emptyDailyContent(date) + tag) == setOf(tag)

internal fun doneHabitTags(dailyMemos: List<Memo>): Set<HabitTag> = dailyMemos.flatMap { extractDoneHabitTags(it.content) }.toSet()
