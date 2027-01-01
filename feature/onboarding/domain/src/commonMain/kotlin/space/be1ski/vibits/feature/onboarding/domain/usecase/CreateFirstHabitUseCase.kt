package space.be1ski.vibits.feature.onboarding.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.feature.habits.domain.formatHexColor
import space.be1ski.vibits.feature.habits.domain.habitIds
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.newHabitId
import space.be1ski.vibits.feature.habits.domain.singleLineLabel
import space.be1ski.vibits.feature.habits.domain.toMoment
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.NewId
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import kotlin.time.Clock

@Inject
class CreateFirstHabitUseCase(
  private val journals: Journals,
  private val newId: NewId,
  private val clock: Clock,
) {
  suspend operator fun invoke(
    name: String,
    color: HabitColor,
  ): Result<Unit> =
    runSuspendCatching {
      val offline = journals.current.value
      val label = singleLineLabel(name)
      check(label.isNotEmpty()) { "The habit has no name" }
      // The days of a list that was deleted are still there
      val id =
        newHabitId(
          label.lowercase(),
          taken =
            offline.view.value.journal
              .habitIds(),
        )
      val habit = Habit(id, label, formatHexColor(color))
      val command = PutHabitList(id = newId(), list = newId(), since = clock.now().toMoment(), habits = listOf(habit), base = null)
      check(offline.send(command, OFFLINE_OWNER)) { "The habit is not kept" }
    }
}
