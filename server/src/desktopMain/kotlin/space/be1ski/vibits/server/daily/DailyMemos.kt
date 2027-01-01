package space.be1ski.vibits.server.daily

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.server.Record

/**
 * The writes that set [marks] on [date], whatever else is in [memos].
 *
 * A new mark goes to the main memo. A removed one leaves every memo of the date that has it done, or it would still show.
 * Only the single memo of a date is deleted, when nothing but its header is left.
 * Once all changes are carried out the same marks change nothing more, so marks can be sent until that is the case.
 */
internal fun dailyMemoChanges(
  memos: List<Record>,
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
      dailyMemos.size == 1 && hasOnlyDailyHeader(content) -> DailyMemoChange.Delete(memo.id)
      else -> DailyMemoChange.Update(memo.id, content)
    }
  }
}

/** A tag that the parser reads as another one or not at all, like `#habits/` alone, would be added anew each time. */
internal fun isReadBack(
  tag: HabitTag,
  date: LocalDate,
): Boolean = extractDoneHabitTags(emptyDailyContent(date) + tag) == setOf(tag)

internal fun doneHabitTags(dailyMemos: List<Record>): Set<HabitTag> = dailyMemos.flatMap { extractDoneHabitTags(it.content) }.toSet()
