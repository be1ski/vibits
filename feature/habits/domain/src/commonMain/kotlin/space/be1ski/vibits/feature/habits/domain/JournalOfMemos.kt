package space.be1ski.vibits.feature.habits.domain

import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.contract.oldestListFirst
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractDailyMemosUseCase
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.PostTags
import space.be1ski.vibits.feature.memos.domain.model.isConfigPost
import space.be1ski.vibits.feature.memos.domain.model.isRegularPost
import space.be1ski.vibits.feature.memos.domain.model.writtenAt
import kotlin.time.Instant

private const val MEMO_NAME_PREFIX = "memos/"

/** The id that the list or the thought of this memo has in the journal. */
val Memo.journalId: String
  get() = name.removePrefix(MEMO_NAME_PREFIX)

/** What the reads of the server would give for these [memos]. A list or a thought without any time is left out. */
fun journalOf(memos: List<Memo>): Journal =
  Journal(
    lists =
      memos
        .filter { it.isConfigPost && it.writtenAt != null }
        .map(::habitListOf)
        .sortedWith(oldestListFirst),
    days =
      ExtractDailyMemosUseCase(memos)
        .map { (date, dailyMemos) -> Day(date, marksOf(dailyMemos)) }
        .filter { it.marks.isNotEmpty() }
        .sortedBy { it.date },
    thoughts =
      memos
        .filter { it.isRegularPost }
        .mapNotNull { memo -> memo.writtenAt?.let { Thought(memo.journalId, memo.content, it.toMoment(), hiddenContent = false) } }
        .sortedWith(compareBy(Thought::writtenAt, Thought::id)),
  )

/** The list in this [memo]. One without any time, which the journal leaves out, can still be opened and counts as the oldest. */
fun habitListOf(memo: Memo): HabitList =
  HabitList(memo.journalId, (memo.writtenAt ?: Instant.fromEpochSeconds(0)).toMoment(), listedHabits(memo))

/** The habits of the list in this [memo]; none when it has no list. */
fun listedHabits(memo: Memo): List<Habit> =
  parseConfigFromContent(memo.content).map { Habit(habitIdOf(it.tag), it.label, formatHexColor(it.color)) }

private fun marksOf(dailyMemos: List<Memo>): List<Mark> {
  val done = doneHabitTags(dailyMemos)
  val tags =
    dailyMemos
      .sortedWith(compareBy(nullsLast()) { it.writtenAt })
      .flatMap { habitsFromMemo(it.content) }
      .map { it.tag }
      .distinct()
  return tags.map { Mark(habitIdOf(it), it in done) }
}

private fun habitIdOf(tag: String): String = tag.removePrefix(PostTags.HABITS_PREFIX)
