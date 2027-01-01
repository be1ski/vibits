package space.be1ski.vibits.server.elapsed

import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Problem
import space.be1ski.vibits.server.Record
import space.be1ski.vibits.server.assertRefused
import space.be1ski.vibits.server.elapsedSettings
import space.be1ski.vibits.server.record
import kotlin.test.Test
import kotlin.test.assertEquals

private const val LATE_HAIRCUT = "Haircut | #elapsed/haircut | #607D8B | 2026-11-03T12:00:00"
private const val NEITHER = "has the tag but is neither the list of habits nor a month"

/** The one rule: nothing is written while the records break their format, and nothing that would make them break it. */
class ElapsedBookTest {
  private val habits = habits(HAIRCUT, PLANTS)
  private val november = events("2026-11", "haircut 2026-11-29T12:00:00")
  private val january = events("2027-01", "haircut 2027-01-04T12:00:00 short")

  private class Broken(
    val records: List<Record>,
    vararg val problems: Pair<String, String>,
  )

  private val broken =
    listOf(
      // The state of a record
      Broken(listOf(habits.copy(isArchived = true)), "habits" to "is archived"),
      Broken(listOf(habits, january.copy(isPinned = true)), "2027-01" to "is pinned"),
      Broken(listOf(habits, january.copy(isPrivate = false)), "2027-01" to "is not private"),
      // Its text
      Broken(listOf(habits(HAIRCUT, "Plants")), "habits" to "line 4 is not a habit"),
      Broken(listOf(habits, events("2027-01", "haircut 2027-02-04T12:00:00")), "2027-01" to "line 3 is not an event of the month"),
      Broken(listOf(habits, record("january", "#elapsed/log January\n\n", now)), "january" to "line 1 is not the header alone"),
      Broken(listOf(habits()), "habits" to "names no habit"),
      Broken(listOf(habits, record("note", "Went for a #elapsed/haircut", now)), "note" to NEITHER),
      Broken(listOf(habits, record("day", "#habits/daily 2027-01-04\n\n#elapsed/haircut\n", now)), "day" to NEITHER),
      Broken(listOf(habits, record("note", "So short! #elapsed/haircut", now).copy(isComment = true)), "note" to NEITHER),
      // Two records of one sort, or months without a list
      Broken(
        listOf(habits, habits("Changing the filter | #elapsed/filter | #00AAFF | 2026-12-01T00:00:00", id = "second")),
        "habits" to "is one of 2 lists of habits",
        "second" to "is one of 2 lists of habits",
      ),
      Broken(
        listOf(habits, january, events("2027-01", "plants 2027-01-04T12:00:00", id = "second").copy(isComment = true)),
        "2027-01" to "is one of 2 records of its month",
        "second" to "is one of 2 records of its month",
      ),
      Broken(
        listOf(november, january),
        "2026-11" to "has events, but there is no list of habits",
        "2027-01" to "has events, but there is no list of habits",
      ),
      // Something twice
      Broken(listOf(habits(HAIRCUT, PLANTS, HAIRCUT)), "habits" to "names a habit that is listed twice"),
      Broken(
        listOf(habits, events("2027-01", "haircut 2027-01-04T12:00:00", "haircut 2027-01-04T12:00:00 short")),
        "2027-01" to "has an event that is recorded twice at 2027-01-04T12:00:00",
      ),
      Broken(
        listOf(habits(HAIRCUT), habits(PLANTS, HAIRCUT, id = "second")),
        "habits" to "is one of 2 lists of habits",
        "habits" to "names a habit that is listed twice",
        "second" to "is one of 2 lists of habits",
        "second" to "names a habit that is listed twice",
      ),
      Broken(
        listOf(habits, january, events("2027-01", "haircut 2027-01-04T12:00:00", id = "second")),
        "2027-01" to "is one of 2 records of its month",
        "2027-01" to "has an event that is recorded twice at 2027-01-04T12:00:00",
        "second" to "is one of 2 records of its month",
        "second" to "has an event that is recorded twice at 2027-01-04T12:00:00",
      ),
      // Times
      Broken(
        listOf(habits, events("2026-11", "haircut 2026-11-01T11:59:59")),
        "2026-11" to "has an event before the start of its habit at 2026-11-01T11:59:59",
      ),
      Broken(
        listOf(habits, events("2027-01", "haircut 2027-01-06T18:00:01")),
        "2027-01" to "has an event more than a day ahead at 2027-01-06T18:00:01",
      ),
      Broken(
        listOf(habits("Haircut | #elapsed/haircut | #607D8B | 2027-01-06T18:00:01")),
        "habits" to "has a start more than a day ahead at 2027-01-06T18:00:01",
      ),
      Broken(
        listOf(habits(LATE_HAIRCUT, HAIRCUT), events("2026-11", "haircut 2026-11-02T12:00:00")),
        "habits" to "names a habit that is listed twice",
        "2026-11" to "has an event before the start of its habit at 2026-11-02T12:00:00",
      ),
      Broken(
        listOf(habits(HAIRCUT, LATE_HAIRCUT), events("2026-11", "haircut 2026-11-02T12:00:00")),
        "habits" to "names a habit that is listed twice",
        "2026-11" to "has an event before the start of its habit at 2026-11-02T12:00:00",
      ),
      // All reasons, not only the first
      Broken(
        listOf(
          habits("Plants", HAIRCUT).copy(isPinned = true, isPrivate = false),
          events("2026-10", "haircut 2026-10-30T12:00:00", "plants"),
          record("note", "#elapsed/x", now).copy(isArchived = true),
        ),
        "habits" to "is pinned",
        "habits" to "is not private",
        "habits" to "line 3 is not a habit",
        "2026-10" to "line 4 is not an event of the month",
        "2026-10" to "has an event before the start of its habit at 2026-10-30T12:00:00",
        "note" to "is archived",
        "note" to NEITHER,
      ),
    )

