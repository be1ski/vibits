package space.be1ski.vibits.server.daily

import kotlin.jvm.JvmInline

@JvmInline
internal value class HabitColor(
  val argb: Long,
)

private const val DEFAULT_HABIT_ARGB = 0xFF4CAF50

internal val DefaultHabitColor = HabitColor(DEFAULT_HABIT_ARGB)
