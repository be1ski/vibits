package space.be1ski.vibits.server.daily

import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.oldestListFirst
import space.be1ski.vibits.server.PostTags
import space.be1ski.vibits.server.Query
import space.be1ski.vibits.server.Record
import space.be1ski.vibits.server.RecordKind
import space.be1ski.vibits.server.recordKind

// A filter may find more than [habitLists] and [days] read, never less. Memos searches the whole text, in any case.
internal const val LISTS_FILTER =
  """content.contains("${PostTags.HABITS_CONFIG}") || content.contains("${PostTags.HABITS_CONFIG_ALT}")"""

internal val dailyHabitsQuery = Query.Own("""content.contains("#habits") || content.contains("${PostTags.DAILY}")""")

internal fun List<Record>.dailyHabits(prefix: String) = DailyHabits(habitLists(prefix), days())

internal fun tagOf(habit: String): HabitTag = PostTags.HABITS_PREFIX + habit

private fun habitOf(tag: HabitTag): String = tag.removePrefix(PostTags.HABITS_PREFIX)

/** The lists among these records, the oldest first, then by id. */
internal fun List<Record>.habitLists(prefix: String): List<HabitList> =
  filter { recordKind(it.content, prefix) == RecordKind.HabitList }
    .map { HabitList(it.id, Moment(it.createTime), habitsIn(it.content)) }
    .sortedWith(oldestListFirst)

/** The habits that the text of a list names, as the reads show them. */
internal fun habitsIn(content: String): List<Habit> =
  parseConfigFromContent(content).map { Habit(habitOf(it.tag), it.label, formatHexColor(it.color)) }

/** The text of a list with these habits. Whether it says what was meant, only [habitsIn] tells. */
internal fun listContent(habits: List<Habit>): String =
  buildHabitsConfigContentFromList(
    habits.map { HabitConfig(tagOf(it.id), it.label, parseHexColor(it.color)?.let(::HabitColor) ?: DefaultHabitColor) },
  )

/**
 * The days among these records, by date. A day is the union of all records of its date: a habit is done when any of them
 * has it done, and the marks are in the order in which they first appear, beginning with the oldest record.
 * A tag without an id is no mark: an edit could neither set it nor take it away.
 */
internal fun List<Record>.days(): List<Day> =
  ExtractDailyMemosUseCase(this)
    .map { (date, records) ->
      val done = doneHabitTags(records)
      val tags = records.flatMap { habitsFromMemo(it.content) }.map { it.tag }.distinct() - PostTags.HABITS_PREFIX
      Day(date, tags.map { Mark(habitOf(it), it in done) })
    }.filter { it.marks.isNotEmpty() }
    .sortedBy { it.date }
