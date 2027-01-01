package space.be1ski.vibits.feature.feed.presentation

import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.ShownDay
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.contract.listOn
import space.be1ski.vibits.contract.shownDay
import space.be1ski.vibits.feature.journal.domain.Journal

sealed interface FeedCard {
  data class OfList(
    val list: HabitList,
  ) : FeedCard

  /** [list] is the one of the date, null when there is none. [shown] has its habits in the same order. */
  data class OfDay(
    val day: Day,
    val list: HabitList?,
    val shown: ShownDay,
  ) : FeedCard

  data class OfThought(
    val thought: Thought,
  ) : FeedCard
}

private val newestFirst: Comparator<FeedCard> =
  compareByDescending<FeedCard> { card ->
    when (card) {
      is FeedCard.OfList -> card.list.since.instant
      is FeedCard.OfDay -> card.day.date.atStartOfDayIn(TimeZone.UTC)
      is FeedCard.OfThought -> card.thought.writtenAt.instant
    }
  }.thenBy { card ->
    when (card) {
      is FeedCard.OfList -> 0
      is FeedCard.OfDay -> 1
      is FeedCard.OfThought -> 2
    }
  }.thenBy { card ->
    when (card) {
      is FeedCard.OfList -> card.list.id
      is FeedCard.OfDay -> ""
      is FeedCard.OfThought -> card.thought.id
    }
  }

/** What the feed shows, the newest first, for a reader in [zone]. */
fun feedCards(
  journal: Journal,
  filter: PostFilter,
  zone: TimeZone,
): List<FeedCard> {
  val lists = { journal.lists.map(FeedCard::OfList) }
  val days = { journal.days.map { it.card(journal.lists, zone) } }
  val thoughts = { journal.thoughts.map(FeedCard::OfThought) }
  val cards =
    when (filter) {
      PostFilter.ALL -> lists() + days() + thoughts()
      PostFilter.CONFIG -> lists()
      PostFilter.HABIT_TRACKING -> days()
      PostFilter.REGULAR -> thoughts()
    }
  return cards.sortedWith(newestFirst)
}

private fun Day.card(
  lists: List<HabitList>,
  zone: TimeZone,
): FeedCard {
  val list = lists.listOn(date, zone)
  return FeedCard.OfDay(this, list, shownDay(date, list, this))
}
