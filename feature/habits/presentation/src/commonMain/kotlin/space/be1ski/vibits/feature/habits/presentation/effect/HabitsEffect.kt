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
   * Sets [marks] of a day and leaves its other marks alone. The memo is deleted only if [isDeleteConfirmed].
   */
  data class SaveDailyMarks(
    val date: LocalDate,
    val marks: Map<HabitTag, IsSelected>,
    val isDeleteConfirmed: Boolean,
  ) : Memo

  data class CreateMemo(
    val content: String,
  ) : Memo

  data class UpdateMemo(
    val openedMemo: space.be1ski.vibits.feature.memos.domain.model.Memo,
    val content: String,
  ) : Memo

  data class DeleteMemo(
    val memo: space.be1ski.vibits.feature.memos.domain.model.Memo,
  ) : Memo

  /** [openedMemo] is the config memo of the day when the user opened the settings, null when there was none. */
  data class SaveConfig(
    val content: String,
    val openedMemo: space.be1ski.vibits.feature.memos.domain.model.Memo?,
  ) : Memo

  data object RefreshMemos : Refresh

  data class RunPrewarmAllRanges(
    val memos: List<space.be1ski.vibits.feature.memos.domain.model.Memo>,
    val inputs: PrewarmInputs,
  ) : Activity
}
