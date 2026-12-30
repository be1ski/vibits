package space.be1ski.vibits.feature.habits.presentation.effect

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs

sealed interface HabitsEffect {
  sealed interface Memo : HabitsEffect

  sealed interface Refresh : HabitsEffect

  sealed interface Activity : HabitsEffect

  /**
   * Sets [marks] of a day and leaves its other marks alone. [memoName] is the memo the user opened, null when there was none.
   */
  data class SaveDailyMarks(
    val date: LocalDate,
    val marks: Map<HabitTag, IsSelected>,
    val memoName: String?,
  ) : Memo

  data class CreateMemo(
    val content: String,
  ) : Memo

  data class UpdateMemo(
    val name: String,
    val content: String,
  ) : Memo

  data class DeleteMemo(
    val name: String,
  ) : Memo

  data class SaveConfig(
    val content: String,
  ) : Memo

  data object RefreshMemos : Refresh

  data class RunPrewarmAllRanges(
    val memos: List<space.be1ski.vibits.feature.memos.domain.model.Memo>,
    val inputs: PrewarmInputs,
  ) : Activity
}
