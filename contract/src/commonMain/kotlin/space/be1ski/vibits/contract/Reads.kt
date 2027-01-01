package space.be1ski.vibits.contract

import kotlinx.serialization.Serializable

sealed interface ReadAnswer

/** `GET /api/v1/meta`. [storage] is `ok` or one of the reasons of [ApiError.Unavailable]; then the last two are null. */
@Serializable
data class Meta(
  val api: Int,
  val server: String,
  val storage: String,
  val account: String?,
  val memos: String?,
) : ReadAnswer

/** `GET /api/v1/habits/daily`. Lists by `since`, then id; days by date. */
@Serializable
data class DailyHabits(
  val lists: List<HabitList>,
  val days: List<Day>,
) : ReadAnswer

/** `GET /api/v1/thoughts`, the oldest first, then by id. */
@Serializable
data class Thoughts(
  val thoughts: List<Thought>,
) : ReadAnswer

/** `GET /api/v1/habits/daily/summary`. */
@Serializable
data class DailySummary(
  val from: Date,
  val to: Date,
  val zone: String,
  val days: List<ShownDay>,
  val total: Total,
  val habits: List<HabitTotal>,
) : ReadAnswer

/** What a date shows. [extra] are done marks outside the list of the date. */
@Serializable
data class ShownDay(
  val date: Date,
  val done: Int,
  val of: Int,
  val extra: List<String>,
  val habits: List<ShownHabit>,
)

@Serializable
data class ShownHabit(
  val id: String,
  val label: String,
  val done: Boolean,
)

@Serializable
data class Total(
  val done: Int,
  val of: Int,
  val percent: Int?,
)

@Serializable
data class HabitTotal(
  val id: String,
  val label: String,
  val done: Int,
  val of: Int,
)

/** `GET /api/v1/habits/elapsed`. */
@Serializable
data class ElapsedHabits(
  val zone: String,
  val from: Date?,
  val to: Date?,
  val habits: List<ElapsedHabitNumbers>,
  val problems: List<Problem>,
) : ReadAnswer

/** Lengths are days with three decimals. */
@Serializable
data class ElapsedHabitNumbers(
  val id: String,
  val label: String,
  val color: String,
  val startedAt: Moment,
  val sinceLast: Double,
  val total: Int,
  val longest: Double,
  val average: Double,
  val period: ElapsedPeriod,
)

/** [longest] and [average] of the intervals that ended in the period, null when none did. */
@Serializable
data class ElapsedPeriod(
  val events: List<Event>,
  val longest: Double?,
  val average: Double?,
)
