package space.be1ski.vibits.server.elapsed

import kotlinx.serialization.json.Json
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.EventFields
import space.be1ski.vibits.contract.encodeAnswer
import space.be1ski.vibits.server.Plan
import space.be1ski.vibits.server.Query
import space.be1ski.vibits.server.Write
import space.be1ski.vibits.server.assertRefused
import space.be1ski.vibits.server.record
import kotlin.test.Test
import kotlin.test.assertEquals

class ElapsedEventsTest {
  private val habits = habits(HAIRCUT, PLANTS)
  private val january = events("2027-01", "haircut 2027-01-04T12:00:00 short")
  private val records = listOf(habits, january)

  @Test
  fun `when a command is about elapsed habits then it asks for every record with a tag of the prefix`() {
    val query = elapsedSteps(putEvent("2027-01-04T12:00:00Z"), threeHoursAhead, now).query

    assertEquals(Query.Everything("""tags.exists(t, t.startsWith("other/"))"""), query)
  }

  @Test
  fun `when it is the first event of a month then its record is made with the moment of the event`() {
    assertEquals(
      Plan.Carry(
        listOf(
          Write.Create(
            "elapsed-log-2026-12",
            "#elapsed/log 2026-12\n\n#elapsed/plants 2026-12-20T07:30:00\n",
            moment("2026-12-20T07:30:00Z").instant,
          ),
        ),
      ),
      planOf(putEvent("2026-12-20T07:30:00Z", habit = "plants"), records),
    )
  }

  @Test
  fun `when the zone of the records is ahead then the first second of its month belongs to it`() {
    val habits = habits(HAIRCUT).let { it.copy(content = it.content.replace("elapsed", "other")) }
    val first = moment("2026-12-31T21:00:00Z")

    assertEquals(
      Plan.Carry(
        listOf(Write.Create("other-log-2027-01", "#other/log 2027-01\n\n#other/haircut 2027-01-01T00:00:00\n", first.instant)),
      ),
      planOf(putEvent("2026-12-31T21:00:00Z"), listOf(habits), threeHoursAhead),
    )
  }

  @Test
  fun `when the month has a record then the event goes in by time and then the order of the habits and then the id`() {
    val month =
      events(
        "2027-01",
        "haircut 2027-01-04T12:00:00 short",
        "filter 2027-01-04T12:00:00",
        "boiler 2027-01-04T12:00:00",
        "haircut 2027-01-02T09:00:00",
        id = "f3Kq8sVnT2",
      )

    assertEquals(
      Plan.Carry(
        listOf(
          Write.Edit(
            month,
            events(
              "2027-01",
              "haircut 2027-01-02T09:00:00",
              "haircut 2027-01-04T12:00:00 short",
              "plants 2027-01-04T12:00:00 all of them",
              "boiler 2027-01-04T12:00:00",
              "filter 2027-01-04T12:00:00",
            ).content,
          ),
        ),
      ),
      planOf(putEvent("2027-01-04T12:00:00Z", "all of them", "plants"), listOf(habits, month)),
    )
  }

  @Test
  fun `when the seen note still stands there then it is replaced`() {
    mapOf(
      putEvent("2027-01-04T12:00:00Z", "very short", base = EventFields("short")) to "haircut 2027-01-04T12:00:00 very short",
      putEvent("2027-01-04T12:00:00Z", null, base = EventFields("short")) to "haircut 2027-01-04T12:00:00",
    ).forEach { (command, line) ->
      assertEquals(Plan.Carry(listOf(Write.Edit(january, events("2027-01", line).content))), planOf(command, records), line)
    }
  }

  @Test
  fun `when the note of an event ahead of the clock is changed then its moment is not new and passes`() {
    val ahead = events("2027-01", "haircut 2027-01-05T20:00:00 short")

    assertEquals(
      Plan.Carry(listOf(Write.Edit(ahead, events("2027-01", "haircut 2027-01-05T20:00:00").content))),
      planOf(putEvent("2027-01-05T20:00:00Z", base = EventFields("short")), listOf(habits, ahead)),
    )
  }

  @Test
  fun `when what is wanted already stands there then nothing is written whatever the base`() {
    listOf(
      putEvent("2027-01-04T12:00:00Z", "short"),
      putEvent("2027-01-04T15:00:00+03:00", "short"),
      putEvent("2027-01-04T12:00:00Z", "short", base = EventFields(null)),
      deleteEvent("2027-01-04T12:00:01Z", "short"),
      deleteEvent("2026-12-04T12:00:00Z"),
      deleteEvent("2027-01-04T12:00:00Z", "short", habit = "plants"),
      deleteEvent("2027-01-04T12:00:00Z", "short", habit = "unknown"),
    ).forEach { assertEquals(Plan.Carry(emptyList()), planOf(it, records)) }
  }

