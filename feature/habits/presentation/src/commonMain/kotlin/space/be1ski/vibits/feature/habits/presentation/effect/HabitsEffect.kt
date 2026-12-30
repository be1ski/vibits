package space.be1ski.vibits.feature.habits.presentation.effect

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs

sealed interface HabitsEffect {
  /** A write; its answer carries [saveId] back. */
  sealed interface Memo : HabitsEffect {
    val saveId: Int
  }

  sealed interface Refresh : HabitsEffect

  sealed interface Activity : HabitsEffect

  /**
   * Sets [marks] of a day and leaves its other marks alone. The memo is deleted only if [isDeleteConfirmed].
   */
  data class SaveDailyMarks(
    val date: LocalDate,
    val marks: Map<HabitTag, IsSelected>,
    val isDeleteConfirmed: Boolean,
    override val saveId: Int,
  ) : Memo

  data class CreateMemo(
    val content: String,
    override val saveId: Int,
  ) : Memo

  data class UpdateMemo(
    val openedMemo: space.be1ski.vibits.feature.memos.domain.model.Memo,
    val content: String,
    override val saveId: Int,
  ) : Memo

  data class DeleteMemo(
    val memo: space.be1ski.vibits.feature.memos.domain.model.Memo,
    override val saveId: Int,
  ) : Memo

  /** [openedMemo] is the config memo of the day when the user opened the settings, null when there was none. */
  data class SaveConfig(
    val content: String,
    val openedMemo: space.be1ski.vibits.feature.memos.domain.model.Memo?,
    override val saveId: Int,
  ) : Memo

  data object RefreshMemos : Refresh

  data class RunPrewarmAllRanges(
    val memos: List<space.be1ski.vibits.feature.memos.domain.model.Memo>,
    val inputs: PrewarmInputs,
  ) : Activity
}
