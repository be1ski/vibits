package space.be1ski.vibits.feature.homescreen.presentation.view

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import kotlin.test.Test
import kotlin.test.assertEquals

class LoadedFeedTest {
  @Test
  fun `when a journal is loaded then the memos of the feed give it back`() {
    val records =
      journal(
        lists =
          listOf(
            habitList("2026-11-01T12:00:00Z", "exercise" to "Exercise"),
            habitList("2026-11-18T12:00:00Z", "exercise" to "Exercise", "water" to "Water"),
          ),
        days = listOf(Day(LocalDate(2026, 11, 20), listOf(Mark("exercise", done = true), Mark("water", done = false)))),
        thoughts = listOf(thought("Morning walk notes", "2026-11-19T12:00:00Z"), thought("Lunch idea", "2026-11-21T12:00:00Z")),
      )

    val feed = loadedFeed(records, AppMode.OFFLINE)

    assertEquals(records, journalOf(feed.memos))
    assertEquals(records, feed.journal)
  }
}
