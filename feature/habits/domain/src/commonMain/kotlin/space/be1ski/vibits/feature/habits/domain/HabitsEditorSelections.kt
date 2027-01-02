package space.be1ski.vibits.feature.habits.domain

import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitId
import space.be1ski.vibits.feature.habits.domain.model.IsSelected

/** What the editor of [day] shows when it opens. */
fun buildHabitsEditorSelections(
  day: ContributionDay,
  habitsConfig: List<HabitConfig>,
): Map<HabitId, IsSelected> =
  habitsConfig.associate { habit ->
    habit.id to (day.habitStatuses.firstOrNull { it.id == habit.id }?.done == true)
  }
