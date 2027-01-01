package space.be1ski.vibits.feature.feed.presentation.view

import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.feature.feed.presentation.PostFilter

/** Without [onDeleteThought] no card has the button for it. */
class FeedCallbacks(
  val onFilterChange: (PostFilter) -> Unit,
  val onRefresh: () -> Unit,
  val onThoughtClick: (Thought) -> Unit,
  val onListClick: (HabitList) -> Unit,
  val onDayClick: (Day) -> Unit,
  val onDeleteThought: ((Thought) -> Unit)?,
)
