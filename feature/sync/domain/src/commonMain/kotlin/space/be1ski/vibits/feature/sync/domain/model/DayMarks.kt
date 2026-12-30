package space.be1ski.vibits.feature.sync.domain.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import space.be1ski.vibits.feature.habits.domain.dailyMemoChanges
import space.be1ski.vibits.feature.habits.domain.model.DailyMemoChange
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.usecase.parseDailyDateFromContent
import space.be1ski.vibits.feature.memos.domain.model.Memo

/**
 * What a MARKS operation holds in its content: on [date] these habits are on, those are off.
 */
@Serializable
data class DayMarks(
  @SerialName("date") val date: LocalDate,
  @SerialName("marks") val marks: Map<HabitTag, IsSelected>,
) {
  fun toContent(): String = Json.encodeToString(this)
}

/**
 * @return null for a text change, and for marks that cannot be read: such an operation does nothing
 */
fun SyncOperation.dayMarks(): DayMarks? =
  content
    ?.takeIf { type == SyncOperationType.MARKS }
    ?.let { runCatching { Json.decodeFromString<DayMarks>(it) }.getOrNull() }

/** The changes of [memos] that the marks of this operation need. */
internal fun SyncOperation.markChanges(memos: List<Memo>): List<DailyMemoChange> =
  dayMarks()?.let { dailyMemoChanges(memos, it.date, it.marks) }.orEmpty()

/** The days that this operation concerns: that of its marks, or those its base and its new text name. */
fun SyncOperation.days(): Set<LocalDate> =
  setOfNotNull(dayMarks()?.date) + listOfNotNull(baseContent, content).mapNotNull { parseDailyDateFromContent(it) }