  @Test
  fun `when a record breaks the format then the book names it with every reason`() {
    broken.forEach { case -> assertEquals(case.expected(), ElapsedBook(case.records, elapsedSettings, now).problems) }
  }

  @Test
  fun `when a record breaks the format then no command is carried out`() {
    broken.forEach { case ->
      listOf(
        putHabit(habit = "filter", label = "Changing the filter"),
        putHabit(),
        putEvent("2027-01-04T12:00:00Z", "short"),
        deleteEvent("2027-01-04T12:00:00Z", "short"),
        deleteEvent("2027-01-02T12:00:00Z"),
      ).forEach { command ->
        assertEquals(case.expected(), assertRefused<ApiError.Blocked>(planOf(command, case.records)).problems)
      }
    }
  }

  @Test
  fun `when a command would make the records break the format then nothing is written`() {
    val records = listOf(habits, november)

    assertRefused<ApiError.Invalid>(planOf(putHabit(habit = "plants", label = "Plants | pots"), records))
    assertRefused<ApiError.Invalid>(planOf(putHabit(habit = "filter", startedAt = "0000-01-01T00:00:00Z"), records, zoneBehindUtc))
    assertRefused<ApiError.BeforeStart>(planOf(putEvent("2026-11-01T11:59:59Z"), records))
    assertRefused<ApiError.Clock>(planOf(putEvent("2027-01-06T18:00:01Z"), records))
  }

  @Test
  fun `when the contract cannot read a time then it is a problem also in an event of a habit that is gone`() {
    fun problems(vararg records: Record) = ElapsedBook(records.toList(), zoneAheadOfUtc, now).problems.map { it.record to it.reason }
    val unreadable = "has a time that no answer can name"

    assertEquals(listOf("habits" to unreadable), problems(habits("Haircut | #elapsed/haircut | #607D8B | 0000-01-01T00:59:59")))
    assertEquals(listOf("0000-01" to unreadable), problems(habits, events("0000-01", "filter 0000-01-01T00:59:59")))
    assertEquals(emptyList(), problems(habits("Haircut | #elapsed/haircut | #607D8B | 0000-01-01T01:00:00")))
    assertEquals(emptyList(), problems(habits, events("0000-01", "filter 0000-01-01T01:00:00")))
  }

  @Test
  fun `when a client would put it right or pass over it then the records have no problem`() {
    listOf(
      emptyList(),
      listOf(habits),
      listOf(habits, november, january),
      listOf(habits, events("2026-12")),
      listOf(habits, events("2026-12", "plants 2026-12-20T12:00:00", "haircut 2026-12-02T12:00:00")),
      listOf(habits, events("2026-12", "plants 2026-12-20T12:00:00", "haircut 2026-12-20T12:00:00")),
      listOf(habits, events("2026-10", "filter 2026-10-20T12:00:00")),
      listOf(habits, events("2028-01", "filter 2028-01-20T12:00:00")),
      listOf(habits, events("2026-11", "haircut 2026-11-01T12:00:00")),
      listOf(habits, events("2027-01", "haircut 2027-01-06T18:00:00")),
      listOf(habits.copy(isComment = true), january.copy(isComment = true)),
      listOf(habits.copy(hiddenContent = true)),
    ).forEach { records -> assertEquals(emptyList(), ElapsedBook(records, elapsedSettings, now).problems) }
  }

  private fun Broken.expected() = problems.map { (record, reason) -> Problem(record, reason) }
}
