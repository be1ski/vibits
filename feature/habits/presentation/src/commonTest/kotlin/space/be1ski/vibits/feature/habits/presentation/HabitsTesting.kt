package space.be1ski.vibits.feature.habits.presentation

import space.be1ski.vibits.core.elm.test.ReducerTestScope
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import kotlin.time.Clock
import kotlin.time.Instant

internal typealias HabitsTestScope = ReducerTestScope<HabitsAction, HabitsState, HabitsEffect, Nothing>

internal fun clockAt(time: String): Clock =
  object : Clock {
    override fun now(): Instant = Instant.parse(time)
  }
