package space.be1ski.vibits.exchange

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.parseConfigFromContent
import space.be1ski.vibits.feature.habits.domain.usecase.parseDailyDateFromContent
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.isConfigPost
import kotlin.test.assertEquals

/** What has to be there in the end, worked out from who did what and not from what either side reads. */
internal class Ledger {
  private val marks = mutableMapOf<LocalDate, MutableMap<String, Boolean>>()
  private val arrived = mutableSetOf<String>()
  private val settled = mutableSetOf<String>()
  private val notes = mutableMapOf<String, String>()

  fun mark(
    date: LocalDate,
    habit: String,
    isDone: Boolean,
  ) {
    marks.getOrPut(date) { mutableMapOf() }[habit] = isDone
  }

  /** Free text between the marks of a day, in the memo called [name]. */
  fun note(
    name: String,
    text: String,
  ) {
    notes[name] = text
  }

  /** The record of the day is gone with its marks and notes; [left] stand in another one. */
  fun dayIsGone(
    name: String,
    date: LocalDate,
    left: Set<String>,
  ) {
    notes -= name
    marks[date] = left.associateWithTo(mutableMapOf()) { true }
  }

  /** This text has reached Memos, so it must not go unnoticed. */
  fun arrived(text: String?) {
    arrived += listOfNotNull(text)
  }

  /** Replaced or deleted by somebody who had seen it. */
  fun settled(text: String?) {
    settled += listOfNotNull(text)
  }

  fun assertHolds(
    reading: Reading,
    memos: List<Memo>,
    where: String,
  ) {
    val done =
      reading.days.associate { day ->
        day.date to
          day.marks
            .filter { it.isDone }
            .map { it.habit }
            .toSet()
      }
    val expected = marks.mapValues { (_, habits) -> habits.filterValues { it }.keys.toSet() }
    assertEquals(
      expected.filterValues { it.isNotEmpty() },
      done.filterValues { it.isNotEmpty() },
      "$where: each mark is the one that arrived last",
    )
    val texts = reading.lists.mapNotNull { textOf(it.habits) } + reading.thoughts.map { it.text }
    assertEquals(emptySet(), arrived - settled - texts.toSet(), "$where: no text is gone")
    assertEquals(
      emptyMap(),
      notes.filterNot { (name, text) -> memos.any { it.name == name && text in it.content } },
      "$where: no note of a day is gone",
    )
  }
}

/** What counts as the text of a memo: of a list its habits, as the two sides may write one list in two ways. A day has only marks. */
internal fun textOf(content: String?): String? =
  when {
    content == null || parseDailyDateFromContent(content) != null -> null
    Memo(content = content).isConfigPost -> textOf(parseConfigFromContent(content).toRead())
    else -> content
  }

/** Null for an empty list: nothing tells two of them apart. */
internal fun textOf(habits: List<ReadHabit>): String? = habits.takeIf { it.isNotEmpty() }?.toString()
