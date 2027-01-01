package space.be1ski.vibits.feature.habits.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.ShownDay
import space.be1ski.vibits.contract.ShownHabit
import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import kotlin.time.Instant

/** The storage keeps whole seconds. */
fun Instant.toMoment(): Moment = Moment(Instant.fromEpochSeconds(epochSeconds))

fun Moment.dateIn(timeZone: TimeZone): LocalDate = instant.toLocalDateTime(timeZone).date

/** The habits of this list, each with its bare id for a tag; none when there is no list. */
fun HabitList?.toHabitConfigs(): List<HabitConfig> = this?.habits.orEmpty().toHabitConfigs()

fun List<Habit>.toHabitConfigs(): List<HabitConfig> = map(Habit::toHabitConfig)

private fun Habit.toHabitConfig() =
  HabitConfig(tag = id, label = label, color = parseHexColor(color)?.let(::HabitColor) ?: DefaultHabitColor)

internal val ShownDay.completionRatio: Float
  get() = if (of > 0) done.toFloat() / of else 0f

internal fun ShownDay.toHabitStatuses(): List<HabitStatus> = habits.map(ShownHabit::toHabitStatus)

private fun ShownHabit.toHabitStatus() = HabitStatus(tag = id, label = label, done = done)
