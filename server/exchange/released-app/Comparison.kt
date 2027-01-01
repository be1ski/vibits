package space.be1ski.vibits.exchange

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import space.be1ski.vibits.feature.habits.domain.buildHabitsConfigContentFromList
import space.be1ski.vibits.feature.habits.domain.extractDoneHabitTags
import space.be1ski.vibits.feature.habits.domain.formatHexColor
import space.be1ski.vibits.feature.habits.domain.habitsFromMemo
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.parseHexColor
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractDailyMemosUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.isRegularPost
import kotlin.time.Instant

internal data class ReadHabit(
  val id: String,
  val label: String,
  val color: String,
)

internal data class ReadList(
  val id: String,
  val since: Instant,
  val habits: List<ReadHabit>,
)

internal data class ReadMark(
  val habit: String,
  val isDone: Boolean,
)

internal data class ReadDay(
  val date: LocalDate,
  val marks: List<ReadMark>,
)

internal data class ReadThought(
  val id: String,
  val text: String,
  val writtenAt: Instant,
)

/** Daily habits and thoughts as one side reads them. */
internal data class Reading(
  val lists: List<ReadList>,
  val days: List<ReadDay>,
  val thoughts: List<ReadThought>,
)

/** Something that the two sides read differently. [date] is that of the thing; what stands there is for the throwaway Memos only. */
internal data class Difference(
  val what: String,
  val date: LocalDate,
  val old: Any?,
  val new: Any?,
)

internal fun habitOf(tag: String): String = tag.removePrefix("#habits/")

internal fun List<HabitConfig>.toRead() = map { ReadHabit(habitOf(it.tag), it.label, formatHexColor(it.color)) }

/** What the code of the released app reads in [memos]. Records that begin with one of [otherHeaders] are not its business. */
internal fun readByReleasedApp(
  memos: List<Memo>,
  otherHeaders: Set<String> = emptySet(),
) = Reading(
  lists =
    ExtractHabitsConfigUseCase(memos, TimeZone.UTC).map {
      ReadList(idOf(it.memo), requireNotNull(it.memo.createTime), it.habits.toRead())
    },
  days =
    ExtractDailyMemosUseCase(memos)
      .map { (date, ofDay) ->
        val done = ofDay.flatMap { extractDoneHabitTags(it.content) }.toSet()
        val tags = ofDay.flatMap { habitsFromMemo(it.content) }.map { it.tag }.distinct()
        ReadDay(date, tags.map { ReadMark(habitOf(it), it in done) })
      }.filter { it.marks.isNotEmpty() }
      .sortedBy { it.date },
  thoughts =
    memos
      .filter { it.isRegularPost && it.content.trimStart().takeWhile { char -> !char.isWhitespace() } !in otherHeaders }
      .map { ReadThought(idOf(it), it.content, requireNotNull(it.createTime)) }
      .sortedWith(compareBy(ReadThought::writtenAt, ReadThought::id)),
)

private fun idOf(memo: Memo) = memo.name.removePrefix("memos/")

internal fun readByServer(server: Http): Reading {
  val daily = server.get("/api/v1/habits/daily")
  return Reading(
    lists =
      daily.objects("lists").map { it.toReadList() },
    days =
      daily.objects("days").map { day ->
        val marks = day.objects("marks").map { ReadMark(it.text("habit"), it.getValue("done").jsonPrimitive.boolean) }
        ReadDay(LocalDate.parse(day.text("date")), marks)
      },
    thoughts =
      server.get("/api/v1/thoughts").objects("thoughts").map {
        ReadThought(it.text("id"), it.text("text"), Instant.parse(it.text("writtenAt")))
      },
  )
}

internal fun JsonObject.toReadList() = ReadList(text("id"), Instant.parse(text("since")), habitsIn(getValue("habits")))

private fun habitsIn(habits: JsonElement): List<ReadHabit> =
  habits.jsonArray.map { it.jsonObject }.map { ReadHabit(it.text("id"), it.text("label"), it.text("color")) }

internal fun JsonObject.objects(field: String): List<JsonObject> = getValue(field).jsonArray.map { it.jsonObject }

internal fun differences(
  old: Reading,
  new: Reading,
  zone: TimeZone,
): List<Difference> =
  between("list", old.lists, new.lists, { it.id }) { it.since.toLocalDateTime(zone).date } +
    between("day", old.days, new.days, { it.date }) { it.date } +
    between("thought", old.thoughts, new.thoughts, { it.id }) { it.writtenAt.toLocalDateTime(zone).date }

/** When each thing is the same on both sides, the order has to be the same, too. */
internal fun <T, K> between(
  what: String,
  old: List<T>,
  new: List<T>,
  keyOf: (T) -> K,
  dateOf: (T) -> LocalDate,
): List<Difference> {
  // Lists of things, as the same one could be there twice.
  val olds = old.groupBy(keyOf)
  val news = new.groupBy(keyOf)
  val changed = (olds.keys + news.keys).map { olds[it].orEmpty() to news[it].orEmpty() }.filter { (ones, others) -> ones != others }
  val moved = if (changed.isEmpty()) old.zip(new).filter { (one, other) -> one != other } else emptyList()
  return changed.map { (ones, others) -> Difference(what, dateOf((ones + others).first()), ones, others) } +
    moved.map { (one, other) -> Difference("order of each $what", dateOf(one), one, other) }
}

internal fun List<ReadHabit>.toListContent(): String =
  buildHabitsConfigContentFromList(
    map { HabitConfig("#habits/${it.id}", it.label, HabitColor(requireNotNull(parseHexColor(it.color)))) },
  )
