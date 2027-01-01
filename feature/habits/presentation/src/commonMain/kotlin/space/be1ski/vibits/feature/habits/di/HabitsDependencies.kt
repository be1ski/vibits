package space.be1ski.vibits.feature.habits.di

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.NewId
import kotlin.time.Clock

/**
 * Dependencies for HabitsFeature.
 */
@Inject
class HabitsDependencies(
  val buildActivityDataUseCase: BuildActivityDataUseCase,
  val journals: Journals,
  val newId: NewId,
  val clock: Clock,
)
