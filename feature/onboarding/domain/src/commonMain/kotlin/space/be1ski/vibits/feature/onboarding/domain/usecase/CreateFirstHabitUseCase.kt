package space.be1ski.vibits.feature.onboarding.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.feature.habits.domain.buildHabitsConfigContentFromList
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.normalizeHabitTag
import space.be1ski.vibits.feature.habits.domain.singleLineLabel
import space.be1ski.vibits.feature.memos.domain.model.PostTags
import space.be1ski.vibits.feature.memos.domain.usecase.CreateMemoUseCase

@Inject
class CreateFirstHabitUseCase(
  private val createMemo: CreateMemoUseCase,
) {
  suspend operator fun invoke(
    name: String,
    color: HabitColor,
  ): Result<Unit> =
    runSuspendCatching {
      val label = singleLineLabel(name)
      val habit = HabitConfig(tag = normalizeHabitTag(label.lowercase()), label = label, color = color)
      check(habit.tag != PostTags.HABITS_PREFIX) { "The habit name gives an empty tag" }
      createMemo(buildHabitsConfigContentFromList(listOf(habit)))
    }
}
