package space.be1ski.vibits.feature.habits.domain.model

import space.be1ski.vibits.core.utils.habits.DemoHabit

fun HabitConfig.demoHabit(): DemoHabit? = DemoHabit.fromId(id)