  @Test
  fun `when something else than the base stands there then it is a conflict with what stands there`() {
    mapOf(
      putEvent("2027-01-04T12:00:00Z") to """{"note":"short"}""",
      putEvent("2027-01-04T12:00:00Z", "long") to """{"note":"short"}""",
      putEvent("2027-01-04T12:00:00Z", "long", base = EventFields(null)) to """{"note":"short"}""",
      putEvent("2027-01-04T12:00:01Z", "long", base = EventFields("short")) to "null",
      deleteEvent("2027-01-04T12:00:00Z") to """{"note":"short"}""",
    ).forEach { (command, expected) ->
      assertEquals(Json.parseToJsonElement(expected), assertRefused<ApiError.Conflict>(planOf(command, records)).now)
    }
  }

  @Test
  fun `when a note cannot stand in the record then the command is refused before the records are looked at`() {
    val damaged = listOf(habits("Plants"))
    listOf("", " ", " short", "short ", "short\nlong", "short\u2028long", "short #1").forEach { note ->
      assertRefused<ApiError.Invalid>(planOf(putEvent("2027-01-04T12:00:00Z", note), damaged), note)
    }
    assertRefused<ApiError.ReservedText>(planOf(putEvent("2027-01-04T12:00:00Z", "see #elap\u200Dsed/x"), damaged))
  }

  @Test
  fun `when the habit does not exist then an event of it is refused also where one is left over`() {
    val leftOver = events("2026-10", "filter 2026-10-20T12:00:00")

    listOf("2026-10-20T12:00:00Z", "2027-01-04T12:00:00Z").forEach { at ->
      val error = assertRefused<ApiError.UnknownHabit>(planOf(putEvent(at, habit = "filter"), listOf(habits, leftOver)))
      assertEquals(listOf("filter"), error.habits)
    }
    assertEquals(Plan.Carry(emptyList()), planOf(deleteEvent("2026-10-20T12:00:00Z", habit = "filter"), listOf(habits, leftOver)))
  }

  @Test
  fun `when the event is before the start then the error has the start and the first event`() {
    val error = assertRefused<ApiError.BeforeStart>(planOf(putEvent("2026-11-30T23:59:59Z", habit = "plants"), records))

    assertEquals(moment("2026-12-01T00:00:00Z"), error.startedAt)
    assertEquals(null, error.firstEvent)
  }

  @Test
  fun `when a new event lies in the future then it is refused after five minutes`() {
    assertRefused<ApiError.Clock>(planOf(putEvent("2027-01-05T18:05:01Z"), records))
    assertEquals(
      Plan.Carry(
        listOf(
          Write.Edit(
            january,
            events("2027-01", "haircut 2027-01-04T12:00:00 short", "haircut 2027-01-05T18:05:00").content,
          ),
        ),
      ),
      planOf(putEvent("2027-01-05T18:05:00Z"), records),
    )
  }

  @Test
  fun `when an event is deleted then the others stay and the last one takes the record with it`() {
    val two = events("2027-01", "haircut 2027-01-02T09:00:00", "haircut 2027-01-04T12:00:00 short")

    assertEquals(
      Plan.Carry(listOf(Write.Edit(two, events("2027-01", "haircut 2027-01-02T09:00:00").content))),
      planOf(deleteEvent("2027-01-04T12:00:00Z", "short"), listOf(habits, two)),
    )
    assertEquals(
      Plan.Carry(listOf(Write.Delete(january))),
      planOf(deleteEvent("2027-01-04T12:00:00Z", "short"), records),
    )
  }

  @Test
  fun `when the record of the last event has hidden content then it is not deleted`() {
    val hidden = january.copy(hiddenContent = true)

    assertRefused<ApiError.HiddenContent>(planOf(deleteEvent("2027-01-04T12:00:00Z", "short"), listOf(habits, hidden)))
  }

  @Test
  fun `when the command is done then the answer has the event as the records hold it in their zone`() {
    val january = record("2027-01", "#other/log 2027-01\n\n#other/haircut 2027-01-04T12:00:00 short\n", now)
    val answer = elapsedSteps(putEvent("2027-01-04T09:00:00Z", "long"), threeHoursAhead, now).answer(listOf(january), false)

    assertEquals("""{"changed":false,"event":{"at":"2027-01-04T12:00:00+03:00","note":"short"}}""", Json.encodeAnswer(answer))
  }
}
